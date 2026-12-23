package xyz.zood.george.api.task
class AddFcmTokenTask(accessToken: String, val body: Map<String, String>) : OscarTask(NAME, accessToken) {

    override fun toString(): String = "AddFcmTokenTask{body=$body}"

    companion object {
        const val NAME = "add_fcm_token"
    }
}
