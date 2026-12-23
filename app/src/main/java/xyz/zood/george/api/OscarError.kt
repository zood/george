package xyz.zood.george.api
import com.google.gson.annotations.SerializedName
import okhttp3.ResponseBody
import retrofit2.Response
import xyz.zood.george.L
import java.io.Reader
class OscarError {
    @field:SerializedName("error_message")
    var message: String? = null

    @field:SerializedName("error_code")
    var code: Int = 0

    override fun toString(): String = "OscarError{message='$message', code=$code}"

    @Suppress("unused")
    companion object {
        const val ERROR_NONE = 0
        const val ERROR_INTERNAL = 1
        const val ERROR_BAD_REQUEST = 2
        const val ERROR_INVALID_USERNAME = 3
        const val ERROR_INVALID_PUBLIC_KEY = 4
        const val ERROR_INVALID_WRAPPED_SECRET_KEY = 5
        const val ERROR_INVALID_WRAPPED_SECRET_KEY_NONCE = 6
        const val ERROR_INVALID_WRAPPED_SYMMETRIC_KEY = 7
        const val ERROR_INVALID_WRAPPED_SYMMETRIC_KEY_NONCE = 8
        const val ERROR_INVALID_PASSWORD_SALT = 9
        const val ERROR_USERNAME_NOT_AVAILABLE = 10
        const val ERROR_NOT_FOUND = 11
        const val ERROR_INSUFFICIENT_PERMISSION = 12
        const val ERROR_ARGON2I_OPS_LIMIT_TOO_LOW = 13
        const val ERROR_ARGON2I_MEM_LIMIT_TOO_LOW = 14
        const val ERROR_INVALID_ACCESS_TOKEN = 15
        const val ERROR_USER_NOT_FOUND = 16
        const val ERROR_CHALLENGE_NOT_FOUND = 17
        const val ERROR_CHALLENGE_EXPIRED = 18
        const val ERROR_LOGIN_FAILED = 19
        const val ERROR_BACKUP_NOT_FOUND = 20
        const val ERROR_INVALID_EMAIL = 21
        const val ERROR_MISSING_VERIFICATION_TOKEN = 22
        const val ERROR_INVALID_PASSWORD_HASH_ALGORITHM = 23

        private fun fromReader(r: Reader): OscarError? =
            try {
                OscarClient.sGson.fromJson(r, OscarError::class.java)
            } catch (t: Throwable) {
                L.w("can't deserialize OscarError", t)
                null
            }

        fun fromResponse(r: Response<*>): OscarError? {
            r.errorBody().use { errBody ->
                if (errBody == null) {
                    return null
                }
                return fromReader(errBody.charStream())
            }
        }

        fun fromResponseBody(rb: ResponseBody?): OscarError? {
            if (rb == null) {
                return null
            }
            return fromReader(rb.charStream())
        }
    }
}
