package xyz.zood.george.ui

import androidx.annotation.ColorInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.zood.george.AvatarManager
import xyz.zood.george.R
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

private val montserratBold = FontFamily(Font(R.font.montserrat_bold, FontWeight.Bold))

// Avatar draws a user's avatar in a circle: their photo, or else the first letter of their
// username on a color derived from the username. isMe is true for the account's own avatar.
@Composable
fun Avatar(username: String, size: Dp, isMe: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = (size.value * density.density).roundToInt()
    val avatarName: String
    if (isMe) {
        avatarName = AvatarManager.MY_AVATAR
    } else {
        avatarName = username.lowercase(Locale.US)
    }

    val image = remember(avatarName, sizePx) { mutableStateOf<ImageBitmap?>(null) }
    // version increases when AvatarManager reports a new photo for this user, which reloads the
    // photo.
    val version = remember { mutableIntStateOf(0) }
    DisposableEffect(avatarName) {
        // AvatarManager reports the lowercased name of the avatar that changed, or null for the
        // account's own avatar.
        val listener = AvatarManager.Listener { changed ->
            if (changed == avatarName || (changed == null && isMe)) {
                version.intValue = version.intValue + 1
            }
        }
        AvatarManager.addListener(listener)
        onDispose {
            AvatarManager.removeListener(listener)
        }
    }
    LaunchedEffect(avatarName, sizePx, version.intValue) {
        // Decoding a large photo is slow, so it's done off the main thread.
        val bitmap = withContext(Dispatchers.IO) {
            AvatarManager.loadAvatar(context, avatarName, sizePx)
        }
        if (bitmap == null) {
            image.value = null
        } else {
            image.value = bitmap.asImageBitmap()
        }
    }

    val photo = image.value
    if (photo != null) {
        Image(
            bitmap = photo,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        val colors = letterColors(username)
        var letter = ""
        if (username.isNotEmpty()) {
            letter = username.substring(0, 1).uppercase(Locale.US)
        }
        // The letter is 60% of the diameter, whatever the user's font size setting.
        val fontSize = (sizePx * 0.6f / (density.density * density.fontScale)).sp
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Color(colors.background)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter,
                color = Color(colors.foreground),
                fontFamily = montserratBold,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
            )
        }
    }
}

// LetterColors holds the colors of a letter avatar as ARGB ints, which both Compose and the map
// markers' Canvas can use.
class LetterColors(@ColorInt val background: Int, @ColorInt val foreground: Int)

// letterColors returns the colors of a letter avatar, chosen by the last byte of the username's
// MD5 hash. Every version of the app chooses them the same way.
fun letterColors(username: String): LetterColors {
    val digest = MessageDigest.getInstance("MD5").digest(username.toByteArray(Charsets.UTF_8))
    val num = digest[15].toInt() and 0xFF
    val white = 0xFFFFFFFF.toInt()
    if (num < 42) {
        return LetterColors(0xFF5CD1FF.toInt(), white) // blue
    }
    if (num < 85) {
        return LetterColors(0xFFE41C16.toInt(), white) // red
    }
    if (num < 128) {
        return LetterColors(0xFF3C4466.toInt(), white) // navy
    }
    if (num < 170) {
        return LetterColors(0xFFF6921E.toInt(), white) // orange
    }
    if (num < 213) {
        return LetterColors(0xFFFFE422.toInt(), 0xFF46585E.toInt()) // canary
    }
    return LetterColors(0xFF46585E.toInt(), white) // grey
}
