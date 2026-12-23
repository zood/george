package xyz.zood.george.api
import xyz.zood.george.Hex

// AuthenticationChallenge is the response to POST sessions/{username}/challenge. Every field is
// required.
class AuthenticationChallenge {

    class User {
        lateinit var publicKey: ByteArray
        lateinit var wrappedSecretKey: ByteArray
        lateinit var wrappedSecretKeyNonce: ByteArray
        lateinit var passwordSalt: ByteArray
        lateinit var passwordHashAlgorithm: String
        var passwordHashOperationsLimit: Long = 0
        var passwordHashMemoryLimit: Long = 0
    }

    lateinit var user: User
    lateinit var challenge: ByteArray
    lateinit var creationDate: ByteArray

    // toString checks the lateinit fields, so logging a malformed response can't throw.
    override fun toString(): String {
        val u = if (::user.isInitialized) user else null
        val c = if (::challenge.isInitialized) challenge else null
        val cd = if (::creationDate.isInitialized) creationDate else null
        return "AuthenticationChallenge{user=$u, challenge=${Hex.toHexString(c)}, creationDate=${Hex.toHexString(cd)}}"
    }
}
