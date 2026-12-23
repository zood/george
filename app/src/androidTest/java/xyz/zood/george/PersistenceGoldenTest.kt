package xyz.zood.george

import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import xyz.zood.george.api.task.AddFcmTokenTask
import xyz.zood.george.api.task.QueueConverter
import xyz.zood.george.api.task.SendMessageTask
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.MovementType
import xyz.zood.george.queue.PersistentQueue
import java.lang.reflect.Method
import java.util.Collections

/**
 * PersistenceGoldenTest pins the on-disk formats that persist across app upgrades: the DB schema
 * and row encoding, the persistent queue's schema and rows, and the key names, value types and
 * encodings of the "secrets" SharedPreferences that Prefs writes. It also checks that Prefs reads
 * data in that format.
 *
 * The goldens in `assets/persistence-golden.json` are the formats the released app stores. The
 * test reaches Prefs and DB members by reflection and by name, so it doesn't depend on whether a
 * getter is a Kotlin property or a member is `internal` (name-mangled). To record the goldens
 * again, for an intentional format change only, run with `-e recordPersistenceGolden true`.
 */
@RunWith(AndroidJUnit4::class)
class PersistenceGoldenTest {

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun bytes(n: Int, seed: Int): ByteArray {
        val b = ByteArray(n)
        for (i in 0 until n) {
            b[i] = (seed * 31 + i).toByte()
        }
        return b
    }

    // --- reflection helpers ---------------------------------------------------------------

    // call calls method name, or its `internal` mangled form name$module, on obj.
    private fun call(obj: Any, name: String, vararg args: Any?): Any? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null) {
            for (m in cls.declaredMethods) {
                if ((m.name == name || m.name.startsWith("$name$")) && m.parameterCount == args.size) {
                    return invoke(m, obj, args)
                }
            }
            cls = cls.superclass
        }
        throw AssertionError("no method $name on ${obj.javaClass}")
    }

    private fun invoke(m: Method, obj: Any, args: Array<out Any?>): Any? {
        m.isAccessible = true
        return m.invoke(obj, *args)
    }

    // helperOf returns the SQLiteOpenHelper field of obj, whatever its name.
    private fun helperOf(obj: Any): SQLiteOpenHelper {
        for (f in obj.javaClass.declaredFields) {
            if (SQLiteOpenHelper::class.java.isAssignableFrom(f.type)) {
                f.isAccessible = true
                return f.get(obj) as SQLiteOpenHelper
            }
        }
        throw AssertionError("no SQLiteOpenHelper field on ${obj.javaClass}")
    }

    // --- SQLite dumping -------------------------------------------------------------------

    private fun cell(c: Cursor, i: Int): String {
        return when (c.getType(i)) {
            Cursor.FIELD_TYPE_NULL -> "null"
            Cursor.FIELD_TYPE_INTEGER -> "i:" + c.getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> "f:" + c.getDouble(i)
            Cursor.FIELD_TYPE_STRING -> "s:" + c.getString(i)
            else -> "b:" + Hex.toHexString(c.getBlob(i))
        }
    }

    private fun dump(db: SQLiteDatabase, prefix: String, out: MutableMap<String, String>) {
        out["$prefix.user_version"] = db.version.toString()
        val tables = ArrayList<String>()
        val schemaQuery = "SELECT type, name, sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' " +
                "AND name != 'android_metadata' ORDER BY type, name"
        db.rawQuery(schemaQuery, null).use { c ->
            while (c.moveToNext()) {
                var sql = c.getString(2)
                if (sql == null) {
                    sql = "null"
                }
                out["$prefix.schema.${c.getString(0)}.${c.getString(1)}"] = sql
                if (c.getString(0) == "table") {
                    tables.add(c.getString(1))
                }
            }
        }
        for (t in tables) {
            val rows = StringBuilder()
            db.rawQuery("SELECT * FROM $t ORDER BY rowid", null).use { c ->
                while (c.moveToNext()) {
                    if (rows.isNotEmpty()) {
                        rows.append("\n")
                    }
                    for (i in 0 until c.columnCount) {
                        if (i > 0) {
                            rows.append(", ")
                        }
                        rows.append(c.getColumnName(i)).append("=").append(cell(c, i))
                    }
                }
            }
            out["$prefix.rows.$t"] = rows.toString()
        }
    }

    // --- producers ------------------------------------------------------------------------

    private fun produceDb(out: MutableMap<String, String>) {
        DB.init(ctx, true)
        val db = DB.get()
        val u1 = db.addUser(bytes(16, 1), "🍿 alice", bytes(32, 2))
        val u2 = db.addUser(bytes(16, 3), "bob", bytes(32, 4))
        db.addUser(bytes(16, 5), "carol", bytes(32, 6))
        db.startSharingWith(u1, bytes(16, 7))
        db.sharingGrantedBy(u1, bytes(16, 8))
        db.sharingGrantedBy(u2, bytes(16, 9))
        val f1 = db.getFriendByUserId(u1.id)!!
        db.setFriendLocation(f1.id, 34.1478, -118.1445, 1731650000000L, 5.5f, 1.25f, 270.0f, "walking", 87, true)
        val f2 = db.getFriendByUserId(u2.id)!!
        db.setFriendLocation(f2.id, 51.5, -0.125, 1731650001000L, null, null, null, null, null, null)
        db.addLimitedShare(bytes(32, 10), bytes(16, 11))
        dump(helperOf(db).readableDatabase, "db", out)

        // what a backup contains (timestamp is wall-clock, so zero it)
        val snapshot = call(db, "getSnapshot")!!
        val timestamp = snapshot.javaClass.getDeclaredField("timestamp")
        timestamp.isAccessible = true
        timestamp.setLong(snapshot, 0L)
        // The snapshot also carries the device user's avatar photo, if the app on the test
        // device has one. That depends on the device, not on the code, so leave it out.
        val avatar = snapshot.javaClass.getDeclaredField("avatar")
        avatar.isAccessible = true
        avatar.set(snapshot, null)
        out["db.snapshot"] = String(call(snapshot, "toJson") as ByteArray, Charsets.UTF_8)
    }

    private fun produceQueue(out: MutableMap<String, String>) {
        val q = PersistentQueue(ctx, null, QueueConverter())

        val addToken = AddFcmTokenTask("token-1", Collections.singletonMap("token", "fcm-abc"))
        q.offer(addToken)

        val message = EncryptedData()
        message.cipherText = bytes(12, 1)
        message.nonce = bytes(24, 2)
        val send = SendMessageTask("token-2", "00ff", message, urgent = true, isTransient = false)
        q.offer(send)

        dump(helperOf(q).readableDatabase, "queue", out)
    }

    private fun secrets(): SharedPreferences {
        return ctx.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    }

    // rawPrefs returns every pref as "key=type:value", sorted by key, one per line.
    private fun rawPrefs(): String {
        val all = secrets().all
        val keys = ArrayList<String>(all.keys)
        keys.sort()
        val sb = StringBuilder()
        for (k in keys) {
            val v = all[k]
            val type = when (v) {
                is String -> "s"
                is Long -> "l"
                is Int -> "i"
                is Float -> "f"
                is Boolean -> "b"
                else -> "?"
            }
            if (sb.isNotEmpty()) {
                sb.append("\n")
            }
            sb.append("$k=$type:$v")
        }
        return sb.toString()
    }

    private fun producePrefsWrite(out: MutableMap<String, String>) {
        secrets().edit().clear().commit()
        val prefs = Prefs.get(ctx)
        val kp = KeyPair()
        kp.publicKey = bytes(32, 20)
        kp.secretKey = bytes(32, 21)
        call(prefs, "setKeyPair", kp)
        call(prefs, "setPasswordSalt", bytes(16, 22))
        call(prefs, "setSymmetricKey", bytes(32, 23))
        call(prefs, "setAccessToken", "access-token-xyz")
        call(prefs, "setUserId", bytes(16, 24))
        call(prefs, "setUsername", "alice")
        call(prefs, "setFcmToken", "fcm-token-xyz")
        val camera = CameraPosition.Builder()
            .bearing(10.5).tilt(20.25).zoom(15.5).target(LatLng(34.1478, -118.1445)).build()
        call(prefs, "setCameraPosition", camera)
        call(prefs, "setLastLocationUpdateTime", 1731650002000L)
        call(prefs, "setCurrentMovement", MovementType.Walking)
        call(prefs, "setShownOnboarding")
        call(prefs, "setNightMode", 2)
        out["prefs.raw"] = rawPrefs()
        secrets().edit().clear().commit()
    }

    private fun producePrefsRead(out: MutableMap<String, String>, raw: String) {
        // Put data in the recorded on-disk format, as an older app version would have left it.
        val ed = secrets().edit().clear()
        for (line in raw.split("\n")) {
            val keyAndRest = line.split("=", limit = 2)
            val typeAndValue = keyAndRest[1].split(":", limit = 2)
            val k = keyAndRest[0]
            val v = typeAndValue[1]
            when (typeAndValue[0]) {
                "s" -> ed.putString(k, v)
                "l" -> ed.putLong(k, v.toLong())
                "i" -> ed.putInt(k, v.toInt())
                "f" -> ed.putFloat(k, v.toFloat())
                "b" -> ed.putBoolean(k, v.toBoolean())
                else -> throw IllegalStateException("bad type in $line")
            }
        }
        ed.putString("device_id", Hex.toHexString(bytes(8, 25)))
        ed.commit()

        val prefs = Prefs.get(ctx)
        val kp = call(prefs, "getKeyPair") as KeyPair
        val cam = call(prefs, "getCameraPosition") as CameraPosition
        val target = cam.target!!
        val lines = ArrayList<String>()
        lines.add("keyPair.public=" + Hex.toHexString(kp.publicKey))
        lines.add("keyPair.secret=" + Hex.toHexString(kp.secretKey))
        lines.add("passwordSalt=" + Hex.toHexString(call(prefs, "getPasswordSalt") as ByteArray?))
        lines.add("symmetricKey=" + Hex.toHexString(call(prefs, "getSymmetricKey") as ByteArray?))
        lines.add("accessToken=" + call(prefs, "getAccessToken"))
        lines.add("userId=" + Hex.toHexString(call(prefs, "getUserId") as ByteArray?))
        lines.add("username=" + call(prefs, "getUsername"))
        lines.add("fcmToken=" + call(prefs, "getFcmToken"))
        lines.add("camera=${cam.bearing}/${cam.tilt}/${cam.zoom}/${target.latitude}/${target.longitude}")
        lines.add("lastLocationUpdateTime=" + call(prefs, "getLastLocationUpdateTime"))
        lines.add("currentMovement=" + call(prefs, "getCurrentMovement"))
        lines.add("shownOnboarding=" + call(prefs, "getShownOnboarding"))
        lines.add("nightMode=" + call(prefs, "getNightMode"))
        lines.add("deviceId=" + Hex.toHexString(call(prefs, "getDeviceId") as ByteArray?))
        out["prefs.read"] = joinLines(lines)
        secrets().edit().clear().commit()
    }

    private fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (line in lines) {
            if (sb.isNotEmpty()) {
                sb.append("\n")
            }
            sb.append(line)
        }
        return sb.toString()
    }

    // --- tests ----------------------------------------------------------------------------

    private fun golden(): Map<String, String> {
        val text = InstrumentationRegistry.getInstrumentation().context.assets
            .open("persistence-golden.json").bufferedReader().use { it.readText() }
        val result = HashMap<String, String>()
        for (entry in JsonParser.parseString(text).asJsonObject.entrySet()) {
            result[entry.key] = entry.value.asString
        }
        return result
    }

    @Test
    fun formatsMatchGolden() {
        val produced = LinkedHashMap<String, String>()
        produceDb(produced)
        produceQueue(produced)
        producePrefsWrite(produced)

        val record = InstrumentationRegistry.getArguments().getString("recordPersistenceGolden") == "true"
        val rawToRead: String
        if (record) {
            rawToRead = produced.getValue("prefs.raw")
        } else {
            rawToRead = golden().getValue("prefs.raw")
        }
        producePrefsRead(produced, rawToRead)

        if (record) {
            for ((k, v) in produced) {
                Log.i("PersistenceGolden", "$k\t" + Gson().toJson(v))
            }
            return
        }
        val expected = golden()
        assertEquals(expected.keys, produced.keys)
        for ((k, v) in produced) {
            assertEquals(k, expected[k], v)
        }
    }
}
