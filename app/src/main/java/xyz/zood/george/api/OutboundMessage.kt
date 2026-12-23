package xyz.zood.george.api
import com.google.gson.annotations.SerializedName

class OutboundMessage {
    var cipherText: ByteArray? = null
    var nonce: ByteArray? = null
    var urgent: Boolean = false
    @field:SerializedName("transient")
    var isTransient: Boolean = false
}
