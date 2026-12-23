package xyz.zood.george.database
import kotlin.math.cos
import kotlin.math.pow

class FriendLocation internal constructor(
    val friendId: Long,
    val latitude: Double,
    val longitude: Double,
    val time: Long,
    val accuracy: Float?,
    val speed: Float?,
    /** The person's bearing, in degrees */
    val bearing: Float?,
    val movement: MovementType,
    val batteryLevel: Int?,
    val batteryCharging: Boolean?,
) {
    // getAccuracyRadiusInPixels returns the radius, in pixels at zoomLevel, of the circle that
    // shows the location's accuracy. It returns 0 when the accuracy is missing or not positive.
    fun getAccuracyRadiusInPixels(zoomLevel: Double): Float {
        val acc = accuracy
        if (acc == null || acc <= 0f) {
            return 0f
        }
        // https://groups.google.com/g/google-maps-js-api-v3/c/hDRO4oHVSeM/m/osOYQYXg2oUJ
        val metersPerPixel = 156543.03392 * cos(latitude * Math.PI / 180) / 2.0.pow(zoomLevel)
        return (acc / metersPerPixel).toFloat()
    }

    override fun toString(): String =
        "FriendLocation{friendId=$friendId, latitude=$latitude, longitude=$longitude, time=$time, " +
                "accuracy=$accuracy, speed=$speed, bearing=$bearing, movement='$movement', " +
                "batteryLevel=$batteryLevel, batteryCharging=$batteryCharging}"
}
