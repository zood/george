package xyz.zood.george

import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import androidx.annotation.AnyThread
import androidx.annotation.Size
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import xyz.zood.george.api.CommType
import xyz.zood.george.api.DeviceInfo
import xyz.zood.george.api.Message
import xyz.zood.george.api.MessageConverter
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.api.OutboundMessage
import xyz.zood.george.api.UserComm
import xyz.zood.george.api.task.SendMessageTask
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.UserRecord
import xyz.zood.george.queue.PersistentQueue
import xyz.zood.george.service.LocationService
import xyz.zood.george.service.ScreamerService
import xyz.zood.george.worker.BackupDatabaseWorker
import java.io.IOException

// MessageProcessor decrypts and handles messages from other users and from the account's other
// clients, such as the web client. It processes queued messages one at a time on a worker thread.
class MessageProcessor private constructor() {

    enum class Result {
        Success,
        ErrorDatabaseException,
        ErrorDecryptionFailed,
        ErrorEncryptionFailed,
        ErrorInvalidCommunication,
        ErrorInvalidSenderId,
        ErrorMissingCipherText,
        ErrorMissingNonce,
        ErrorNoNetwork,
        ErrorNotAFriend,
        ErrorNotLoggedIn,
        ErrorRemoteInternal,
        ErrorUnknown,
        ErrorUnknownSender,
    }

    private val queue = PersistentQueue(App.getApp(), QUEUE_FILENAME, MessageConverter())

    @WorkerThread
    private fun processQueue() {
        while (true) {
            try {
                val msg = queue.blockingPeek()
                val result = decryptAndProcess(App.getApp(), msg.senderId, msg.cipherText, msg.nonce)
                val token = Prefs.get(App.getApp()).accessToken
                when (result) {
                    Result.Success -> {
                        queue.poll()
                        // delete the action from the server
                        if (msg.id != 0L && token != null) {
                            OscarClient.queueDeleteMessage(App.getApp(), token, msg.id)
                        }
                    }
                    Result.ErrorNoNetwork, Result.ErrorRemoteInternal -> {
                        L.w("reschedulable action processing error")
                        // sleep for 60 seconds, then try again
                        Thread.sleep(60 * DateUtils.SECOND_IN_MILLIS)
                    }
                    // ErrorDecryptionFailed: somebody must have a corrupt keypair
                    // ErrorInvalidSenderId, ErrorMissingCipherText, ErrorMissingNonce,
                    // ErrorInvalidCommunication: just remove the invalid message
                    // ErrorNotLoggedIn: if we're not logged in, toss the message
                    else -> {
                        queue.poll()
                        // delete the action from the server
                        if (msg.id != 0L && token != null) {
                            OscarClient.queueDeleteMessage(App.getApp(), token, msg.id)
                        }
                        L.w("error processing action: $result")
                        val senderId = msg.senderId
                        var user: UserRecord? = null
                        if (senderId != null) {
                            user = DB.get().getUser(senderId)
                        }
                        if (user != null) {
                            L.w("\tfrom " + user.username)
                        } else {
                            L.w("\tfrom an unknown user")
                        }
                    }
                }
            } catch (t: Throwable) {
                L.w("MessageProcessor.processQueue", t)
            }
        }
    }

    companion object {
        private const val QUEUE_FILENAME = "message_processor"

        @Volatile
        private var singleton: MessageProcessor? = null

        // decryptAndProcess decrypts a message and handles it. The parameters come from network
        // JSON, so they're nullable and are validated here.
        @WorkerThread
        fun decryptAndProcess(context: Context, senderId: ByteArray?, cipherText: ByteArray?, nonce: ByteArray?): Result {
            if (senderId == null || senderId.size != Constants.USER_ID_LENGTH) {
                L.i("senderId: " + Hex.toHexString(senderId))
                return Result.ErrorInvalidSenderId
            }
            if (cipherText == null) {
                return Result.ErrorMissingCipherText
            }
            if (nonce == null) {
                return Result.ErrorMissingNonce
            }

            // check if this message is from ourselves
            val prefs = Prefs.get(context)
            val ourId = prefs.userId ?: return Result.ErrorNotLoggedIn
            if (senderId.contentEquals(ourId)) {
                return handleMessageFromOurselves(context, cipherText, nonce, ourId)
            }

            val db = DB.get()
            var user = db.getUser(senderId)
            val token = prefs.accessToken
            val keyPair = prefs.keyPair
            if (!AuthenticationManager.isLoggedIn(context)) {
                return Result.ErrorNotLoggedIn
            }
            if (token == null || keyPair == null) {
                return Result.ErrorNotLoggedIn
            }

            if (user == null) {
                L.i("  need to download user")
                // we need to retrieve it from the server
                val api = OscarClient.newInstance(token)
                try {
                    val response = api.getUser(Hex.toHexString(senderId)).execute()
                    if (!response.isSuccessful) {
                        val apiErr = OscarError.fromResponse(response) ?: return Result.ErrorUnknown
                        return when (apiErr.code) {
                            OscarError.ERROR_INVALID_ACCESS_TOKEN -> Result.ErrorNotLoggedIn
                            OscarError.ERROR_USER_NOT_FOUND -> Result.ErrorUnknownSender
                            OscarError.ERROR_INTERNAL -> Result.ErrorRemoteInternal
                            else -> Result.ErrorUnknown
                        }
                    }
                    val luiu = response.body()
                    if (luiu == null) {
                        L.w("Unable to decode user " + Hex.toHexString(senderId) + " from response")
                        return Result.ErrorUnknown
                    }
                    val lui = luiu.toLimitedUserInfo()
                    if (lui == null) {
                        L.w("Decoded user " + Hex.toHexString(senderId) + " had a null username or public key")
                        return Result.ErrorUnknown
                    }
                    // now that we've encountered a new user, add them to the database (because of TOFU)
                    user = db.addUser(senderId, lui.username, lui.publicKey)
                    L.i("  added user: $user")
                    BackupDatabaseWorker.scheduleBackup(context)
                } catch (_: IOException) {
                    return Result.ErrorNoNetwork
                } catch (dbe: DB.DBException) {
                    L.w("decryptAndProcess", dbe)
                    return Result.ErrorDatabaseException
                }
            }

            val unwrappedBytes =
                Sodium.publicKeyDecrypt(cipherText, nonce, user.publicKey, keyPair.secretKey)
                    ?: return Result.ErrorDecryptionFailed
            val comm = UserComm.fromJSON(unwrappedBytes)
            // An empty payload parses to null.
            if (comm == null || !comm.isValid()) {
                L.i("usercomm from " + user.username + " was invalid. here it is: " + comm)
                return Result.ErrorInvalidCommunication
            }

            return when (comm.type) {
                CommType.AvatarRequest -> handleAvatarRequest(context, user)
                CommType.AvatarUpdate -> handleAvatarUpdate(context, user, comm)
                CommType.BrowseDevices -> {
                    L.i("We shouldn't be receiving browse_devices from other users")
                    Result.ErrorInvalidCommunication
                }
                CommType.Debug -> {
                    L.i("debug from " + user.username + ": " + comm.debugData)
                    Result.Success
                }
                CommType.DeviceInfo -> {
                    L.i("We shouldn't be receiving device_info from other users")
                    Result.ErrorInvalidCommunication
                }
                CommType.LocationSharingGrant -> handleLocationSharingGrant(context, user, comm)
                CommType.LocationSharingRevocation -> handleLocationSharingRevocation(context, user)
                CommType.LocationInfo -> handleLocationInfo(user, comm)
                CommType.LocationUpdateRequest -> handleLocationUpdateRequest(context, user, token, keyPair)
                CommType.LocationUpdateRequestReceived -> handleLocationUpdateRequestReceived(user, comm)
                else -> {
                    // Scream and ScreamBegan are valid only from the account's own clients.
                    L.i("The invalid comm should have been caught during the isValid() check: " +
                            user.username + " - " + comm)
                    Result.ErrorInvalidCommunication
                }
            }
        }

        @AnyThread
        private fun get(): MessageProcessor {
            synchronized(MessageProcessor::class.java) {
                var mp = singleton
                if (mp == null) {
                    val created = MessageProcessor()
                    singleton = created
                    App.runInBackground { created.processQueue() }
                    mp = created
                }
                return mp
            }
        }

        private fun handleAvatarRequest(ctx: Context, user: UserRecord): Result {
            L.i("handleAvatarRequest: " + user.username)
            try {
                // make sure this is somebody that we're sharing our location with
                val friend = DB.get().getFriendByUserId(user.id)
                L.i("\tfriendrecord: $friend")
                if (friend == null) {
                    L.i("\tnot a friend")
                    return Result.Success
                }
                if (friend.sendingBoxId == null) {
                    L.i("\tno sending box id")
                    return Result.Success
                }
                AvatarManager.sendAvatarToUser(ctx, user)
            } catch (ex: IOException) {
                L.w("handleAvatarRequest", ex)
            }
            return Result.Success
        }

        private fun handleAvatarUpdate(context: Context, user: UserRecord, comm: UserComm): Result {
            L.i("handleAvatarUpdate for " + user.username)
            try {
                // make sure this person is at least a friend
                if (DB.get().getFriendByUserId(user.id) == null) {
                    L.i(user.username + " is not a friend. We don't want their avatar.")
                    return Result.Success
                }
                // isValid() guarantees the avatar is present
                val success = AvatarManager.saveAvatar(context, user.username, comm.avatar!!)
                if (!success) {
                    L.w("Failed to save avatar from " + user.username)
                }
            } catch (ex: IOException) {
                L.w("handleAvatarUpdate", ex)
            }
            return Result.Success
        }

        private fun handleBrowseDevices(
            ctx: Context,
            accessToken: String,
            keyPair: KeyPair,
            @Size(Constants.USER_ID_LENGTH.toLong()) ourId: ByteArray,
        ): Result {
            val di = DeviceInfo(Prefs.get(ctx).getDeviceId(), Build.MANUFACTURER, Build.MODEL, "Android", Build.VERSION.RELEASE)
            val c = UserComm.newDeviceInfo(di)
            return sendToOurselfOrQueue(ctx, c, accessToken, keyPair, ourId, "device_info")
        }

        // sendToOurselfOrQueue sends c to the account itself as an urgent, transient message. If
        // sending fails, it queues the message for TaskSender.
        private fun sendToOurselfOrQueue(
            ctx: Context,
            c: UserComm,
            accessToken: String,
            keyPair: KeyPair,
            ourId: ByteArray,
            what: String,
        ): Result {
            // make sure we have everything we need
            val encrypted = Sodium.publicKeyEncrypt(c.toJSON(), keyPair.publicKey, keyPair.secretKey)
            if (encrypted == null) {
                L.w("Failed to encrypt device info message to myself")
                return Result.ErrorEncryptionFailed
            }
            val om = OutboundMessage()
            om.cipherText = encrypted.cipherText
            om.nonce = encrypted.nonce
            om.urgent = true
            om.isTransient = true
            val api = OscarClient.newInstance(accessToken)
            try {
                val response = api.sendMessage(Hex.toHexString(ourId), om).execute()
                if (response.isSuccessful) {
                    return Result.Success
                }
                val err = OscarError.fromResponse(response)
                if (err != null) {
                    L.w(err.toString())
                    if (err.code == OscarError.ERROR_INVALID_ACCESS_TOKEN) {
                        return Result.ErrorNotLoggedIn
                    }
                } else {
                    L.w("Unknown server error received while sending $what")
                }
            } catch (_ : IOException) {
                L.i("Network error while trying to send $what")
            }

            // something happened, so we'll queue it to try again later.
            val smt = SendMessageTask(accessToken, Hex.toHexString(ourId), encrypted, urgent = true, isTransient = true)
            OscarClient.getQueue(ctx).offer(smt)
            return Result.Success
        }

        private fun handleLocationInfo(user: UserRecord, comm: UserComm): Result {
            val db = DB.get()
            // there should be a friend record for any locations that we receive
            val fr = db.getFriendByUserId(user.id) ?: return Result.ErrorNotAFriend
            try {
                db.setFriendLocation(
                    fr.id, comm.latitude, comm.longitude, comm.time, comm.accuracy, comm.speed,
                    comm.bearing, comm.movement, comm.batteryLevel, comm.batteryCharging
                )
            } catch (ex: DB.DBException) {
                L.w("handleLocationInfo", ex)
                return Result.ErrorDatabaseException
            }
            return Result.Success
        }

        private fun handleLocationSharingGrant(context: Context, user: UserRecord, comm: UserComm): Result {
            L.i("LocationSharingGrant")
            try {
                // isValid() guarantees a correctly sized drop box id
                DB.get().sharingGrantedBy(user, comm.dropBox!!)
                BackupDatabaseWorker.scheduleBackup(context)
            } catch (ex: DB.DBException) {
                L.w("handleLocationSharingGrant", ex)
                return Result.ErrorDatabaseException
            }
            return Result.Success
        }

        private fun handleLocationSharingRevocation(context: Context, user: UserRecord): Result {
            L.i("LocationSharingRevocation")
            DB.get().sharingRevokedBy(user)
            BackupDatabaseWorker.scheduleBackup(context)
            return Result.Success
        }

        private fun handleLocationUpdateRequest(
            context: Context,
            userRecord: UserRecord,
            accessToken: String,
            keyPair: KeyPair,
        ): Result {
            L.i("handleLocationUpdateRequest from " + userRecord.username)
            val prefs = Prefs.get(context)
            val updateTime = prefs.lastLocationUpdateTime

            // make sure this is actually a friend
            val f = DB.get().getFriendByUserId(userRecord.id)
            if (f == null || f.sendingBoxId == null) {
                return Result.Success
            }

            // does the app have background location permission?
            if (!Permissions.checkBackgroundLocationPermission(context)) {
                // we don't, so just inform the requester that we're done providing updates
                val done = UserComm.newLocationUpdateRequestReceived(UserComm.LOCATION_UPDATE_REQUEST_ACTION_FINISHED)
                val errMsg = OscarClient.immediatelySendMessage(userRecord, accessToken, keyPair, done, true, true)
                if (errMsg != null) {
                    L.w(errMsg)
                }
                return Result.Success
            }

            // Only perform the update if it's been more than 3 minutes since the last one
            // and the app isn't in the foreground
            val timeSinceUpdate = System.currentTimeMillis() - updateTime
            if (!App.isInForeground && timeSinceUpdate < 2 * DateUtils.MINUTE_IN_MILLIS) {
                L.i("\talready provided an update at $updateTime")
                val tooSoon = UserComm.newLocationUpdateRequestReceived(UserComm.LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON)
                val errMsg = OscarClient.immediatelySendMessage(userRecord, accessToken, keyPair, tooSoon, true, true)
                if (errMsg != null) {
                    L.w(errMsg)
                }
                return Result.Success
            }

            L.i("MP attempting to start LocationService")
            val serviceIntent = LocationService.newIntent(context, userRecord.id)
            context.startForegroundService(serviceIntent)

            // let them know we've started
            L.i("queueing update starting")
            val started = UserComm.newLocationUpdateRequestReceived(UserComm.LOCATION_UPDATE_REQUEST_ACTION_STARTING)
            val errMsg = OscarClient.immediatelySendMessage(userRecord, accessToken, keyPair, started, true, true)
            if (errMsg != null) {
                L.w(errMsg)
            }
            return Result.Success
        }

        private fun handleLocationUpdateRequestReceived(user: UserRecord, comm: UserComm): Result {
            L.i(String.format("handleLocationUpdateRequestReceived - %s - %s", user.username, comm.locationUpdateRequestAction))
            val friend = DB.get().getFriendByUserId(user.id)
            if (friend?.receivingBoxId == null) {
                return Result.Success
            }
            // isValid() guarantees the action is present and known
            UpdateStatusTracker.setUpdateRequestResponse(friend.id, System.currentTimeMillis(), comm.locationUpdateRequestAction!!)
            return Result.Success
        }

        private fun handleMessageFromOurselves(
            context: Context,
            cipherText: ByteArray,
            nonce: ByteArray,
            @Size(Constants.USER_ID_LENGTH.toLong()) ourId: ByteArray,
        ): Result {
            if (!AuthenticationManager.isLoggedIn(context)) {
                return Result.ErrorNotLoggedIn
            }
            val prefs = Prefs.get(context)
            val token = prefs.accessToken
            val keyPair = prefs.keyPair
            if (token == null || keyPair == null) {
                return Result.ErrorNotLoggedIn
            }
            val userCommBytes =
                Sodium.publicKeyDecrypt(cipherText, nonce, keyPair.publicKey, keyPair.secretKey)
                    ?: return Result.ErrorDecryptionFailed
            val comm = UserComm.fromJSON(userCommBytes)
            if (comm == null || !comm.isValid()) {
                L.i("usercomm from myself was invalid. here it is: $comm")
                return Result.ErrorInvalidCommunication
            }

            // we only support a few messages from ourselves
            return when (comm.type) {
                CommType.BrowseDevices -> handleBrowseDevices(context, token, keyPair, ourId)
                // We don't care. Only useful for the web client
                CommType.DeviceInfo -> Result.Success
                CommType.Scream -> handleScreamRequest(context, token, keyPair, ourId)
                else -> Result.ErrorInvalidCommunication
            }
        }

        private fun handleScreamRequest(
            context: Context,
            accessToken: String,
            keyPair: KeyPair,
            @Size(Constants.USER_ID_LENGTH.toLong()) ourId: ByteArray,
        ): Result {
            val i = ScreamerService.newStartIntent(context)
            ContextCompat.startForegroundService(context, i)
            return sendToOurselfOrQueue(context, UserComm.newScreamBegan(), accessToken, keyPair, ourId, "scream_began")
        }

        @AnyThread
        fun queue(msg: Message) {
            App.runInBackground { get().queue.offer(msg) }
        }

        fun retrieveAndProcessNewMessages(accessToken: String) {
            val api = OscarClient.newInstance(accessToken)
            try {
                val response = api.getMessages().execute()
                if (!response.isSuccessful) {
                    val err = OscarError.fromResponse(response)
                    L.w("error checking for messages: $err")
                    return
                }
                val msgs = response.body() ?: return
                for (msg in msgs) {
                    queue(msg)
                }
            } catch (_ : IOException) {
                // meh, we'll try again later
            }
        }
    }
}
