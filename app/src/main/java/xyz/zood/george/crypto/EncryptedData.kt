package xyz.zood.george.crypto
import androidx.annotation.Keep
import xyz.zood.george.Hex

/**
 * EncryptedData is a ciphertext and its nonce. sodium.c constructs and fills it in, looking up
 * the class, its no-arg constructor and both fields by name, hence @Keep. Gson also serializes
 * it, so the field names are part of the wire format. Every construction path sets both fields.
 */
@Keep
class EncryptedData {
    lateinit var cipherText: ByteArray
    lateinit var nonce: ByteArray

    override fun toString(): String {
        val ct = if (::cipherText.isInitialized) cipherText else null
        val n = if (::nonce.isInitialized) nonce else null
        return "EncryptedData:\ncipherText: ${Hex.toHexString(ct)}\nnonce: ${Hex.toHexString(n)}"
    }
}
