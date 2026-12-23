package xyz.zood.george.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.canhub.cropper.CropImageView
import androidx.core.view.WindowCompat
import xyz.zood.george.App
import xyz.zood.george.AvatarManager
import xyz.zood.george.R
import xyz.zood.george.Utils
import java.io.IOException

// AvatarCropperScreen shows a photo with a square crop window that the user can move and resize.
// Done saves the cropped photo as the user's avatar, without scaling it down, and calls onClose.
@Composable
fun AvatarCropperScreen(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    // saving disables the controls while the photo is cropped and saved.
    val saving = remember { mutableStateOf(false) }
    // errorMsgId is the save error dialog's message, or 0 while the dialog isn't showing.
    val errorMsgId = remember { mutableIntStateOf(0) }
    val cropView = remember { newCropView(context, uri) }

    DisposableEffect(cropView) {
        cropView.setOnCropImageCompleteListener { _, result ->
            val bitmap = result.bitmap
            if (bitmap == null) {
                onClose()
            } else {
                App.runInBackground {
                    val msgId = saveAvatar(context, bitmap)
                    App.runOnUiThread {
                        if (msgId == 0) {
                            onClose()
                        } else {
                            errorMsgId.intValue = msgId
                            saving.value = false
                            cropView.isEnabled = true
                        }
                    }
                }
            }
        }
        onDispose { cropView.setOnCropImageCompleteListener(null) }
    }

    // The screen is black in both themes, so the system bars use light icons while it's showing,
    // and the theme's icons after.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (context as Activity).window
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose { Utils.applySystemBarAppearance(window, view) }
    }

    // The controls are above the cropper in the column, so the photo can't cover them.
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The screen is black in both themes, so the buttons use Zood blue (with Zood
                // navy text, as on the dark theme) instead of the theme's primary color.
                val zoodBlue = colorResource(R.color.zood_blue)
                IconButton(
                    onClick = onClose,
                    enabled = !saving.value,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = zoodBlue),
                ) {
                    Icon(painterResource(R.drawable.ic_close_black_24dp), contentDescription = stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        saving.value = true
                        cropView.isEnabled = false
                        cropView.croppedImageAsync(Bitmap.CompressFormat.JPEG, 80, 0, 0, CropImageView.RequestSizeOptions.RESIZE_INSIDE, null)
                    },
                    enabled = !saving.value,
                    colors = ButtonDefaults.buttonColors(containerColor = zoodBlue, contentColor = colorResource(R.color.zood_navy)),
                ) {
                    Text(stringResource(R.string.done))
                }
            }
            Text(
                text = stringResource(R.string.crop_instructions_msg),
                style = TextStyle(color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center),
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .align(Alignment.CenterHorizontally),
            )
        }
        // CropImageView is wrapped in a FrameLayout. After loading a photo, it sets its layout
        // params in every onLayout, which requests another layout. A View parent drops a request
        // made during its own layout, but AndroidView measures again each time. Without the
        // FrameLayout, the layout never finishes and the app stops responding.
        AndroidView(
            factory = { cropContainer(context, cropView) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 16.dp),
        )
    }

    if (errorMsgId.intValue != 0) {
        val close = { errorMsgId.intValue = 0 }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.save_error)) },
            text = { Text(stringResource(errorMsgId.intValue)) },
            confirmButton = {
                TextButton(onClick = close) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }
}

// newCropView returns a square cropper that has started loading the photo at uri.
private fun newCropView(context: Context, uri: Uri): CropImageView {
    val v = CropImageView(context)
    v.setAspectRatio(1, 1)
    v.setFixedAspectRatio(true)
    v.setMultiTouchEnabled(true)
    v.setImageUriAsync(uri)
    return v
}

private fun cropContainer(context: Context, cropView: CropImageView): FrameLayout {
    val container = FrameLayout(context)
    container.addView(cropView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    return container
}

// saveAvatar saves the cropped photo as the user's avatar. It returns 0, or the message to show
// when saving fails.
@WorkerThread
@StringRes
private fun saveAvatar(context: Context, bitmap: Bitmap): Int {
    try {
        if (AvatarManager.setMyAvatar(context, bitmap)) {
            return 0
        }
        return R.string.unknown_avatar_save_error_msg
    } catch (_: IOException) {
        return R.string.avatar_save_io_error_msg
    }
}
