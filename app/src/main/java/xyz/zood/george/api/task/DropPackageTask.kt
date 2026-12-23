package xyz.zood.george.api.task
import xyz.zood.george.crypto.EncryptedData

class DropPackageTask(accessToken: String?) : OscarTask(NAME, accessToken) {
    var hexBoxId: String? = null
    var pkg: EncryptedData? = null

    override fun toString(): String = "DropPackageTask{hexBoxId='$hexBoxId', pkg=$pkg}"

    companion object {
        const val NAME = "drop_package"
    }
}
