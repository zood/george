package xyz.zood.george.service

import android.util.Base64
import androidx.annotation.WorkerThread
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.L
import xyz.zood.george.MessageProcessor
import xyz.zood.george.Prefs
import xyz.zood.george.api.Message
import xyz.zood.george.api.OscarClient
import java.io.IOException

class FcmMessageReceiver : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        if (!AuthenticationManager.isLoggedIn(this)) {
            L.i("\tnot logged in. returning early.")
            return
        }

        val data = remoteMessage.data
        val type = data["type"]
        if (type == null || type.isEmpty()) {
            return
        }

        try {
            when (type) {
                TYPE_MESSAGE_RECEIVED -> handleMessageReceived(data)
                TYPE_MESSAGE_SYNC_NEEDED -> handleMessageSyncNeeded(data)
            }
        } catch (t: Throwable) {
            L.w("bad stuff while processing remote message", t)
        }
    }

    override fun onNewToken(fcmToken: String) {
        L.i("FcmMessageReceiver.onNewToken")
        val prefs = Prefs.get(this)
        val accessToken = prefs.accessToken
        if (accessToken == null) {
            return
        }

        // Delete whatever token we have right now (if we have one)
        val oldToken = prefs.fcmToken
        if (oldToken != null) {
            OscarClient.queueDeleteFcmToken(this, accessToken, oldToken)
        }
        OscarClient.queueAddFcmToken(this, accessToken, fcmToken)
        prefs.fcmToken = fcmToken
    }

    @WorkerThread
    private fun handleMessageReceived(data: Map<String, String>) {
        L.i("FcmMessageReceiver.handleMessageReceived")
        val msg = Message()
        try {
            val msgId = data["id"]
            if (msgId != null) {
                msg.id = msgId.toLong()
            }
        } catch (ignore: NumberFormatException) {
        }
        // A missing field throws here, which onMessageReceived catches.
        msg.cipherText = Base64.decode(data["cipher_text"], Base64.NO_WRAP)
        msg.nonce = Base64.decode(data["nonce"], Base64.NO_WRAP)
        msg.senderId = Base64.decode(data["sender_id"], Base64.NO_WRAP)
        val result = MessageProcessor.decryptAndProcess(this, msg.senderId, msg.cipherText, msg.nonce)
        if (result == MessageProcessor.Result.Success) {
            val accessToken = Prefs.get(this).accessToken
            // If this isn't a transient message, and we have an access token, delete the message
            if (msg.id != 0L && accessToken != null) {
                val api = OscarClient.newInstance(accessToken)
                try {
                    api.deleteMessage(msg.id).execute()
                } catch (ignore: IOException) {
                    // No big deal. It will get handled next time the app is opened, and this message
                    // is placed in the processing queue.
                }
            }
        }
    }

    @WorkerThread
    private fun handleMessageSyncNeeded(data: Map<String, String>) {
        L.i("handleMessageSyncNeeded")
        val idStr = data["message_id"]
        if (idStr == null) {
            return
        }
        val msgId: Long
        try {
            msgId = idStr.toLong()
        } catch (ex: NumberFormatException) {
            L.w("Error parsing $idStr", ex)
            return
        }

        val token = Prefs.get(this).accessToken
        if (token == null) {
            return
        }
        val api = OscarClient.newInstance(token)
        try {
            val response = api.getMessage(msgId).execute()
            if (response.isSuccessful) {
                val msg = response.body()
                if (msg == null) {
                    L.w("unable to decode message from body")
                    return
                }
                val result = MessageProcessor.decryptAndProcess(applicationContext, msg.senderId, msg.cipherText, msg.nonce)
                if (result == MessageProcessor.Result.Success) {
                    api.deleteMessage(msgId).execute()
                }
            }
        } catch (ex: IOException) {
            // network error. Oh, well. We'll get it later.
        }
    }

    companion object {
        private const val TYPE_MESSAGE_RECEIVED = "message_received"
        private const val TYPE_MESSAGE_SYNC_NEEDED = "message_sync_needed"
    }
}
