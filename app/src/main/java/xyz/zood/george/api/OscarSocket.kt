package xyz.zood.george.api
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.TlsVersion
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import xyz.zood.george.App
import xyz.zood.george.Config
import xyz.zood.george.Constants
import xyz.zood.george.L
import xyz.zood.george.crypto.EncryptedData
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * OscarSocket is a websocket to oscar for watching drop boxes and receiving push notifications.
 * Its binary framing is protocol: a command byte and a box id, or a message byte, a box id and
 * JSON.
 */
class OscarSocket(private val listener: Listener) {

    private var socket: WebSocket? = null

    @AnyThread
    fun connect(accessToken: String) {
        L.i("socket.connect")
        handler.post {
            try {
                val connSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_2, TlsVersion.TLS_1_3)
                    .cipherSuites(
                        CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                    )
                    .build()
                val client = OkHttpClient.Builder()
                    .connectionSpecs(listOf(connSpec))
                    .addInterceptor(Interceptor { chain ->
                        val request = chain.request().newBuilder()
                            .addHeader("Sec-Websocket-Protocol", accessToken)
                            .build()
                        chain.proceed(request)
                    })
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .writeTimeout(10, TimeUnit.SECONDS)
                    .pingInterval(10, TimeUnit.SECONDS)
                    .build()
                val url = Config.wsScheme() + "://" + Config.apiAddress() + "/1/sockets"
                val req = Request.Builder().url(url).build()
                socket = client.newWebSocket(req, InternalSocketListener())
            } catch (t: Throwable) {
                L.w("Exception trying to connect oscar socket", t)
                App.runInBackground { listener.onDisconnect(CLOSE_CODE_NETWORK_FAILURE, "No network available") }
            }
        }
    }

    @AnyThread
    fun disconnect() {
        L.i("socket.cancel")
        val s = socket
        if (s != null) {
            s.cancel()
        }
    }

    @AnyThread
    fun watch(boxId: ByteArray) {
        handler.post {
            val s = socket
            if (s != null) {
                val msg = ByteArray(boxId.size + 1)
                msg[0] = SOCKET_CMD_WATCH
                System.arraycopy(boxId, 0, msg, 1, boxId.size)
                s.send(msg.toByteString())
            }
        }
    }

    //region Message handlers

    private fun handleDroppedPackage(bytes: ByteArray) {
        // Message prefix + drop box id + json (at least opening and closing brackets)
        val minSize = 1 + Constants.DROP_BOX_ID_LENGTH + 2
        if (bytes.size < minSize) {
            L.w("OS.handleDroppedPackage found an unreasonably short message: " + bytes.size)
            return
        }
        val boxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        System.arraycopy(bytes, 1, boxId, 0, Constants.DROP_BOX_ID_LENGTH)
        val pkgOffset = 1 + Constants.DROP_BOX_ID_LENGTH
        val isr = InputStreamReader(ByteArrayInputStream(bytes, pkgOffset, bytes.size - pkgOffset))
        // TODO: a null result (empty JSON) is delivered as-is, and the listener fails on it.
        val pkg = OscarClient.sGson.fromJson(isr, EncryptedData::class.java)
        App.runInBackground { listener.onPackageReceived(boxId, pkg) }
    }

    private fun handlePushNotification(bytes: ByteArray) {
        L.i("OS.handlePushNotification")
        val isr = InputStreamReader(ByteArrayInputStream(bytes, 1, bytes.size - 1))
        val pn = OscarClient.sGson.fromJson(isr, PushNotification::class.java)
        if (!pn.isValid()) {
            L.i("OS.handlePushNotification received an invalid notification")
            return
        }
        App.runInBackground { listener.onPushNotificationReceived(pn) }
    }

    //endregion

    //region Internal websocket listener

    private inner class InternalSocketListener : WebSocketListener() {
        @WorkerThread
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            handler.post { socket = null }
            App.runInBackground { listener.onDisconnect(code, reason) }
        }

        @WorkerThread
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            L.w("ISL.onFailure")
            var err: OscarError? = null
            if (response != null) {
                err = OscarError.fromResponseBody(response.body)
            }
            handler.post { socket = null }
            App.runInBackground {
                if (err != null && err.code == OscarError.ERROR_INVALID_ACCESS_TOKEN) {
                    listener.onDisconnect(CLOSE_CODE_INVALID_TOKEN, "Invalid access token")
                } else {
                    listener.onDisconnect(CLOSE_CODE_UNKNOWN_ERROR, t.localizedMessage)
                }
            }
        }

        @WorkerThread
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (bytes.size < 3) {
                L.i("ISL received a null (or trivially small) message")
                return
            }
            val data = bytes.toByteArray()
            try {
                when (data[0]) {
                    SOCKET_MSG_PACKAGE -> handleDroppedPackage(data)
                    SOCKET_MSG_PUSH_NOTIFICATION -> handlePushNotification(data)
                    else -> L.w("Unknown message type received on oscar socket: " + data[0])
                }
            } catch (t: Throwable) {
                L.w("OscarSocket.ISL exception", t)
            }
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            App.runInBackground { listener.onConnect() }
        }
    }

    //endregion

    //region Listener interface

    interface Listener {
        @WorkerThread
        fun onConnect()

        @WorkerThread
        fun onDisconnect(code: Int, reason: String?)

        @WorkerThread
        fun onPackageReceived(boxId: ByteArray, data: EncryptedData)

        @WorkerThread
        fun onPushNotificationReceived(notification: PushNotification)
    }

    //endregion

    companion object {
        @Suppress("unused")
        private const val SOCKET_CMD_NOP: Byte = 0
        private const val SOCKET_CMD_WATCH: Byte = 1
        @Suppress("unused")
        private const val SOCKET_CMD_IGNORE: Byte = 2

        private const val SOCKET_MSG_PACKAGE: Byte = 1
        private const val SOCKET_MSG_PUSH_NOTIFICATION: Byte = 2

        const val CLOSE_CODE_NETWORK_FAILURE = 4000
        const val CLOSE_CODE_INVALID_TOKEN = 4001
        const val CLOSE_CODE_UNKNOWN_ERROR = 4002

        private val handler: Handler

        init {
            val thread = HandlerThread("OscarSocket")
            thread.start()
            handler = Handler(thread.looper)
        }
    }
}
