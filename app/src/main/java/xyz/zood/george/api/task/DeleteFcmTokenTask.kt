package xyz.zood.george.api.task
class DeleteFcmTokenTask(accessToken: String, val fcmToken: String) : OscarTask(NAME, accessToken) {

    companion object {
        const val NAME = "delete_fcm_token"
    }
}
