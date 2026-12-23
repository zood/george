package xyz.zood.george

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SafetyNumberTest {
    @Test
    fun testTwoBytes() {
        val expected = "46628"

        // binary: 1011011000100100
        val bytes = byteArrayOf(182.toByte(), 36.toByte())
        val actual = SafetyNumber.toSafetyNumber(bytes, 1, " ")
        Assert.assertEquals(expected, actual)
    }

    @Test
    fun testLeadingZero() {
        val expected = "05301"

        // binary: 0001010010110101
        val bytes = byteArrayOf(20.toByte(), 181.toByte())
        val actual = SafetyNumber.toSafetyNumber(bytes, 1, " ")
        Assert.assertEquals(expected, actual)
    }

    @Test
    fun testFourBytesTwoCols() {
        val expected = "46628 05301"
        val bytes = byteArrayOf(182.toByte(), 36.toByte(), 20.toByte(), 181.toByte())
        val actual = SafetyNumber.toSafetyNumber(bytes, 2, " ")
        Assert.assertEquals(expected, actual)
    }

    @Test
    fun testFourBytesOneCol() {
        val expected = "46628\n05301"
        val bytes = byteArrayOf(182.toByte(), 36.toByte(), 20.toByte(), 181.toByte())
        val actual = SafetyNumber.toSafetyNumber(bytes, 1, " ")
        Assert.assertEquals(expected, actual)
    }

    @Test
    fun test32BytesFourCols() {
        val expected =
            "28789 29728 28526 08308\n26725 08308 25964 27753\n25900 08276 20256 21576\n17696 16962 17185 08481"
        val bytes = "put on the tellie, TO THE BBC!!!".toByteArray(Constants.utf8)
        val actual = SafetyNumber.toSafetyNumber(bytes, 4, " ")
        Assert.assertEquals(expected, actual)
    }
}
