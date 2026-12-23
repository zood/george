package xyz.zood.george

import android.location.Location
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.api.DeviceInfo
import xyz.zood.george.api.UserComm
import xyz.zood.george.database.MovementType

/**
 * UserCommGoldenTest pins the JSON that UserComm's factories produce, and how sparse and unknown
 * payloads parse and serialize again. That's where default values (a primitive 0.0 or an absent
 * field) and validation show up. UserComm is the plaintext of every user-to-user message, which
 * other clients and other app versions must keep reading.
 *
 * The goldens in `assets/usercomm-golden.json` are the messages the released app sends. To record
 * them again, for an intentional protocol change only, run with `-e recordUserCommGolden true`.
 */
@RunWith(AndroidJUnit4::class)
class UserCommGoldenTest {

    private fun bytes(n: Int, seed: Int): ByteArray {
        val b = ByteArray(n)
        for (i in 0 until n) {
            b[i] = (seed * 31 + i).toByte()
        }
        return b
    }

    private fun location(lat: Double, lng: Double, time: Long, accuracy: Float?, speed: Float?, bearing: Float?): Location {
        val l = Location("gps")
        l.latitude = lat
        l.longitude = lng
        l.time = time
        if (accuracy != null) {
            l.accuracy = accuracy
        }
        if (speed != null) {
            l.speed = speed
        }
        if (bearing != null) {
            l.bearing = bearing
        }
        return l
    }

    private fun render(c: UserComm): String {
        return String(c.toJSON(), Charsets.UTF_8) + "\nvalid=" + c.isValid()
    }

    private fun produce(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        out["factory.avatarRequest"] = render(UserComm.newAvatarRequest())
        out["factory.avatarUpdate"] = render(UserComm.newAvatarUpdate(bytes(10, 1)))
        out["factory.debug"] = render(UserComm.newDebug("hello"))
        out["factory.deviceInfo"] = render(
            UserComm.newDeviceInfo(DeviceInfo(bytes(8, 2), "Google", "Pixel 10 Pro", "Android", "16"))
        )
        out["factory.locationSharingGrant"] = render(UserComm.newLocationSharingGrant(bytes(16, 3)))
        out["factory.locationSharingRevocation"] = render(UserComm.newLocationSharingRevocation())
        out["factory.locationUpdateRequest"] = render(UserComm.newLocationUpdateRequest())
        out["factory.locationUpdateRequestReceived"] =
            render(UserComm.newLocationUpdateRequestReceived(UserComm.LOCATION_UPDATE_REQUEST_ACTION_STARTING))
        out["factory.scream"] = render(UserComm.newScream())
        out["factory.screamBegan"] = render(UserComm.newScreamBegan())
        out["factory.locationInfo.full"] = render(
            UserComm.newLocationInfo(
                location(34.1478, -118.1445, 1731650000000L, 5.5f, 1.25f, 270f), MovementType.Walking, 87, true
            )
        )
        out["factory.locationInfo.minimal"] = render(
            UserComm.newLocationInfo(location(1.0, 2.0, 1731650000001L, null, null, null), null, null, false)
        )
        out["factory.locationInfo.zeroBearing"] = render(
            UserComm.newLocationInfo(location(-33.9, 151.2, 1731650000002L, 10f, 0f, 0f), MovementType.Vehicle, -1, false)
        )

        val sparse = LinkedHashMap<String, String>()
        sparse["empty"] = "{}"
        sparse["avatarRequest"] = """{"type":"avatar_request"}"""
        sparse["locationInfo"] = """{"type":"location_info","latitude":45.5,"longitude":-122.5,"time":1}"""
        sparse["locationInfoBadLatitude"] = """{"type":"location_info","latitude":95,"longitude":0,"time":1}"""
        sparse["locationInfoBadBattery"] = """{"type":"location_info","latitude":1,"longitude":1,"time":1,"battery_level":101}"""
        sparse["unknownType"] = """{"type":"some_future_type","latitude":1}"""
        sparse["badUpdateAction"] = """{"type":"location_update_request_received","location_update_request_action":"nope"}"""
        sparse["grantShortBox"] = """{"type":"location_sharing_grant","drop_box":"AAEC"}"""
        for ((name, json) in sparse) {
            out["parse.$name"] = render(UserComm.fromJSON(json.toByteArray(Charsets.UTF_8))!!)
        }
        return out
    }

    private fun golden(): Map<String, String> {
        val text = InstrumentationRegistry.getInstrumentation().context.assets
            .open("usercomm-golden.json").bufferedReader().use { it.readText() }
        val result = HashMap<String, String>()
        for (entry in JsonParser.parseString(text).asJsonObject.entrySet()) {
            result[entry.key] = entry.value.asString
        }
        return result
    }

    @Test
    fun factoriesAndParsingMatchGolden() {
        val produced = produce()
        if (InstrumentationRegistry.getArguments().getString("recordUserCommGolden") == "true") {
            for ((k, v) in produced) {
                Log.i("UserCommGolden", "$k\t" + Gson().toJson(v))
            }
            return
        }
        val expected = golden()
        assertEquals(expected.keys, produced.keys)
        for ((k, v) in produced) {
            val expectedParts = expected.getValue(k).split("\n")
            val parts = v.split("\n")
            // Compare JSON structurally (field order isn't part of the protocol), validity exactly.
            assertEquals(k, JsonParser.parseString(expectedParts[0]), JsonParser.parseString(parts[0]))
            assertEquals("$k validity", expectedParts[1], parts[1])
        }
    }
}
