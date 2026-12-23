package xyz.zood.george.api
import android.content.Context
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.WorkerThread
import com.google.gson.FieldNamingPolicy
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.TlsVersion
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import xyz.zood.george.Config
import xyz.zood.george.Hex
import xyz.zood.george.L
import xyz.zood.george.Sodium
import xyz.zood.george.api.adapter.BytesToBase64Adapter
import xyz.zood.george.api.adapter.CommTypeAdapter
import xyz.zood.george.api.task.AddFcmTokenTask
import xyz.zood.george.api.task.DeleteFcmTokenTask
import xyz.zood.george.api.task.DeleteMessageTask
import xyz.zood.george.api.task.OscarTask
import xyz.zood.george.api.task.QueueConverter
import xyz.zood.george.api.task.SendMessageTask
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.UserRecord
import xyz.zood.george.queue.PersistentQueue
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

object OscarClient {

    // sGson is the Gson configuration for every JSON format, pinned by ProtocolGoldenTest.
    val sGson: Gson = GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
        .registerTypeAdapter(ByteArray::class.java, BytesToBase64Adapter())
        .registerTypeAdapter(CommType::class.java, CommTypeAdapter())
        .disableHtmlEscaping()
        .create()

    @Volatile
    private var sQueue: PersistentQueue<OscarTask>? = null
    private const val QUEUE_FILENAME = "oscar.queue"
    private val sApiCache = ConcurrentHashMap<String, WeakReference<OscarAPI>>()

    fun newInstance(accessToken: String?): OscarAPI {
        // check if we already have an API object for this token around
        // However, if the token is null, just create a new api object, because
        // ConcurrentHashMap doesn't support null keys
        if (accessToken != null) {
            val ref = sApiCache[accessToken]
            if (ref != null) {
                val cached = ref.get()
                if (cached != null) {
                    return cached
                }
            }
        }

        val url = Config.httpScheme() + "://" + Config.apiAddress() + "/1/"
        val httpBuilder = OkHttpClient.Builder()
        val connSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_2)
            .cipherSuites(
                CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
            )
            .build()
        httpBuilder.connectionSpecs(listOf(connSpec))
//        val interceptor = HttpLoggingInterceptor()
//        interceptor.setLevel(HttpLoggingInterceptor.Level.BODY)
//        httpBuilder.addInterceptor(interceptor)
        if (accessToken != null) {
            httpBuilder.addInterceptor(Interceptor { chain ->
                val request = chain.request().newBuilder()
                    .addHeader("X-Oscar-Access-Token", accessToken)
                    .build()
                chain.proceed(request)
            })
        }
        val retrofit = Retrofit.Builder()
            .baseUrl(url)
            .addConverterFactory(GsonConverterFactory.create(sGson))
            .client(httpBuilder.build())
            .build()

        // if the access token is not null, store it in our cache
        val api = retrofit.create(OscarAPI::class.java)
        if (accessToken != null) {
            sApiCache[accessToken] = WeakReference(api)
        }
        return api
    }

    //region Convenience methods some API methods

    @CheckResult
    @AnyThread
    fun getQueue(context: Context): PersistentQueue<OscarTask> {
        synchronized(OscarClient::class.java) {
            var q = sQueue
            if (q == null) {
                q = PersistentQueue(context, QUEUE_FILENAME, QueueConverter())
                sQueue = q
            }
            return q
        }
    }

    // immediatelySendMessage sends comm to toUser and waits for the server to accept it. It
    // returns null on success, or an error description.
    @WorkerThread
    @CheckResult
    fun immediatelySendMessage(toUser: UserRecord, accessToken: String, keyPair: KeyPair, comm: UserComm, urgent: Boolean, isTransient: Boolean): String? {
        val encMsg = Sodium.publicKeyEncrypt(comm.toJSON(), toUser.publicKey, keyPair.secretKey)
            ?: return "Encrypting msg to ${toUser.username} failed."

        val om = OutboundMessage()
        om.cipherText = encMsg.cipherText
        om.nonce = encMsg.nonce
        om.urgent = urgent
        om.isTransient = isTransient

        val api = newInstance(accessToken)
        try {
            val response = api.sendMessage(Hex.toHexString(toUser.userId), om).execute()
            if (response.isSuccessful) {
                return null
            }
            val err = OscarError.fromResponse(response)
            if (err != null) {
                return err.toString()
            }
            return "Unknown server error received while sending message"
        } catch (ex: IOException) {
            return "Network error: " + ex.localizedMessage
        }
    }

    @WorkerThread
    fun queueAddFcmToken(context: Context, accessToken: String, fcmToken: String) {
        val aftt = AddFcmTokenTask(accessToken, Collections.singletonMap("token", fcmToken))
        getQueue(context).offer(aftt)
    }

    @WorkerThread
    fun queueDeleteFcmToken(context: Context, accessToken: String, fcmToken: String) {
        val dftt = DeleteFcmTokenTask(accessToken, fcmToken)
        getQueue(context).offer(dftt)
    }

    @WorkerThread
    fun queueDeleteMessage(context: Context, accessToken: String, msgId: Long) {
        val dmt = DeleteMessageTask(accessToken, msgId)
        getQueue(context).offer(dmt)
    }

    // queueSendMessage encrypts a message for toUser and adds it to the queue for TaskSender. It
    // returns null on success, or an error description.
    @WorkerThread
    @CheckResult
    fun queueSendMessage(queue: PersistentQueue<OscarTask>, toUser: UserRecord, keyPair: KeyPair, accessToken: String, msgBytes: ByteArray, urgent: Boolean, isTransient: Boolean): String? {
        val encMsg = Sodium.publicKeyEncrypt(msgBytes, toUser.publicKey, keyPair.secretKey)
        if (encMsg == null) {
            val msg = "Encrypting msg to ${toUser.username} failed."
            L.w(msg)
            return msg
        }
        val smt = SendMessageTask(accessToken, Hex.toHexString(toUser.userId), encMsg, urgent, isTransient)
        queue.offer(smt)
        return null
    }

    //endregion
}
