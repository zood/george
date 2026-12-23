package xyz.zood.george

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import xyz.zood.george.api.FinishedAuthenticationChallenge
import xyz.zood.george.api.OscarAPI
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OutboundMessage
import xyz.zood.george.api.User
import xyz.zood.george.crypto.EncryptedData
import java.util.regex.Pattern

/**
 * OscarApiRequestTest pins the HTTP requests that Retrofit builds from OscarAPI: method, URL,
 * content type and body. It doesn't use the network, because Call.request() only builds the
 * request. The goldens in `assets/oscar-api-golden.json` are the requests the released app
 * sends. To record them again, for an intentional protocol change only, run with
 * `-e recordApiGolden true`.
 */
@RunWith(AndroidJUnit4::class)
class OscarApiRequestTest {

    // The converters match OscarClient.newInstance. validateEagerly parses every method when the
    // service is created.
    private val api: OscarAPI = Retrofit.Builder()
        .baseUrl("https://api.example.invalid/1/")
        .addConverterFactory(GsonConverterFactory.create(OscarClient.sGson))
        .validateEagerly(true)
        .build()
        .create(OscarAPI::class.java)

    private fun ed(tag: String): EncryptedData {
        val e = EncryptedData()
        e.cipherText = "ct-$tag".toByteArray()
        e.nonce = "nonce-$tag".toByteArray()
        return e
    }

    private fun calls(): Map<String, Call<*>> {
        val user = User()
        user.username = "alice"
        user.passwordSalt = "salt".toByteArray()
        user.passwordHashAlgorithm = "argon2id13"
        user.passwordHashOperationsLimit = 30
        user.passwordHashMemoryLimit = 67108864
        user.publicKey = "pk".toByteArray()
        user.wrappedSecretKey = "wsk".toByteArray()
        user.wrappedSecretKeyNonce = "wskn".toByteArray()
        user.wrappedSymmetricKey = "wsym".toByteArray()
        user.wrappedSymmetricKeyNonce = "wsymn".toByteArray()
        user.email = "a@example.invalid"

        val fac = FinishedAuthenticationChallenge()
        fac.challenge = ed("challenge")
        fac.creationDate = ed("date")

        val out = OutboundMessage()
        out.cipherText = "msg".toByteArray()
        out.nonce = "msgnonce".toByteArray()
        out.urgent = true
        out.isTransient = true

        val packages = LinkedHashMap<String, EncryptedData>()
        packages["0a0b"] = ed("first")
        packages["0c0d"] = ed("second")

        val fcmBody = LinkedHashMap<String, String>()
        fcmBody["token"] = "fcm-token"

        val calls = LinkedHashMap<String, Call<*>>()
        calls["addFcmToken"] = api.addFcmToken(fcmBody)
        calls["completeAuthenticationChallenge"] = api.completeAuthenticationChallenge("alice", fac)
        calls["createUser"] = api.createUser(user)
        calls["deleteFcmToken"] = api.deleteFcmToken("fcm-token")
        calls["deleteMessage"] = api.deleteMessage(42L)
        calls["dropMultiplePackages"] = api.dropMultiplePackages(packages)
        calls["dropPackage"] = api.dropPackage("0a0b", ed("single"))
        calls["getAuthenticationChallenge"] = api.getAuthenticationChallenge("alice")
        calls["getDatabaseBackup"] = api.getDatabaseBackup()
        calls["getMessage"] = api.getMessage(7L)
        calls["getMessages"] = api.getMessages()
        calls["getServerPublicKey"] = api.getServerPublicKey()
        calls["getUser"] = api.getUser("00ff")
        calls["pickUpPackage"] = api.pickUpPackage("0a0b")
        calls["saveDatabaseBackup"] = api.saveDatabaseBackup(ed("backup"))
        calls["searchForUser"] = api.searchForUser("alice")
        calls["sendMessage"] = api.sendMessage("00ff", out)
        return calls
    }

    private fun render(r: Request): String {
        val body = r.body()
        var contentType = "-"
        val buffer = Buffer()
        if (body != null) {
            val mediaType = body.contentType()
            if (mediaType != null) {
                contentType = mediaType.toString()
            }
            body.writeTo(buffer)
        }
        var text = "${r.method()} ${r.url()}\n$contentType\n${buffer.readUtf8()}"
        // multipart boundaries are random UUIDs
        val m = Pattern.compile("boundary=([^;\\s]+)").matcher(contentType)
        if (m.find()) {
            text = text.replace(m.group(1)!!, "BOUNDARY")
        }
        return text
    }

    @Test
    fun requestsMatchGolden() {
        val produced = LinkedHashMap<String, String>()
        for ((name, call) in calls()) {
            produced[name] = render(call.request())
        }
        if (InstrumentationRegistry.getArguments().getString("recordApiGolden") == "true") {
            // JSON-escape so each entry is a single logcat line
            for ((k, v) in produced) {
                Log.i("OscarApiGolden", "$k\t" + OscarClient.sGson.toJson(v))
            }
            return
        }
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val text = ctx.assets.open("oscar-api-golden.json").bufferedReader().use { it.readText() }
        val golden = HashMap<String, String>()
        for (entry in JsonParser.parseString(text).asJsonObject.entrySet()) {
            golden[entry.key] = entry.value.asString
        }
        assertEquals(golden.keys, produced.keys)
        for ((k, v) in produced) {
            assertEquals(k, golden[k], v)
        }
    }
}
