package xyz.zood.george

import xyz.zood.george.sodium.HashConfig
import xyz.zood.george.sodium.HashConfig.Algorithm
import xyz.zood.george.sodium.HashConfig.MemSecurity
import xyz.zood.george.sodium.HashConfig.OpsSecurity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

// HashConfigTest pins the password KDF parameters. The server stores them per account and they
// must match byte for byte between clients, so any change here is a breaking protocol change.
class HashConfigTest {

    @Test
    fun registrationConfig() {
        // generateUser uses these parameters for a new account.
        val hc = HashConfig(Algorithm.Argon2id13, OpsSecurity.ZoodSensitive, MemSecurity.Interactive)
        assertEquals(30L, hc.opsLimit)
        assertEquals(67108864L, hc.memLimit)
        assertEquals("argon2id13", hc.alg.protocolName)
        assertEquals(2, hc.alg.sodiumId)
        assertEquals(16, hc.alg.saltLength)
    }

    @Test
    fun algorithmNames() {
        assertEquals("argon2i13", Algorithm.Argon2i13.protocolName)
        // The enum constant's name isn't the protocol name, and must never be sent to the server.
        assertEquals("Argon2id13", Algorithm.Argon2id13.name)
        assertEquals("argon2id13", Algorithm.Argon2id13.protocolName)
        assertEquals(1, Algorithm.Argon2i13.sodiumId)
        assertEquals(16, Algorithm.Argon2i13.saltLength)
        assertEquals(Algorithm.Argon2i13, Algorithm.get("argon2i13"))
        assertEquals(Algorithm.Argon2id13, Algorithm.get("argon2id13"))
        // lookup is by protocol name, not by enum constant name
        assertNull(Algorithm.get("Argon2id13"))
        assertNull(Algorithm.get("bogus"))
    }

    @Test
    fun createUsesServerValuesVerbatim() {
        val hc = HashConfig.create("argon2id13", 7, 12345)
        assertNotNull(hc)
        assertEquals(Algorithm.Argon2id13, hc!!.alg)
        assertEquals(7L, hc.opsLimit)
        assertEquals(12345L, hc.memLimit)
        assertEquals(OpsSecurity.Custom, hc.opsSecurity)
        assertEquals(MemSecurity.Custom, hc.memSecurity)
        assertNull(HashConfig.create("nope", 1, 1))
    }

    private val opsLevels = arrayOf(
        OpsSecurity.Interactive, OpsSecurity.Moderate, OpsSecurity.Sensitive, OpsSecurity.ZoodSensitive,
    )
    private val memLevels = arrayOf(MemSecurity.Interactive, MemSecurity.Moderate, MemSecurity.Sensitive)

    @Test
    fun securityLevelTable() {
        // values in the same order as opsLevels / memLevels
        checkLevels(
            Algorithm.Argon2i13,
            longArrayOf(4, 6, 8, 40),
            longArrayOf(33554432, 134217728, 536870912),
        )
        checkLevels(
            Algorithm.Argon2id13,
            longArrayOf(2, 3, 4, 30),
            longArrayOf(67108864, 268435456, 1073741824),
        )
    }

    private fun checkLevels(alg: Algorithm, opsValues: LongArray, memValues: LongArray) {
        for (i in opsLevels.indices) {
            for (j in memLevels.indices) {
                val ops = opsLevels[i]
                val mem = memLevels[j]
                val hc = HashConfig(alg, ops, mem)
                assertEquals("$alg $ops", opsValues[i], hc.opsLimit)
                assertEquals("$alg $mem", memValues[j], hc.memLimit)
                assertEquals(ops, hc.opsSecurity)
                assertEquals(mem, hc.memSecurity)
                // and the reverse mapping from raw values
                val raw = HashConfig(alg, opsValues[i], memValues[j])
                assertEquals(ops, raw.opsSecurity)
                assertEquals(mem, raw.memSecurity)
            }
        }
    }

    @Test(expected = RuntimeException::class)
    fun customOpsSecurityRejected() {
        HashConfig(Algorithm.Argon2id13, OpsSecurity.Custom, MemSecurity.Interactive)
    }

    @Test(expected = RuntimeException::class)
    fun customMemSecurityRejected() {
        HashConfig(Algorithm.Argon2id13, OpsSecurity.Interactive, MemSecurity.Custom)
    }
}
