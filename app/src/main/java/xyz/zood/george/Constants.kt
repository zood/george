package xyz.zood.george
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

object Constants {
    const val DROP_BOX_ID_LENGTH = 16
    const val USER_ID_LENGTH = 16
    const val PUBLIC_KEY_LENGTH = 32
    const val PASSWORD_TEXT_MIN_LENGTH = 6
    const val DEVICE_ID_SIZE = 8

    const val DEFAULT_ZOOM_LEVEL = 15

    val utf8: Charset = StandardCharsets.UTF_8
}
