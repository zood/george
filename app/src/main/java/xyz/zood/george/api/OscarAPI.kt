package xyz.zood.george.api
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.PartMap
import retrofit2.http.Path
import retrofit2.http.Query
import xyz.zood.george.crypto.EncryptedData

/**
 * OscarAPI is the Retrofit service for oscar. Its members must be functions, not Kotlin
 * properties, because Retrofit reads the annotations of interface methods. @JvmSuppressWildcards
 * keeps `? extends` wildcards, which Retrofit rejects, out of the generic parameter types.
 */
@JvmSuppressWildcards
interface OscarAPI {
    @POST("users/me/fcm-tokens")
    fun addFcmToken(@Body body: Map<String, String>): Call<Void>

    @POST("sessions/{username}/challenge-response")
    fun completeAuthenticationChallenge(@Path("username") username: String, @Body response: FinishedAuthenticationChallenge): Call<LoginResponse>

    @POST("users")
    fun createUser(@Body user: User): Call<CreateUserResponse>

    @DELETE("users/me/fcm-tokens/{fcmToken}")
    fun deleteFcmToken(@Path("fcmToken") fcmToken: String): Call<Void>

    @DELETE("messages/{messageId}")
    fun deleteMessage(@Path("messageId") msgId: Long): Call<Void>

    // deleteUser deletes the account, with its messages, sessions and backup.
    @DELETE("users/me")
    fun deleteUser(): Call<Void>

    @Multipart
    @POST("drop-boxes/send")
    fun dropMultiplePackages(@PartMap packages: Map<String, EncryptedData>): Call<Void>

    @PUT("drop-boxes/{boxId}")
    fun dropPackage(@Path("boxId") hexId: String, @Body pkg: EncryptedData): Call<Void>

    @POST("sessions/{username}/challenge")
    fun getAuthenticationChallenge(@Path("username") username: String): Call<AuthenticationChallenge>

    @GET("users/me/backup")
    fun getDatabaseBackup(): Call<EncryptedData>

    @GET("messages/{msgId}")
    fun getMessage(@Path("msgId") msgId: Long): Call<Message>

    @GET("messages")
    fun getMessages(): Call<Array<Message>>

    @GET("public-key")
    fun getServerPublicKey(): Call<ServerPublicKeyResponse>

    @GET("users/{id}")
    fun getUser(@Path("id") hexId: String): Call<LimitedUserInfoUnchecked>

    @GET("drop-boxes/{boxId}")
    fun pickUpPackage(@Path("boxId") hexId: String): Call<EncryptedData>

    @PUT("users/me/backup")
    fun saveDatabaseBackup(@Body snapshot: EncryptedData): Call<Void>

    @GET("users")
    fun searchForUser(@Query("username") username: String): Call<SearchUserResult>

    @POST("users/{userId}/messages")
    fun sendMessage(@Path("userId") hexUserId: String, @Body msg: OutboundMessage): Call<Void>
}
