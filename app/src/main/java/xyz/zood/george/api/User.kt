package xyz.zood.george.api
class User {
    var username: String? = null
    var passwordSalt: ByteArray? = null
    var passwordHashAlgorithm: String? = null
    var passwordHashOperationsLimit: Long = 0
    var passwordHashMemoryLimit: Long = 0
    var publicKey: ByteArray? = null
    var wrappedSecretKey: ByteArray? = null
    var wrappedSecretKeyNonce: ByteArray? = null
    var wrappedSymmetricKey: ByteArray? = null
    var wrappedSymmetricKeyNonce: ByteArray? = null
    var email: String? = null
}
