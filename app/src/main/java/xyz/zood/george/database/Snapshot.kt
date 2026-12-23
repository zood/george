package xyz.zood.george.database
import xyz.zood.george.api.OscarClient
import xyz.zood.george.Constants
import xyz.zood.george.L
import java.io.ByteArrayInputStream
import java.io.InputStreamReader

/**
 * Snapshot is a backup of the database, uploaded encrypted to the server and restored at login.
 * Its JSON is pinned by ProtocolGoldenTest and PersistenceGoldenTest, because backups written by
 * older versions must restore.
 */
class Snapshot {
    class Friend {
        var userId: ByteArray? = null
        var sendingBoxId: ByteArray? = null
        var receivingBoxId: ByteArray? = null
    }

    class User {
        var userId: ByteArray? = null
        var publicKey: ByteArray? = null
        var username: String? = null
    }

    val friends = ArrayList<Friend>()
    val users = ArrayList<User>()
    var avatar: ByteArray? = null
    var schemaVersion: Int = 0
    var timestamp: Long = 0

    fun toJson(): ByteArray = OscarClient.sGson.toJson(this).toByteArray(Constants.utf8)

    companion object {
        fun fromJson(bytes: ByteArray): Snapshot? {
            val isr = InputStreamReader(ByteArrayInputStream(bytes))
            return try {
                OscarClient.sGson.fromJson(isr, Snapshot::class.java)
            } catch (t: Throwable) {
                L.w("Snapshot.fromJson", t)
                null
            }
        }
    }
}
