package xyz.zood.george.api
import xyz.zood.george.Hex

class LoginResponse {
    var id: ByteArray? = null
    var accessToken: String? = null
    var wrappedSymmetricKey: ByteArray? = null
    var wrappedSymmetricKeyNonce: ByteArray? = null

    override fun toString(): String =
        "LoginResponse{id=${Hex.toHexString(id)}, accessToken='$accessToken', " +
                "wrappedSymmetricKey=${Hex.toHexString(wrappedSymmetricKey)}, " +
                "wrappedSymmetricKeyNonce=${Hex.toHexString(wrappedSymmetricKeyNonce)}}"
}
