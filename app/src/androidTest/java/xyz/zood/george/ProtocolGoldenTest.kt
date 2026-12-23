package xyz.zood.george

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import xyz.zood.george.api.AuthenticationChallenge
import xyz.zood.george.api.CreateUserResponse
import xyz.zood.george.api.DeviceInfo
import xyz.zood.george.api.FinishedAuthenticationChallenge
import xyz.zood.george.api.LimitedUserInfo
import xyz.zood.george.api.LimitedUserInfoUnchecked
import xyz.zood.george.api.LoginResponse
import xyz.zood.george.api.Message
import xyz.zood.george.api.MessageConverter
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.api.OutboundMessage
import xyz.zood.george.api.PushNotification
import xyz.zood.george.api.SearchUserResult
import xyz.zood.george.api.ServerPublicKeyResponse
import xyz.zood.george.api.User
import xyz.zood.george.api.UserComm
import xyz.zood.george.api.task.AddFcmTokenTask
import xyz.zood.george.api.task.DeleteFcmTokenTask
import xyz.zood.george.api.task.DeleteMessageTask
import xyz.zood.george.api.task.DropPackageTask
import xyz.zood.george.api.task.OscarTask
import xyz.zood.george.api.task.QueueConverter
import xyz.zood.george.api.task.SendMessageTask
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.database.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type

/**
 * ProtocolGoldenTest pins the JSON format of every class that Gson serializes for the network or
 * for storage: the server API models, the user-to-user messages (UserComm), the database backups
 * (Snapshot) and the persistent queues. It fills every field with a deterministic value by
 * reflection, so a renamed, dropped or added field shows up as a diff against
 * `assets/protocol-golden.json`.
 *
 * The golden file holds the formats the released app uses. To record it again, for an
 * intentional protocol change only, run with `-e recordGolden true` and collect the
 * `ProtocolGolden` logcat lines.
 */
@RunWith(AndroidJUnit4::class)
class ProtocolGoldenTest {

    private val gson = OscarClient.sGson

    private val modelClasses: List<Class<*>> = listOf(
        AuthenticationChallenge::class.java,
        AuthenticationChallenge.User::class.java,
        CreateUserResponse::class.java,
        DeviceInfo::class.java,
        FinishedAuthenticationChallenge::class.java,
        LimitedUserInfo::class.java,
        LimitedUserInfoUnchecked::class.java,
        LoginResponse::class.java,
        Message::class.java,
        OscarError::class.java,
        OutboundMessage::class.java,
        PushNotification::class.java,
        SearchUserResult::class.java,
        ServerPublicKeyResponse::class.java,
        User::class.java,
        UserComm::class.java,
        EncryptedData::class.java,
        Snapshot::class.java,
        Snapshot.Friend::class.java,
        Snapshot.User::class.java,
        AddFcmTokenTask::class.java,
        DeleteFcmTokenTask::class.java,
        DeleteMessageTask::class.java,
        DropPackageTask::class.java,
        SendMessageTask::class.java,
    )

    private val taskClasses: List<Class<*>> = findTaskClasses()

    private fun findTaskClasses(): List<Class<*>> {
        val tasks = ArrayList<Class<*>>()
        for (cls in modelClasses) {
            if (OscarTask::class.java.isAssignableFrom(cls)) {
                tasks.add(cls)
            }
        }
        return tasks
    }

    // key returns cls's name without its package root, so a golden's key is the same whether the
    // class is in io.pijun.george or xyz.zood.george.
    private fun key(cls: Class<*>): String =
        cls.name.removePrefix("io.pijun.george.").removePrefix("xyz.zood.george.")

    private fun produceAll(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (cls in modelClasses) {
            out["gson:" + key(cls)] = gson.toJson(filled(cls))
        }
        val qc = QueueConverter()
        for (cls in taskClasses) {
            out["queue:" + key(cls)] = String(qc.serialize(filled(cls) as OscarTask), Charsets.UTF_8)
        }
        out["messagequeue:" + key(Message::class.java)] =
            String(MessageConverter().serialize(filled(Message::class.java) as Message), Charsets.UTF_8)
        out["usercomm:toJSON"] = String((filled(UserComm::class.java) as UserComm).toJSON(), Charsets.UTF_8)
        out["snapshot:toJson"] = String((filled(Snapshot::class.java) as Snapshot).toJson(), Charsets.UTF_8)
        return out
    }

    private fun golden(): Map<String, String> {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val text = ctx.assets.open("protocol-golden.json").bufferedReader().use { it.readText() }
        val result = HashMap<String, String>()
        for (entry in JsonParser.parseString(text).asJsonObject.entrySet()) {
            result[entry.key] = entry.value.asString
        }
        return result
    }

    @Test
    fun serializedFormMatchesGolden() {
        val produced = produceAll()
        if (InstrumentationRegistry.getArguments().getString("recordGolden") == "true") {
            // One logcat line per entry, because logcat truncates long lines.
            for ((k, v) in produced) {
                Log.i("ProtocolGolden", "$k\t$v")
            }
            return
        }
        val expected = golden()
        assertEquals("golden keys", expected.keys, produced.keys)
        for ((k, json) in produced) {
            assertEquals(k, JsonParser.parseString(expected[k]), JsonParser.parseString(json))
        }
    }

    @Test
    fun goldenRoundTripsThroughGson() {
        val expected = golden()
        for (cls in modelClasses) {
            val k = "gson:" + key(cls)
            val json = expected.getValue(k)
            val reparsed = gson.toJson(gson.fromJson(json, cls))
            assertEquals(k, JsonParser.parseString(json), JsonParser.parseString(reparsed))
        }
    }

    @Test
    fun goldenRoundTripsThroughQueueConverters() {
        val expected = golden()
        val qc = QueueConverter()
        for (cls in taskClasses) {
            val k = "queue:" + key(cls)
            val task = qc.deserialize(expected.getValue(k).toByteArray(Charsets.UTF_8))
            assertNotNull(k, task)
            assertEquals(k, cls, task.javaClass)
            val reser = String(qc.serialize(task), Charsets.UTF_8)
            assertEquals(k, JsonParser.parseString(expected[k]), JsonParser.parseString(reser))
        }
        val mk = "messagequeue:" + key(Message::class.java)
        val mc = MessageConverter()
        val msg = mc.deserialize(expected.getValue(mk).toByteArray(Charsets.UTF_8))!!
        assertEquals(mk, JsonParser.parseString(expected[mk]),
            JsonParser.parseString(String(mc.serialize(msg), Charsets.UTF_8)))

        val uc = UserComm.fromJSON(expected.getValue("usercomm:toJSON").toByteArray(Charsets.UTF_8))!!
        assertEquals(JsonParser.parseString(expected["usercomm:toJSON"]),
            JsonParser.parseString(String(uc.toJSON(), Charsets.UTF_8)))

        val snap = Snapshot.fromJson(expected.getValue("snapshot:toJson").toByteArray(Charsets.UTF_8))
        assertNotNull(snap)
        assertTrue(snap!!.friends.isNotEmpty() && snap.users.isNotEmpty())
        assertEquals(JsonParser.parseString(expected["snapshot:toJson"]),
            JsonParser.parseString(String(snap.toJson(), Charsets.UTF_8)))
    }

    // --- deterministic reflective filler ---------------------------------------------------

    private fun seed(name: String): Int = Math.floorMod(name.hashCode(), 100_000)

    private fun filled(cls: Class<*>): Any {
        // Let Gson pick the instantiation strategy (no-arg ctor or Unsafe), same as in production.
        val obj = gson.fromJson("{}", cls)
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || Modifier.isTransient(f.modifiers) || f.isSynthetic) continue
                f.isAccessible = true
                f.set(obj, valueFor(f, cls))
            }
            c = c.superclass
        }
        return obj
    }

    private fun valueFor(f: Field, owner: Class<*>): Any? {
        if (f.name == "apiMethod") {
            return owner.getField("NAME").get(null) // keep QueueConverter dispatch working
        }
        return valueForType(f.genericType, f.name)
    }

    private fun valueForType(t: Type, name: String): Any? {
        val s = seed(name)
        if (t is ParameterizedType) {
            val raw = t.rawType as Class<*>
            val args = t.actualTypeArguments
            if (List::class.java.isAssignableFrom(raw)) {
                val list = ArrayList<Any?>()
                list.add(valueForType(args[0], name + "Item"))
                return list
            }
            if (Map::class.java.isAssignableFrom(raw)) {
                val map = LinkedHashMap<Any?, Any?>()
                map[valueForType(args[0], name + "Key")] = valueForType(args[1], name + "Value")
                return map
            }
            throw IllegalArgumentException("unsupported generic type $t for $name")
        }
        val cls = t as Class<*>
        return when (cls) {
            String::class.java -> "v_$name"
            ByteArray::class.java -> "bytes:$name".toByteArray(Charsets.UTF_8)
            Int::class.javaPrimitiveType, Int::class.javaObjectType -> s
            Long::class.javaPrimitiveType, Long::class.javaObjectType -> s * 1_000_003L
            Double::class.javaPrimitiveType, Double::class.javaObjectType -> s / 64.0
            Float::class.javaPrimitiveType, Float::class.javaObjectType -> (s % 1000) / 8f
            Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> true
            else -> {
                if (cls.isEnum) {
                    val constants = cls.enumConstants!!
                    constants[s % constants.size]
                } else if (cls.name.startsWith("io.pijun.george.") || cls.name.startsWith("xyz.zood.george.")) {
                    filled(cls)
                } else {
                    throw IllegalArgumentException("unsupported field type $cls for $name")
                }
            }
        }
    }
}
