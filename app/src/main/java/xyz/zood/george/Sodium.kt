package xyz.zood.george
import androidx.annotation.CheckResult
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.crypto.KeyPair

/**
 * Sodium calls libsodium through JNI, in app/src/main/cpp/sodium.c. The native symbol names are
 * derived from this class's package and name, so moving or renaming it requires renaming them in
 * C too.
 */
object Sodium {
    init {
        System.loadLibrary("native-lib")
    }

    @JvmStatic
    external fun init(): Int

    @JvmStatic
    @CheckResult
    external fun generateKeyPair(kp: KeyPair): Int

    @JvmStatic
    @CheckResult
    external fun getSymmetricKeyLength(): Int

    @JvmStatic
    @CheckResult
    external fun symmetricKeyEncrypt(msg: ByteArray, key: ByteArray): EncryptedData?

    @JvmStatic
    @CheckResult
    external fun symmetricKeyDecrypt(cipherText: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray?

    @JvmStatic
    @CheckResult
    external fun publicKeyEncrypt(msg: ByteArray, receiverPubKey: ByteArray, senderSecretKey: ByteArray): EncryptedData?

    @JvmStatic
    @CheckResult
    external fun publicKeyDecrypt(
        cipherText: ByteArray,
        nonce: ByteArray,
        senderPubKey: ByteArray,
        receiverSecretKey: ByteArray,
    ): ByteArray?

    @JvmStatic
    @CheckResult
    external fun stretchPassword(
        hashSizeBytes: Int,
        password: ByteArray,
        salt: ByteArray,
        algId: Int,
        opsLimit: Long,
        memLimit: Long,
    ): ByteArray?
}
