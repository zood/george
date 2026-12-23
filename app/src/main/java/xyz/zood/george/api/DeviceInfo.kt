package xyz.zood.george.api
import androidx.annotation.Size
import xyz.zood.george.Constants
import java.util.Objects

/** No no-arg constructor: Gson allocates it without running a constructor. */
class DeviceInfo(
    @field:Size(Constants.DEVICE_ID_SIZE.toLong()) val id: ByteArray?,
    val manufacturer: String?,
    val model: String?,
    val os: String?,
    val osVersion: String?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as DeviceInfo
        return id.contentEquals(other.id) &&
                manufacturer == other.manufacturer &&
                model == other.model &&
                os == other.os &&
                osVersion == other.osVersion
    }

    override fun hashCode(): Int {
        var result = Objects.hash(manufacturer, model, os, osVersion)
        result = 31 * result + id.contentHashCode()
        return result
    }
}
