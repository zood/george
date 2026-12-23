package xyz.zood.george.api
import android.location.Location
import androidx.annotation.CheckResult
import androidx.annotation.IntRange
import androidx.annotation.StringDef
import xyz.zood.george.Constants
import xyz.zood.george.L
import xyz.zood.george.database.MovementType
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.util.Objects

/**
 * UserComm is the plaintext of a user-to-user message, which is encrypted before it leaves the
 * device. Its JSON is the protocol between clients, pinned by ProtocolGoldenTest and
 * UserCommGoldenTest. latitude, longitude and time are primitives, so they're always serialized,
 * as 0.0 or 0 when unset.
 */
class UserComm private constructor() {

    var type: CommType? = null
    var dropBox: ByteArray? = null

    var avatar: ByteArray? = null

    // location_info
    var latitude: Double = 0.0
    var longitude: Double = 0.0
    var time: Long = 0
    var accuracy: Float? = null
    var speed: Float? = null
    var bearing: Float? = null
    var movement: String? = null
    var batteryLevel: Int? = null
    var batteryCharging: Boolean? = null

    // location_update_request_received
    @LocationUpdateRequestAction
    var locationUpdateRequestAction: String? = null

    // debug
    var debugData: String? = null

    // for device_info comm type
    var deviceInfo: DeviceInfo? = null

    @Retention(AnnotationRetention.SOURCE)
    @StringDef(
        LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON,
        LOCATION_UPDATE_REQUEST_ACTION_STARTING,
        LOCATION_UPDATE_REQUEST_ACTION_FINISHED,
    )
    annotation class LocationUpdateRequestAction

    fun isValid(): Boolean {
        val t = type ?: return false

        return when (t) {
            CommType.AvatarRequest -> true
            CommType.AvatarUpdate -> avatar != null
            CommType.BrowseDevices -> true
            CommType.Debug -> debugData != null
            CommType.DeviceInfo -> deviceInfo != null
            CommType.LocationSharingGrant -> {
                val box = dropBox
                box != null && box.size == Constants.DROP_BOX_ID_LENGTH
            }
            CommType.LocationSharingRevocation -> true
            CommType.LocationInfo -> {
                if (latitude < -90 || latitude > 90) {
                    return false
                }
                if (longitude < -180 || longitude > 180) {
                    return false
                }
                if (time <= 0) {
                    return false
                }
                val battery = batteryLevel
                if (battery != null && (battery < -1 || battery > 100)) {
                    return false
                }
                true
            }
            CommType.LocationUpdateRequest -> true
            CommType.LocationUpdateRequestReceived -> when (locationUpdateRequestAction) {
                LOCATION_UPDATE_REQUEST_ACTION_STARTING,
                LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON,
                LOCATION_UPDATE_REQUEST_ACTION_FINISHED -> true
                else -> false
            }
            CommType.Scream -> true
            CommType.ScreamBegan -> true
            CommType.Unknown -> {
                L.i("encountered unknown commtype. probably from a different version of Zood")
                false
            }
        }
    }

    @CheckResult
    fun toJSON(): ByteArray = OscarClient.sGson.toJson(this).toByteArray(Constants.utf8)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as UserComm
        return other.latitude.compareTo(latitude) == 0 &&
                other.longitude.compareTo(longitude) == 0 &&
                time == other.time &&
                type == other.type &&
                dropBox.contentEquals(other.dropBox) &&
                avatar.contentEquals(other.avatar) &&
                // Objects.equals, not ==: Kotlin's == on Float? is IEEE (NaN != NaN, -0f == 0f)
                Objects.equals(accuracy, other.accuracy) &&
                Objects.equals(speed, other.speed) &&
                Objects.equals(bearing, other.bearing) &&
                movement == other.movement &&
                batteryLevel == other.batteryLevel &&
                batteryCharging == other.batteryCharging &&
                locationUpdateRequestAction == other.locationUpdateRequestAction &&
                debugData == other.debugData &&
                deviceInfo == other.deviceInfo
    }

    override fun hashCode(): Int {
        var result = Objects.hash(
            type, latitude, longitude, time, accuracy, speed, bearing, movement, batteryLevel,
            batteryCharging, locationUpdateRequestAction, debugData, deviceInfo
        )
        result = 31 * result + dropBox.contentHashCode()
        result = 31 * result + avatar.contentHashCode()
        return result
    }

    companion object {
        const val LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON = "too_soon"
        const val LOCATION_UPDATE_REQUEST_ACTION_STARTING = "starting"
        const val LOCATION_UPDATE_REQUEST_ACTION_FINISHED = "finished"

        private fun of(type: CommType): UserComm {
            val c = UserComm()
            c.type = type
            return c
        }

        @CheckResult
        fun newAvatarRequest(): UserComm = of(CommType.AvatarRequest)

        @CheckResult
        fun newAvatarUpdate(avatarData: ByteArray): UserComm {
            val c = of(CommType.AvatarUpdate)
            c.avatar = avatarData
            return c
        }

        @CheckResult
        fun newDebug(data: String): UserComm {
            val c = of(CommType.Debug)
            c.debugData = data
            return c
        }

        @CheckResult
        fun newDeviceInfo(deviceInfo: DeviceInfo): UserComm {
            val c = of(CommType.DeviceInfo)
            c.deviceInfo = deviceInfo
            return c
        }

        @CheckResult
        fun newLocationSharingGrant(boxId: ByteArray): UserComm {
            val c = of(CommType.LocationSharingGrant)
            c.dropBox = boxId
            return c
        }

        @CheckResult
        fun newLocationSharingRevocation(): UserComm = of(CommType.LocationSharingRevocation)

        @CheckResult
        fun newLocationUpdateRequest(): UserComm = of(CommType.LocationUpdateRequest)

        @CheckResult
        fun newLocationUpdateRequestReceived(@LocationUpdateRequestAction action: String?): UserComm {
            val c = of(CommType.LocationUpdateRequestReceived)
            c.locationUpdateRequestAction = action
            return c
        }

        @CheckResult
        fun newLocationInfo(
            l: Location,
            movement: MovementType?,
            @IntRange(from = 0, to = 100) batteryLevel: Int?,
            batteryCharging: Boolean,
        ): UserComm {
            val c = of(CommType.LocationInfo)
            c.latitude = l.latitude
            c.longitude = l.longitude
            c.time = l.time
            if (l.hasAccuracy()) {
                c.accuracy = l.accuracy
            }
            if (l.hasSpeed()) {
                c.speed = l.speed
            }
            if (l.hasBearing() && l.bearing != 0.0f) {
                c.bearing = l.bearing
            }
            if (movement != null) {
                c.movement = movement.`val`
            }
            c.batteryLevel = batteryLevel
            c.batteryCharging = batteryCharging
            return c
        }

        fun newScream(): UserComm = of(CommType.Scream)

        fun newScreamBegan(): UserComm = of(CommType.ScreamBegan)

        // fromJSON parses a UserComm. It returns null for an empty payload.
        @CheckResult
        fun fromJSON(bytes: ByteArray): UserComm? {
            val isr = InputStreamReader(ByteArrayInputStream(bytes))
            return OscarClient.sGson.fromJson(isr, UserComm::class.java)
        }
    }
}
