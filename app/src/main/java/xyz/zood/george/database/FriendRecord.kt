package xyz.zood.george.database
import xyz.zood.george.Hex

class FriendRecord {
    var user: UserRecord? = null
    var id: Long = 0
    var userId: Long = 0
    var sendingBoxId: ByteArray? = null
    var receivingBoxId: ByteArray? = null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        return id == (other as FriendRecord).id
    }

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String =
        "FriendRecord{id=$id, userId=$userId, sendingBoxId=${Hex.toHexString(sendingBoxId)}, " +
                "receivingBoxId=${Hex.toHexString(receivingBoxId)}}"
}
