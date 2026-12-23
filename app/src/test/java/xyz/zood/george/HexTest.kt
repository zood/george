package xyz.zood.george

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

// HexTest pins Hex's encoding and decoding. Prefs stores the account's keys, salt, user id and
// device id as hex strings, so a decoding bug corrupts every user's keys on upgrade.
class HexTest {

    @Test
    fun knownVectors() {
        assertEquals("00017f80ff", Hex.toHexString(byteArrayOf(0, 1, 0x7f, -128, -1)))
        assertArrayEquals(byteArrayOf(0, 1, 0x7f, -128, -1), Hex.toBytes("00017f80ff"))
        assertArrayEquals(byteArrayOf(0xab.toByte(), 0xcd.toByte()), Hex.toBytes("abcd"))
        assertArrayEquals(byteArrayOf(0xab.toByte(), 0xcd.toByte()), Hex.toBytes("ABCD"))
        assertArrayEquals(ByteArray(0), Hex.toBytes(""))
        assertEquals("", Hex.toHexString(ByteArray(0)))
    }

    @Test
    fun roundTrip() {
        val rnd = Random(42)
        for (i in 0 until 200) {
            val bytes = rnd.nextBytes(rnd.nextInt(0, 64))
            assertArrayEquals(bytes, Hex.toBytes(Hex.toHexString(bytes)))
        }
    }

    @Test
    fun edgeCases() {
        assertEquals("<null>", Hex.toHexString(null))
        assertNull(Hex.toBytes("abc"))
        // Invalid digits aren't rejected. Character.digit returns -1, so "zz" decodes to
        // (-1 shl 4) + -1.
        assertArrayEquals(byteArrayOf(-17), Hex.toBytes("zz"))
    }
}
