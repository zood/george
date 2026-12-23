package xyz.zood.george.api.adapter
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import xyz.zood.george.api.CommType
import java.lang.reflect.Type

class CommTypeAdapter : JsonSerializer<CommType>, JsonDeserializer<CommType> {
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): CommType =
        CommType.get(json.asString)

    override fun serialize(src: CommType, typeOfSrc: Type, context: JsonSerializationContext): JsonElement =
        JsonPrimitive(src.`val`)
}
