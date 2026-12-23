package xyz.zood.george.api.task

import com.google.gson.JsonParser
import xyz.zood.george.api.OscarClient
import xyz.zood.george.queue.PersistentQueue
import xyz.zood.george.Constants
import java.io.ByteArrayInputStream
import java.io.InputStreamReader

// QueueConverter persists queued OscarTasks as JSON. The stored format is pinned by
// ProtocolGoldenTest.
class QueueConverter : PersistentQueue.Converter<OscarTask> {

    override fun deserialize(bytes: ByteArray): OscarTask {
        val reader = InputStreamReader(ByteArrayInputStream(bytes))
        val root = JsonParser.parseReader(reader)
        val gson = OscarClient.sGson
        return when (val apiMethod = root.asJsonObject.get("api_method").asString) {
            AddFcmTokenTask.NAME -> gson.fromJson(root, AddFcmTokenTask::class.java)
            DeleteFcmTokenTask.NAME -> gson.fromJson(root, DeleteFcmTokenTask::class.java)
            DeleteMessageTask.NAME -> gson.fromJson(root, DeleteMessageTask::class.java)
            DropPackageTask.NAME -> gson.fromJson(root, DropPackageTask::class.java)
            SendMessageTask.NAME -> gson.fromJson(root, SendMessageTask::class.java)
            else -> throw RuntimeException("Unknown api method: $apiMethod")
        }
    }

    override fun serialize(item: OscarTask): ByteArray {
        val typed: OscarTask = when (item.apiMethod) {
            AddFcmTokenTask.NAME -> item as AddFcmTokenTask
            DeleteFcmTokenTask.NAME -> item as DeleteFcmTokenTask
            DeleteMessageTask.NAME -> item as DeleteMessageTask
            DropPackageTask.NAME -> item as DropPackageTask
            SendMessageTask.NAME -> item as SendMessageTask
            else -> throw RuntimeException("Unknown task type: ${item.apiMethod}")
        }
        return OscarClient.sGson.toJson(typed).toByteArray(Constants.utf8)
    }
}
