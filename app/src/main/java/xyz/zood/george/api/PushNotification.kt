package xyz.zood.george.api
import xyz.zood.george.Constants

class PushNotification {
    var id: String? = null
    var cipherText: ByteArray? = null
    var nonce: ByteArray? = null
    var senderId: ByteArray? = null
    var sentDate: String? = null

    fun isValid(): Boolean {
        val ct = cipherText
        if (ct == null || ct.isEmpty()) {
            return false
        }
        val n = nonce
        if (n == null || n.isEmpty()) {
            return false
        }
        val sender = senderId
        if (sender == null || sender.size != Constants.USER_ID_LENGTH) {
            return false
        }
        return sentDate != null
    }
}
