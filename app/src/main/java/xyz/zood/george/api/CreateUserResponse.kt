package xyz.zood.george.api
import xyz.zood.george.Hex

class CreateUserResponse {
    var id: ByteArray? = null

    override fun toString(): String = "CreateUserResponse{id=${Hex.toHexString(id)}}"
}
