package xyz.zood.george

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.sodium.HashConfig
import java.security.SecureRandom

@RunWith(AndroidJUnit4::class)
class SodiumTest {
    private val random = SecureRandom()

    @Test
    fun testSymmetricCrypto() {
        val msg = ByteArray(256)
        random.nextBytes(msg)
        val key = ByteArray(Sodium.getSymmetricKeyLength())
        random.nextBytes(key)

        val encryptedData = Sodium.symmetricKeyEncrypt(msg, key)
        Assert.assertNotNull(encryptedData)

        val decrypted = Sodium.symmetricKeyDecrypt(encryptedData!!.cipherText, encryptedData.nonce, key)
        Assert.assertArrayEquals(msg, decrypted)
    }

    @Test
    fun testPublicKeyCrypto() {
        val alice = KeyPair()
        Sodium.generateKeyPair(alice)
        val bob = KeyPair()
        Sodium.generateKeyPair(bob)

        val msg1 = "Hello, Bob".toByteArray(Constants.utf8)
        val msg2 = "Hello, Alice".toByteArray(Constants.utf8)

        // alice sends her message to bob
        val msg1Encrypted = Sodium.publicKeyEncrypt(msg1, bob.publicKey, alice.secretKey)
        Assert.assertNotNull(msg1Encrypted)

        // bob decrypts alice's message
        val msg1Decrypted = Sodium.publicKeyDecrypt(msg1Encrypted!!.cipherText, msg1Encrypted.nonce, alice.publicKey, bob.secretKey)
        Assert.assertArrayEquals(msg1, msg1Decrypted)

        // bob sends a message to alice
        val msg2Encrypted = Sodium.publicKeyEncrypt(msg2, alice.publicKey, bob.secretKey)
        Assert.assertNotNull(msg2Encrypted)

        // alice decrypt's alice's message
        val msg2Decrypted = Sodium.publicKeyDecrypt(msg2Encrypted!!.cipherText, msg2Encrypted.nonce, bob.publicKey, alice.secretKey)
        Assert.assertNotNull(msg2Decrypted)
    }

    @Test
    fun testArgon2i13() {
        val password = "something-random".toByteArray(Constants.utf8)
        val salt = ByteArray(HashConfig.Algorithm.Argon2i13.saltLength)
        random.nextBytes(salt)

        val configs = arrayOf(
            HashConfig(HashConfig.Algorithm.Argon2i13, HashConfig.OpsSecurity.Interactive, HashConfig.MemSecurity.Interactive),
            HashConfig(HashConfig.Algorithm.Argon2i13, HashConfig.OpsSecurity.Moderate, HashConfig.MemSecurity.Moderate),
            // HashConfig(HashConfig.Algorithm.Argon2i13, HashConfig.OpsSecurity.Sensitive, HashConfig.MemSecurity.Sensitive),
        )
        val size = 48

        for (cfg in configs) {
            // generate the hash
            val hash = Sodium.stretchPassword(size, password, salt, cfg.alg.sodiumId, cfg.opsLimit, cfg.memLimit)
            Assert.assertNotNull(hash)
            Assert.assertEquals(size, hash!!.size)
        }
    }

    @Test
    fun testArgon2id13() {
        val password = "something-random".toByteArray(Constants.utf8)
        val salt = ByteArray(HashConfig.Algorithm.Argon2id13.saltLength)
        random.nextBytes(salt)

        val configs = arrayOf(
            HashConfig(HashConfig.Algorithm.Argon2id13, HashConfig.OpsSecurity.Interactive, HashConfig.MemSecurity.Interactive),
            HashConfig(HashConfig.Algorithm.Argon2id13, HashConfig.OpsSecurity.Moderate, HashConfig.MemSecurity.Moderate),
            // 1GB is too much memory to request for the emulator
            // HashConfig(HashConfig.Algorithm.Argon2id13, HashConfig.OpsSecurity.Sensitive, HashConfig.MemSecurity.Sensitive),
        )
        val size = 48

        for (cfg in configs) {
            // generate the hash
            val hash = Sodium.stretchPassword(size, password, salt, cfg.alg.sodiumId, cfg.opsLimit, cfg.memLimit)
            Assert.assertNotNull(hash)
            Assert.assertEquals(size, hash!!.size)
        }
    }

    @Test
    fun testPasswordStretchingSize() {
        val password = "something-random".toByteArray(Constants.utf8)
        val salt = ByteArray(HashConfig.Algorithm.Argon2i13.saltLength)
        random.nextBytes(salt)

        val cfg = HashConfig(HashConfig.Algorithm.Argon2i13, HashConfig.OpsSecurity.Interactive, HashConfig.MemSecurity.Interactive)
        val hashSizes = intArrayOf(32, 64, 96, 128)

        for (s in hashSizes) {
            // generate the hash
            val hash = Sodium.stretchPassword(s, password, salt, cfg.alg.sodiumId, cfg.opsLimit, cfg.memLimit)
            Assert.assertNotNull(hash)
            Assert.assertEquals(s, hash!!.size)
        }
    }

    @Test
    fun testMessageToSelf() {
        val kp = KeyPair()
        Assert.assertEquals(0, Sodium.generateKeyPair(kp))
        val msg = "where's my glisten".toByteArray(Constants.utf8)
        val encrypted = Sodium.publicKeyEncrypt(msg, kp.publicKey, kp.secretKey)
        Assert.assertNotNull(encrypted)
        Assert.assertNotNull(encrypted!!.cipherText)
        Assert.assertNotNull(encrypted.nonce)
        if (msg.contentEquals(encrypted.cipherText)) {
            Assert.fail("Cipher text matched the original message")
        }

        val decrypted = Sodium.publicKeyDecrypt(encrypted.cipherText, encrypted.nonce, kp.publicKey, kp.secretKey)
        Assert.assertArrayEquals(msg, decrypted)
    }

    companion object {
        // JUnit calls @BeforeClass methods as static methods, so this needs @JvmStatic.
        @JvmStatic
        @BeforeClass
        fun setUp() {
            Sodium.init()
        }
    }
}
