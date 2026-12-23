package xyz.zood.george

import android.content.Context
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.mutableStateOf
import com.google.firebase.messaging.FirebaseMessaging
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarSocket
import xyz.zood.george.api.PushNotification
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.database.DB

/**
 * LiveConnection keeps a socket open to the server between start and stop, so friends' locations
 * and messages arrive immediately. start also uploads the push token and fetches waiting
 * messages.
 */
class LiveConnection {

    // disconnected is true while the connection is down. It's set on the main thread.
    val disconnected = mutableStateOf(false)

    @Volatile
    private var started = false
    @Volatile
    private var socket: OscarSocket? = null
    // generation counts the sockets opened. Each socket's listener stores its socket's
    // generation and drops events from a replaced or stopped socket, so a late close can't open a
    // second socket.
    @Volatile
    private var generation = 0

    @UiThread
    fun start(ctx: Context, accessToken: String) {
        started = true
        DB.get().addListener(dbListener)

        // If the device has an FCM token, upload it
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val ex = task.exception
            if (!task.isSuccessful && ex != null) {
                L.w("LiveConnection.start failed to obtain FCM registration token", ex)
            } else {
                OscarClient.queueAddFcmToken(ctx, accessToken, task.result)
            }
        }

        App.runInBackground {
            connect(accessToken)
            MessageProcessor.retrieveAndProcessNewMessages(accessToken)
        }
    }

    @UiThread
    fun stop() {
        started = false
        generation++
        DB.get().removeListener(dbListener)
        val s = socket
        if (s != null) {
            s.disconnect()
        }
    }

    // connect opens a socket and calls OscarSocket.watch for the drop box of each friend who
    // shares with the account.
    @WorkerThread
    private fun connect(token: String) {
        if (!started) {
            return
        }
        generation++
        val s = OscarSocket(SocketListener(generation))
        socket = s
        s.connect(token)
        for (fr in DB.get().getFriends()) {
            val box = fr.receivingBoxId
            if (box != null) {
                s.watch(box)
            }
        }
    }

    private fun setDisconnected(down: Boolean) {
        App.runOnUiThread { disconnected.value = down }
    }

    // dbListener calls OscarSocket.watch for the drop box of a friend who starts sharing with the
    // account.
    private val dbListener = object : DB.Listener {
        override fun onLocationSharingGranted(userId: Long) {
            val s = socket
            if (s == null) {
                return
            }
            val friend = DB.get().getFriendByUserId(userId)
            if (friend == null) {
                L.w("LiveConnection.onLocationSharingGranted didn't find friend record")
                return
            }
            // The grant can be revoked by the time this runs, if the friend turned sharing off
            // again.
            val box = friend.receivingBoxId
            if (box != null) {
                s.watch(box)
            }
        }
    }

    private inner class SocketListener(private val myGeneration: Int) : OscarSocket.Listener {

        // isCurrent reports whether this listener's socket is the current one.
        private fun isCurrent(): Boolean {
            return started && myGeneration == generation
        }

        override fun onConnect() {
            if (isCurrent()) {
                setDisconnected(false)
            }
        }

        override fun onDisconnect(code: Int, reason: String?) {
            if (code == OscarSocket.CLOSE_CODE_INVALID_TOKEN) {
                AuthenticationManager.get().logOut(App.getApp(), null)
                return
            }
            if (!isCurrent()) {
                return
            }
            setDisconnected(true)
            try {
                // sleep for a bit before attempting to reconnect
                Thread.sleep(5000)
            } catch (ignore: InterruptedException) {
            }
            // are we still running after our siesta?
            if (!isCurrent()) {
                return
            }
            val token = Prefs.get(App.getApp()).accessToken
            if (token == null) {
                return
            }
            connect(token)
        }

        override fun onPackageReceived(boxId: ByteArray, data: EncryptedData) {
            val friend = DB.get().getFriendByReceivingBoxId(boxId)
            if (friend == null) {
                return
            }
            val user = friend.user
            if (user == null) {
                return
            }
            val result = MessageProcessor.decryptAndProcess(App.getApp(), user.userId, data.cipherText, data.nonce)
            if (result != MessageProcessor.Result.Success) {
                L.i("LiveConnection error decrypting+processing dropped package: $result")
            }
        }

        override fun onPushNotificationReceived(notification: PushNotification) {
            L.i("LiveConnection.onPushNotificationReceived")
            val ctx = App.getApp()
            val result = MessageProcessor.decryptAndProcess(ctx, notification.senderId, notification.cipherText, notification.nonce)
            if (result != MessageProcessor.Result.Success) {
                L.i("LiveConnection error decrypting+processing push notification: $result")
            }

            // A transient message isn't stored on the server, so there's nothing to delete.
            val id = notification.id
            if (id == null || id == "0") {
                return
            }
            val msgId: Long
            try {
                msgId = id.toLong()
            } catch (ex: NumberFormatException) {
                // something is up on the server
                L.w("failed to parse push message id", ex)
                return
            }
            if (msgId == 0L) {
                return
            }
            val token = Prefs.get(ctx).accessToken
            if (token == null) {
                return
            }
            OscarClient.queueDeleteMessage(ctx, token, msgId)
        }
    }
}
