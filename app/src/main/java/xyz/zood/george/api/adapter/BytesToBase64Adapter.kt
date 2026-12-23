package xyz.zood.george.api.adapter
import android.util.Base64
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import java.lang.reflect.Type

/**
 * BytesToBase64Adapter converts byte arrays to and from standard base64 without line wrapping,
 * which is the wire encoding of every binary field. Gson handles JSON nulls before calling its
 * methods, so their types are non-null.
 */
class BytesToBase64Adapter : JsonSerializer<ByteArray>, JsonDeserializer<ByteArray> {
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): ByteArray =
        Base64.decode(json.asString, Base64.NO_WRAP)

    override fun serialize(src: ByteArray, typeOfSrc: Type, context: JsonSerializationContext): JsonElement =
        JsonPrimitive(Base64.encodeToString(src, Base64.NO_WRAP))
}
