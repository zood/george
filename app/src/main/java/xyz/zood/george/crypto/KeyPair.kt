package xyz.zood.george.crypto
import xyz.zood.george.Hex
import java.util.Objects

// KeyPair is a public and secret key pair. Sodium.generateKeyPair fills in its fields through JNI,
// by field name, or the caller sets them.
class KeyPair {
    lateinit var publicKey: ByteArray
    lateinit var secretKey: ByteArray

    private val publicKeyOrNull: ByteArray?
        get() = if (::publicKey.isInitialized) publicKey else null
    private val secretKeyOrNull: ByteArray?
        get() = if (::secretKey.isInitialized) secretKey else null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as KeyPair
        return publicKeyOrNull.contentEquals(other.publicKeyOrNull) &&
                secretKeyOrNull.contentEquals(other.secretKeyOrNull)
    }

    override fun hashCode(): Int =
        Objects.hash(publicKeyOrNull.contentHashCode(), secretKeyOrNull.contentHashCode())

    override fun toString(): String =
        "PubKey: ${Hex.toHexString(publicKeyOrNull)}\nSecKey: ${Hex.toHexString(secretKeyOrNull)}"
}
