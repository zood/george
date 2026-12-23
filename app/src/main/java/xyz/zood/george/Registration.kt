package xyz.zood.george

import android.content.Context
import androidx.annotation.WorkerThread
import retrofit2.Response
import xyz.zood.george.api.CreateUserResponse
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.api.User
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.sodium.HashConfig
import java.io.IOException
import java.security.SecureRandom

// Account creation. The keys are generated and wrapped on the phone, and the server receives only
// the wrapped keys and the KDF parameters. The algorithm name, the limits, the salt and the
// password's raw UTF-8 bytes must match what every client derives at login.

// generateUser creates the keys for a new account, stores them in Prefs, and returns the account
// to send to the server, or null if a crypto step failed. The password is used exactly as typed.
@WorkerThread
fun generateUser(ctx: Context, username: String, password: String, email: String?): User? {
    L.i("generateUser")
    val u = User()
    u.username = username
    u.email = email
    val kp = KeyPair()
    val result = Sodium.generateKeyPair(kp)
    if (result != 0) {
        L.i("failed to generate key pair")
        return null
    }
    val prefs = Prefs.get(ctx)
    prefs.keyPair = kp
    u.publicKey = kp.publicKey

    val hashCfg = HashConfig(
        HashConfig.Algorithm.Argon2id13,
        HashConfig.OpsSecurity.ZoodSensitive,
        HashConfig.MemSecurity.Interactive,
    )
    u.passwordHashAlgorithm = hashCfg.alg.protocolName
    u.passwordHashOperationsLimit = hashCfg.opsLimit
    u.passwordHashMemoryLimit = hashCfg.memLimit

    val salt = ByteArray(hashCfg.alg.saltLength)
    SecureRandom().nextBytes(salt)
    u.passwordSalt = salt

    // We need a key with which to encrypt our data, so we'll use the hash of our password
    val passwordHash = Sodium.stretchPassword(
        Sodium.getSymmetricKeyLength(),
        password.toByteArray(Charsets.UTF_8),
        salt,
        hashCfg.alg.sodiumId,
        hashCfg.opsLimit,
        hashCfg.memLimit,
    )
    if (passwordHash == null) {
        L.i("password was null when generating user")
        return null
    }
    prefs.passwordSalt = salt

    val symmetricKey = ByteArray(Sodium.getSymmetricKeyLength())
    SecureRandom().nextBytes(symmetricKey)
    prefs.symmetricKey = symmetricKey

    val wrappedSymmetricKey = Sodium.symmetricKeyEncrypt(symmetricKey, passwordHash)
    if (wrappedSymmetricKey == null) {
        L.i("wrapped sym key null when generating user")
        return null
    }
    u.wrappedSymmetricKey = wrappedSymmetricKey.cipherText
    u.wrappedSymmetricKeyNonce = wrappedSymmetricKey.nonce

    val wrappedSecretKey = Sodium.symmetricKeyEncrypt(kp.secretKey, passwordHash)
    if (wrappedSecretKey == null) {
        L.i("wrapped sec key null when generating user")
        return null
    }
    u.wrappedSecretKey = wrappedSecretKey.cipherText
    u.wrappedSecretKeyNonce = wrappedSecretKey.nonce

    return u
}

// createAccount sends a user made by generateUser to the server and stores the new account's id
// and username in Prefs. It returns null on success, or a message for the user.
@WorkerThread
fun createAccount(ctx: Context, user: User): String? {
    val api = OscarClient.newInstance(null)
    val response: Response<CreateUserResponse>
    try {
        response = api.createUser(user).execute()
    } catch (ex: IOException) {
        return "Serious error creating account: " + ex.localizedMessage
    }

    if (response.isSuccessful) {
        val resp = response.body()
        if (resp == null) {
            return "The server returned a malformed response when creating your account. Try again later or contact support if the problem continues."
        }
        val prefs = Prefs.get(ctx)
        prefs.userId = resp.id
        prefs.username = user.username
        return null
    }

    val err = OscarError.fromResponse(response)
    if (err == null) {
        return "unknown error occurred when attempting to register account"
    }
    if (err.code == OscarError.ERROR_USERNAME_NOT_AVAILABLE) {
        return ctx.getString(R.string.username_not_available_msg)
    }
    val message = err.message
    if (message == null) {
        return "unknown error occurred when attempting to register account"
    }
    return message
}
