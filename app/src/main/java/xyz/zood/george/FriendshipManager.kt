package xyz.zood.george

import android.content.Context
import android.content.Intent
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.UserComm
import xyz.zood.george.api.task.OscarTask
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendRecord
import xyz.zood.george.database.UserRecord
import xyz.zood.george.queue.PersistentQueue
import xyz.zood.george.worker.BackupDatabaseWorker
import java.io.IOException
import java.security.SecureRandom

class FriendshipManager @AnyThread constructor(
    private val ctx: Context,
    private val db: DB,
    private val queue: PersistentQueue<OscarTask>,
    private val accessToken: String,
    private val keyPair: KeyPair,
) {

    @WorkerThread
    fun addFriend(username: String, listener: OnAddFriendFinishedListener) {
        val user = db.getUser(username)
        if (user == null) {
            // the user should already have been added by the 'search as you type' feature
            listener.onAddFriendFinished(AddFriendResult.UserNotFound, null)
            return
        }

        // check if we already have this user as a friend, and if we're already sharing with them
        val friend = db.getFriendByUserId(user.id)
        if (friend != null) {
            val existingBoxId = friend.sendingBoxId
            if (existingBoxId != null) {
                // send the sending box id to this person one more time, just in case
                val comm = UserComm.newLocationSharingGrant(existingBoxId)
                val errMsg = OscarClient.queueSendMessage(queue, user, keyPair, accessToken, comm.toJSON(), false, false)
                if (errMsg != null) {
                    CloudLogger.log(errMsg)
                    listener.onAddFriendFinished(AddFriendResult.SharingGrantFailed, errMsg)
                } else {
                    listener.onAddFriendFinished(AddFriendResult.Success, null)
                }
                return
            }
        }

        val sendingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(sendingBoxId)
        val comm = UserComm.newLocationSharingGrant(sendingBoxId)
        val errMsg = OscarClient.queueSendMessage(queue, user, keyPair, accessToken, comm.toJSON(), false, false)
        if (errMsg != null) {
            listener.onAddFriendFinished(AddFriendResult.SharingGrantFailed, errMsg)
            return
        }

        try {
            db.startSharingWith(user, sendingBoxId)
        } catch (dbe: DB.DBException) {
            listener.onAddFriendFinished(AddFriendResult.DatabaseError, dbe.localizedMessage)
            L.w("addFriend - startSharingWith", dbe)
            return
        }

        try {
            val users = ArrayList<UserRecord>()
            users.add(user)
            AvatarManager.sendAvatarToUsers(ctx, users, keyPair, accessToken)
        } catch (ex: IOException) {
            L.w("addFriend - sendAvatarTouser", ex)
            // We're purposely not returning early here. This isn't a critical error.
        }

        listener.onAddFriendFinished(AddFriendResult.Success, null)
        BackupDatabaseWorker.scheduleBackup(ctx)
    }

    // removeFriend stops sharing with the friend and deletes the friend. It returns whether the
    // friend was deleted, which happens even if sending the revocation fails.
    @WorkerThread
    fun removeFriend(friend: FriendRecord): Boolean {
        if (!stopSharingWith(friend)) {
            L.w("removeFriend - stopSharingWith failed; removing the friend anyway")
        }
        try {
            db.removeFriend(friend)
        } catch (ex: DB.DBException) {
            L.w("removeFriend - db.removeFriend", ex)
            return false
        }
        return true
    }

    // startSharingWith stores a new drop box for the friend and sends the friend its id. It
    // returns whether both succeeded. If either fails, nothing is shared.
    @WorkerThread
    fun startSharingWith(friend: FriendRecord): Boolean {
        // A FriendRecord without its UserRecord is a programming error.
        val user = friend.user!!
        val sendingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(sendingBoxId)

        // The box is stored before its id is sent, so the friend never receives the id of a box
        // that isn't uploaded to.
        try {
            db.startSharingWith(user, sendingBoxId)
        } catch (ex: DB.DBException) {
            L.w("startSharingWith - db.startSharingWith", ex)
            return false
        }

        val comm = UserComm.newLocationSharingGrant(sendingBoxId)
        val errMsg = OscarClient.queueSendMessage(queue, user, keyPair, accessToken, comm.toJSON(), false, false)
        if (errMsg != null) {
            L.w("startSharingWith - queueSendMessage", RuntimeException(errMsg))
            // The friend won't receive the box's id, so the box is deleted.
            try {
                db.stopSharingWith(user)
            } catch (ex: DB.DBException) {
                L.w("startSharingWith - db.stopSharingWith", ex)
            }
            return false
        }

        // Sending the avatar is separate from sharing, so a failure is only logged.
        try {
            AvatarManager.sendAvatarToUser(ctx, user)
        } catch (ex: IOException) {
            L.w("startSharingWith - sendAvatarToUser", ex)
        }
        BackupDatabaseWorker.scheduleBackup(ctx)
        return true
    }

    // stopSharingWith deletes the friend's drop box and sends the friend a revocation. It returns
    // whether both succeeded.
    @WorkerThread
    fun stopSharingWith(friend: FriendRecord): Boolean {
        // A FriendRecord without its UserRecord is a programming error.
        val user = friend.user!!
        // The box is deleted first, so uploads to it stop even if sending the revocation fails.
        try {
            db.stopSharingWith(user)
        } catch (ex: DB.DBException) {
            L.w("stopSharingWith - db.stopSharingWith", ex)
            return false
        }
        BackupDatabaseWorker.scheduleBackup(ctx)

        val comm = UserComm.newLocationSharingRevocation()
        val errMsg = OscarClient.queueSendMessage(queue, user, keyPair, accessToken, comm.toJSON(), false, false)
        if (errMsg != null) {
            L.w("stopSharingWith - queueSendMessage", RuntimeException(errMsg))
            return false
        }
        return true
    }

    enum class AddFriendResult {
        Success,
        UserNotFound,
        SharingGrantFailed,
        DatabaseError,
    }

    fun interface OnAddFriendFinishedListener {
        @WorkerThread
        fun onAddFriendFinished(result: AddFriendResult, extraInfo: String?)
    }

    companion object {
        @UiThread
        fun inviteFriend(ctx: Context) {
            val i = Intent(Intent.ACTION_SEND)
            i.putExtra(Intent.EXTRA_TEXT, ctx.getString(R.string.invite_friend_msg))
            i.type = "text/plain"
            ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.send_to)))
        }
    }
}
