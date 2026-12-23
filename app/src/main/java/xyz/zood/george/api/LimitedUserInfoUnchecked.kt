package xyz.zood.george.api
class LimitedUserInfoUnchecked {
    var username: String? = null
    var publicKey: ByteArray? = null

    fun toLimitedUserInfo(): LimitedUserInfo? {
        val u = username
        val pk = publicKey
        if (u == null || pk == null) {
            return null
        }
        return LimitedUserInfo(u, pk)
    }
}
