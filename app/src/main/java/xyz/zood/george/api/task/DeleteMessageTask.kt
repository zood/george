package xyz.zood.george.api.task

class DeleteMessageTask(accessToken: String, val messageId: Long) : OscarTask(NAME, accessToken) {

    companion object {
        const val NAME = "delete_message"
    }
}
