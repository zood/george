package xyz.zood.george
import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.Size
import androidx.appcompat.app.AppCompatDelegate
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.MovementType
import java.security.SecureRandom

/**
 * Prefs holds the account's secrets and the app's settings, in the "secrets" SharedPreferences.
 * Key names, value types and encodings (hex byte arrays, raw long bits for coordinates) are
 * pinned by PersistenceGoldenTest, because existing users' prefs must keep working after an
 * upgrade.
 */
class Prefs private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    @AnyThread
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun getBytes(key: String): ByteArray? {
        val hex = prefs.getString(key, null)
        if (hex == null) {
            return null
        }
        return Hex.toBytes(hex)
    }

    private fun setBytes(bytes: ByteArray?, key: String) {
        if (bytes != null) {
            prefs.edit().putString(key, Hex.toHexString(bytes)).apply()
        } else {
            prefs.edit().putString(key, null).apply()
        }
    }

    var keyPair: KeyPair?
        get() {
            val secKey = getBytes(KEY_SECRET_KEY)
            val pubKey = getBytes(KEY_PUBLIC_KEY)
            if (secKey == null || pubKey == null) {
                return null
            }
            val kp = KeyPair()
            kp.secretKey = secKey
            kp.publicKey = pubKey
            return kp
        }
        set(kp) {
            if (kp != null) {
                setBytes(kp.secretKey, KEY_SECRET_KEY)
                setBytes(kp.publicKey, KEY_PUBLIC_KEY)
            } else {
                setBytes(null, KEY_SECRET_KEY)
                setBytes(null, KEY_PUBLIC_KEY)
            }
        }

    var passwordSalt: ByteArray?
        get() = getBytes(KEY_PASSWORD_SALT)
        set(salt) = setBytes(salt, KEY_PASSWORD_SALT)

    var symmetricKey: ByteArray?
        get() = getBytes(KEY_SYMMETRIC_KEY)
        set(symKey) = setBytes(symKey, KEY_SYMMETRIC_KEY)

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(token) {
            // so we never have to deal with checking for empty strings anywhere else in the app
            val value = if (token.isNullOrEmpty()) null else token
            prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()
        }

    var userId: ByteArray?
        get() = getBytes(KEY_USER_ID)
        set(id) = setBytes(id, KEY_USER_ID)

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(username) = prefs.edit().putString(KEY_USERNAME, username).apply()

    var fcmToken: String?
        get() = prefs.getString(KEY_FCM_TOKEN, null)
        set(token) = prefs.edit().putString(KEY_FCM_TOKEN, token).apply()

    var cameraPosition: CameraPosition?
        get() {
            if (!prefs.getBoolean(KEY_CAMERA_POSITION_SAVED, false)) {
                return null
            }

            var bearing = 0.0
            try {
                bearing = prefs.getFloat(KEY_CAMERA_POSITION_BEARING, 0f).toDouble()
            } catch (_: Throwable) {
            }
            var tilt = 0.0
            try {
                tilt = prefs.getFloat(KEY_CAMERA_POSITION_TILT, 0f).toDouble()
            } catch (_: Throwable) {
            }
            var zoom = 0.0
            try {
                zoom = prefs.getFloat(KEY_CAMERA_POSITION_ZOOM, 0f).toDouble()
            } catch (_: Throwable) {
            }
            // Stored as raw long bits (Double.doubleToRawLongBits).
            val lat = Double.fromBits(prefs.getLong(KEY_CAMERA_POSITION_LATITUDE, 0L))
            val lng = Double.fromBits(prefs.getLong(KEY_CAMERA_POSITION_LONGITUDE, 0L))

            return CameraPosition.Builder().bearing(bearing).target(LatLng(lat, lng)).tilt(tilt).zoom(zoom).build()
        }
        set(pos) {
            if (pos == null || pos.target == null) {
                prefs.edit().putBoolean(KEY_CAMERA_POSITION_SAVED, false).apply()
                return
            }

            val target = pos.target!!
            prefs.edit()
                .putFloat(KEY_CAMERA_POSITION_BEARING, pos.bearing.toFloat())
                .putFloat(KEY_CAMERA_POSITION_TILT, pos.tilt.toFloat())
                .putFloat(KEY_CAMERA_POSITION_ZOOM, pos.zoom.toFloat())
                // toRawBits == Double.doubleToRawLongBits (toBits() would canonicalize NaNs)
                .putLong(KEY_CAMERA_POSITION_LATITUDE, target.latitude.toRawBits())
                .putLong(KEY_CAMERA_POSITION_LONGITUDE, target.longitude.toRawBits())
                .putBoolean(KEY_CAMERA_POSITION_SAVED, true)
                .apply()
        }

    var lastLocationUpdateTime: Long
        get() = prefs.getLong(KEY_LAST_LOCATION_UPDATE_TIME, 0L)
        set(time) = prefs.edit().putLong(KEY_LAST_LOCATION_UPDATE_TIME, time).apply()

    var currentMovement: MovementType
        get() = MovementType.get(prefs.getString(KEY_CURRENT_MOVEMENT, null))
        set(mvmt) = prefs.edit().putString(KEY_CURRENT_MOVEMENT, mvmt.`val`).apply()

    // getDeviceId returns the device's id, generating and storing a random one on first use.
    @Size(Constants.DEVICE_ID_SIZE.toLong())
    @CheckResult
    fun getDeviceId(): ByteArray {
        val existing = getBytes(KEY_DEVICE_ID)
        if (existing != null) {
            return existing
        }
        val deviceId = ByteArray(Constants.DEVICE_ID_SIZE)
        SecureRandom().nextBytes(deviceId)
        setBytes(deviceId, KEY_DEVICE_ID)
        return deviceId
    }

    val shownOnboarding: Boolean
        get() = prefs.getBoolean(KEY_SHOWN_ONBOARDING, false)

    fun setShownOnboarding() {
        prefs.edit().putBoolean(KEY_SHOWN_ONBOARDING, true).apply()
    }

    // getNightMode returns the theme the user picked: AppCompatDelegate's MODE_NIGHT_FOLLOW_SYSTEM,
    // MODE_NIGHT_NO, or MODE_NIGHT_YES.
    @get:AppCompatDelegate.NightMode
    @setparam:AppCompatDelegate.NightMode
    var nightMode: Int
        get() = prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        set(mode) = prefs.edit().putInt(KEY_NIGHT_MODE, mode).apply()

    companion object {
        @Volatile
        private var sPrefs: Prefs? = null

        private const val KEY_SECRET_KEY = "key_secret_key"
        private const val KEY_PUBLIC_KEY = "key_public_key"
        private const val KEY_PASSWORD_SALT = "key_password_salt"
        private const val KEY_SYMMETRIC_KEY = "key_symmetric_key"
        private const val KEY_ACCESS_TOKEN = "key_access_token"
        private const val KEY_USER_ID = "key_user_id"
        private const val KEY_FCM_TOKEN = "fcm_token"
        private const val KEY_USERNAME = "key_username"

        private const val KEY_CAMERA_POSITION_SAVED = "camera_position_saved"
        private const val KEY_CAMERA_POSITION_LATITUDE = "camera_position_latitude"
        private const val KEY_CAMERA_POSITION_LONGITUDE = "camera_position_longitude"
        private const val KEY_CAMERA_POSITION_BEARING = "camera_position_bearing"
        private const val KEY_CAMERA_POSITION_TILT = "camera_position_tilt"
        private const val KEY_CAMERA_POSITION_ZOOM = "camera_position_zoom"
        private const val KEY_LAST_LOCATION_UPDATE_TIME = "last_location_update_time"
        private const val KEY_CURRENT_MOVEMENT = "current_movement"

        private const val KEY_DEVICE_ID = "device_id"

        private const val KEY_SHOWN_ONBOARDING = "shown_onboarding"

        private const val KEY_NIGHT_MODE = "night_mode"

        fun get(context: Context): Prefs {
            synchronized(Prefs::class.java) {
                var p = sPrefs
                if (p == null) {
                    p = Prefs(context)
                    sPrefs = p
                }
                return p
            }
        }
    }
}
