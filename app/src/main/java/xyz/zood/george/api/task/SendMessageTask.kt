package xyz.zood.george.api.task
import xyz.zood.george.crypto.EncryptedData

class SendMessageTask(accessToken: String, val hexUserId: String, val message: EncryptedData, val urgent: Boolean, val isTransient: Boolean) : OscarTask(NAME, accessToken) {

    override fun toString(): String =
        "SendMessageTask{hexUserId='$hexUserId', message=$message, urgent=$urgent, transient=$isTransient}"

    companion object {
        const val NAME = "send_message"
    }
}
