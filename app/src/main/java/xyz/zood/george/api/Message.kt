package xyz.zood.george.api
import xyz.zood.george.Hex

class Message {
    var id: Long = 0
    var senderId: ByteArray? = null
    var cipherText: ByteArray? = null
    var nonce: ByteArray? = null
    var sentDate: Long = 0

    override fun toString(): String =
        "Message{id=$id, senderId=${Hex.toHexString(senderId)}, cipherText=${Hex.toHexString(cipherText)}, " +
                "nonce=${Hex.toHexString(nonce)}, sentDate=$sentDate}"
}
