package xyz.zood.george.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.annotation.WorkerThread
import androidx.core.content.res.ResourcesCompat
import xyz.zood.george.AvatarManager
import xyz.zood.george.R
import xyz.zood.george.ui.letterColors
import java.util.Locale

/**
 * friendMarkerBitmap draws a friend's map marker: their avatar photo in a 36dp circle, or the
 * first letter of their username on their color, as Avatar does. It can decode a photo, so it
 * must not run on the main thread.
 */
@WorkerThread
fun friendMarkerBitmap(ctx: Context, username: String): Bitmap {
    val size = ctx.resources.getDimensionPixelSize(R.dimen.thirtySix)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val paint = Paint()
    paint.isAntiAlias = true

    val photo = AvatarManager.loadAvatar(ctx, username, size)
    if (photo != null) {
        paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        canvas.drawCircle(center, center, center, paint)
        return bitmap
    }

    val colors = letterColors(username)
    paint.color = colors.background
    canvas.drawCircle(center, center, center, paint)
    if (username.isEmpty()) {
        return bitmap
    }
    val letter = username.substring(0, 1).uppercase(Locale.US)
    val text = Paint()
    text.isAntiAlias = true
    text.color = colors.foreground
    text.textSize = size * 0.6f
    val font = ResourcesCompat.getFont(ctx, R.font.montserrat_bold)
    if (font != null) {
        text.typeface = font
    }
    // The glyph's bounds are centered, not its line box.
    val bounds = Rect()
    text.getTextBounds(letter, 0, letter.length, bounds)
    canvas.drawText(letter, center - bounds.exactCenterX(), center - bounds.exactCenterY(), text)
    return bitmap
}
