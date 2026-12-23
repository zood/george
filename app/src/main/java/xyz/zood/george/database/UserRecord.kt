package xyz.zood.george.database
import xyz.zood.george.Hex

// UserRecord is a user in the database. DB creates it from NOT NULL columns, so its fields are
// always set.
class UserRecord {
    var id: Long = 0
    lateinit var userId: ByteArray
    lateinit var username: String
    lateinit var publicKey: ByteArray

    override fun toString(): String {
        val uid = if (::userId.isInitialized) userId else null
        val name = if (::username.isInitialized) username else null
        val pk = if (::publicKey.isInitialized) publicKey else null
        return "UserRecord{id=$id, userId=${Hex.toHexString(uid)}, username='$name', publicKey=${Hex.toHexString(pk)}}"
    }
}
