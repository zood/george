package xyz.zood.george.api
import xyz.zood.george.crypto.EncryptedData

class FinishedAuthenticationChallenge {
    var challenge: EncryptedData? = null
    var creationDate: EncryptedData? = null

    override fun toString(): String =
        "FinishedAuthenticationChallenge{challenge=$challenge, creationDate=$creationDate}"
}
