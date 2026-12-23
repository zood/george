package xyz.zood.george
object Hex {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun toHexString(bytes: ByteArray?): String {
        if (bytes == null) {
            return "<null>"
        }
        val hex = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = HEX_CHARS[v ushr 4]
            hex[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(hex)
    }

    fun toBytes(hex: String): ByteArray? {
        val len = hex.length
        if (len % 2 != 0) {
            return null
        }
        val data = ByteArray(len / 2)
        for (i in 0 until len step 2) {
            // Character.digit returns -1 for an invalid digit.
            val hi = Character.digit(hex[i], 16)
            val lo = Character.digit(hex[i + 1], 16)
            data[i / 2] = ((hi shl 4) + lo).toByte()
        }
        return data
    }
}
