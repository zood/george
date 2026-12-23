package xyz.zood.george.api
import com.google.gson.JsonParser
import xyz.zood.george.queue.PersistentQueue
import xyz.zood.george.Constants
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
class MessageConverter : PersistentQueue.Converter<Message> {
    override fun deserialize(bytes: ByteArray): Message? {
        val reader = InputStreamReader(ByteArrayInputStream(bytes))
        val root = JsonParser.parseReader(reader)
        return OscarClient.sGson.fromJson(root, Message::class.java)
    }

    override fun serialize(item: Message): ByteArray = OscarClient.sGson.toJson(item).toByteArray(Constants.utf8)
}
