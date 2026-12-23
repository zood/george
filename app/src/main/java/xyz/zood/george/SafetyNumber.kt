package xyz.zood.george

import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import java.util.Locale

object SafetyNumber {
    @CheckResult
    @AnyThread
    fun toSafetyNumber(bytes: ByteArray, columns: Int, spacing: String): String {
        if (bytes.size % 2 != 0) {
            throw RuntimeException("Bytes count should be a multiple of 2")
        }
        if (columns < 1) {
            throw RuntimeException("Column count should be >= 1")
        }

        var col = 0
        val sn = StringBuilder()
        for (i in bytes.indices step 2) {
            val v = (toUnsignedInt(bytes[i]) shl 8) or toUnsignedInt(bytes[i + 1])
            sn.append(String.format(Locale.US, "%05d", v))
            col += 1
            if (col >= columns) {
                sn.append('\n')
                col = 0
            } else {
                sn.append(spacing)
            }
        }

        // same semantics as java.lang.String.trim()
        return sn.toString().trim { it <= ' ' }
    }

    private fun toUnsignedInt(b: Byte): Int = b.toInt() and 0xff
}
