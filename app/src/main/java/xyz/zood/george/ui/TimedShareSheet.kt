package xyz.zood.george.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.zood.george.App
import xyz.zood.george.Permissions
import xyz.zood.george.R
import xyz.zood.george.service.TimedShareService
import xyz.zood.george.time.HoursMinutesSeconds
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class SheetPosition { Hidden, Peeking, Expanded }

// TimedShareState holds the state of a timed share, a link that shows this device's location for
// a limited time, and of the sheet that controls it. Call release when it's no longer needed.
class TimedShareState : TimedShareService.Listener {

    val running = mutableStateOf(false)
    val startTime = mutableLongStateOf(0)
    val duration = mutableLongStateOf(0)
    val url = mutableStateOf<String?>(null)
    val position = mutableStateOf(SheetPosition.Hidden)
    // switchOn is the position of the sheet's switch. It changes as soon as the user flips the
    // switch, before TimedShareService reports the change.
    val switchOn = mutableStateOf(false)

    init {
        // TimedShareService holds weak references to its listeners.
        TimedShareService.addListener(this)
        val svc = TimedShareService.get()
        if (svc != null && svc.isRunning()) {
            started(svc.getStartTime(), svc.getShareDuration())
        } else {
            finished()
        }
    }

    fun release() {
        TimedShareService.removeListener(this)
    }

    fun expand() {
        position.value = SheetPosition.Expanded
    }

    // collapse lowers the sheet to its peek height while a share is running, and out of view
    // otherwise.
    fun collapse() {
        if (running.value) {
            position.value = SheetPosition.Peeking
        } else {
            position.value = SheetPosition.Hidden
        }
    }

    // remaining returns the time left in the share at the time now, in milliseconds.
    fun remaining(now: Long): Long {
        if (!running.value) {
            return 0
        }
        return duration.longValue - (now - startTime.longValue)
    }

    fun start(context: Context) {
        if (!Permissions.checkForegroundLocationPermission(context)) {
            Toast.makeText(context, R.string.location_permission_needed, Toast.LENGTH_LONG).show()
            switchOn.value = false
            return
        }
        switchOn.value = true
        val i = TimedShareService.newIntent(context, TimedShareService.ACTION_START)
        ContextCompat.startForegroundService(context, i)
    }

    fun stop(context: Context) {
        switchOn.value = false
        context.stopService(Intent(context, TimedShareService::class.java))
    }

    // addTime extends the share by a step that grows with the time left.
    fun addTime() {
        val svc = TimedShareService.get()
        if (svc == null) {
            return
        }
        val remainingMs = remaining(System.currentTimeMillis())
        val remainingMins = remainingMs / DateUtils.MINUTE_IN_MILLIS
        var newDuration = remainingMs
        if (remainingMins < 20) {
            newDuration += 5 * DateUtils.MINUTE_IN_MILLIS
        } else if (remainingMins < 60) {
            newDuration += 10 * DateUtils.MINUTE_IN_MILLIS
        } else {
            newDuration += DateUtils.HOUR_IN_MILLIS
        }
        svc.updateDuration(newDuration)
    }

    // subtractTime shortens the share by a step that grows with the time left. It stops the share
    // when a minute or less is left.
    fun subtractTime(context: Context) {
        val svc = TimedShareService.get()
        if (svc == null) {
            return
        }
        val remainingMs = remaining(System.currentTimeMillis())
        val remainingMins = remainingMs / DateUtils.MINUTE_IN_MILLIS
        if (remainingMins <= 1) {
            stop(context)
            return
        }
        var newDuration = remainingMs
        if (remainingMins > 120) {
            newDuration -= DateUtils.HOUR_IN_MILLIS
        } else if (remainingMins > 60) {
            newDuration -= 30 * DateUtils.MINUTE_IN_MILLIS
        } else if (remainingMins > 20) {
            newDuration -= 10 * DateUtils.MINUTE_IN_MILLIS
        } else if (remainingMins > 10) {
            newDuration -= 5 * DateUtils.MINUTE_IN_MILLIS
        } else {
            newDuration -= DateUtils.MINUTE_IN_MILLIS
        }
        svc.updateDuration(newDuration)
    }

    //region TimedShareService.Listener (called on any thread)

    override fun onTimedShareStarted(startTime: Long, duration: Long) {
        App.runOnUiThread { started(startTime, duration) }
    }

    override fun onTimedShareFinished() {
        App.runOnUiThread { finished() }
    }

    override fun onTimedShareDurationChanged(duration: Long) {
        // The new duration starts now.
        App.runOnUiThread {
            this.duration.longValue = duration
            startTime.longValue = System.currentTimeMillis()
        }
    }

    //endregion

    private fun started(startTime: Long, duration: Long) {
        running.value = true
        switchOn.value = true
        this.startTime.longValue = startTime
        this.duration.longValue = duration
        val svc = TimedShareService.get()
        if (svc != null) {
            url.value = svc.getUrl()
        }
        if (position.value == SheetPosition.Hidden) {
            position.value = SheetPosition.Peeking
        }
    }

    private fun finished() {
        running.value = false
        switchOn.value = false
        startTime.longValue = 0
        duration.longValue = 0
        url.value = null
        position.value = SheetPosition.Hidden
    }
}

private val PEEK_HEIGHT = 64.dp

// TimedShareSheet is a draggable sheet that slides up from behind the friends bar to start,
// adjust and share a timed share. Its top shows while a share is running.
@Composable
fun TimedShareSheet(state: TimedShareState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val peekPx = PEEK_HEIGHT.value * LocalDensity.current.density
    val sheetHeight = remember { mutableIntStateOf(0) }
    // offset is the sheet's distance below its fully expanded position, in pixels.
    val offset = remember { Animatable(0f) }
    val placed = remember { mutableStateOf(false) }

    LaunchedEffect(state.position.value, sheetHeight.intValue) {
        val height = sheetHeight.intValue
        if (height > 0) {
            val target = restingOffset(state.position.value, height.toFloat(), peekPx)
            if (placed.value) {
                offset.animateTo(target)
            } else {
                // The first placement is immediate, so the sheet doesn't slide across the screen.
                offset.snapTo(target)
                placed.value = true
            }
        }
    }

    // now is the current time for the countdown. It's updated once a second while a share is
    // running.
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.running.value) {
        while (state.running.value) {
            now.longValue = System.currentTimeMillis()
            delay(DateUtils.SECOND_IN_MILLIS)
        }
    }

    val dragState = rememberDraggableState { delta ->
        val limit = sheetHeight.intValue.toFloat()
        scope.launch { offset.snapTo(max(0f, min(limit, offset.value + delta))) }
    }
    val shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)

    Box(Modifier.fillMaxSize()) {
        var sheetAlpha = 1f
        if (!placed.value) {
            sheetAlpha = 0f
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, offset.value.roundToInt()) }
                .alpha(sheetAlpha)
                .onSizeChanged { size -> sheetHeight.intValue = size.height }
                .shadow(10.dp, shape)
                .background(colorResource(R.color.surface), shape)
                // The empty click handler keeps taps on the sheet from reaching the map below.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    onDragStopped = {
                        // The sheet expands if more than half of it shows, and collapses otherwise.
                        val height = sheetHeight.intValue.toFloat()
                        if (offset.value < height / 2f) {
                            state.position.value = SheetPosition.Expanded
                        } else {
                            state.collapse()
                        }
                        offset.animateTo(restingOffset(state.position.value, height, peekPx))
                    },
                ),
        ) {
            Banner(state, now.longValue, peekProgress(state.running.value, offset.value, sheetHeight.intValue.toFloat(), peekPx))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 20.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.timed_sharing),
                    style = MaterialTheme.typography.titleSmall,
                    color = colorResource(R.color.text_primary),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.switchOn.value,
                    onCheckedChange = { checked ->
                        if (checked) {
                            state.start(context)
                        } else {
                            state.stop(context)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colorResource(R.color.zood_blue),
                        checkedTrackColor = colorResource(R.color.switch_track_on),
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = colorResource(R.color.inactive),
                        uncheckedTrackColor = colorResource(R.color.inactive_50),
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }
            Text(
                text = stringResource(R.string.timed_share_subtitle_msg),
                style = MaterialTheme.typography.bodySmall,
                color = colorResource(R.color.text_secondary),
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
            )
            Row(Modifier.padding(start = 8.dp, top = 10.dp)) {
                LinkButton(R.drawable.ic_content_copy_black_24px, stringResource(R.string.copy_link), state.running.value) {
                    copyLink(context, state.url.value)
                }
                LinkButton(R.drawable.ic_share_24dp, stringResource(R.string.share_link), state.running.value) {
                    shareLink(context, state.url.value)
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, end = 16.dp, bottom = 16.dp)
            ) {
                Box(Modifier.align(Alignment.CenterEnd)) {
                    ZoodButton(stringResource(R.string.close), onClick = { state.collapse() })
                }
            }
        }
    }
}

/**
 * Banner is the top of the sheet: a map picture with the time left, the burn-down ring, and the
 * buttons for less and more time. progress is 1 when the sheet is at its peek height and 0 when
 * it's expanded. As progress grows, the ring fades out and the time and buttons move up into the
 * part of the sheet that shows.
 */
@Composable
private fun Banner(state: TimedShareState, now: Long, progress: Float) {
    val context = LocalContext.current
    val running = state.running.value
    val controlColor: Color
    val texture: Int
    if (running) {
        controlColor = Color.White
        texture = R.drawable.ic_timed_share_map_texture_on
    } else {
        controlColor = colorResource(R.color.outline)
        texture = R.drawable.ic_timed_share_map_texture_off
    }
    val shiftUp = -24 * progress
    val shiftIn = 8 * progress

    val remaining = state.remaining(now)
    val timeText: String
    var fraction = 0f
    if (remaining < 1) {
        timeText = stringResource(R.string.off)
    } else {
        val hms = HoursMinutesSeconds(remaining)
        if (hms.hours > 0) {
            timeText = stringResource(R.string.hours_abbreviated_msg, hms.hours)
        } else if (hms.minutes > 0) {
            timeText = stringResource(R.string.minutes_abbreviated_msg, hms.minutes)
        } else {
            timeText = stringResource(R.string.seconds_abbreviated_msg, hms.seconds)
        }
        val total = state.duration.longValue
        if (total > 0) {
            fraction = remaining.toFloat() / total.toFloat()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(texture),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // The drag handle
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .size(24.dp, 4.dp)
                .background(controlColor, RoundedCornerShape(2.dp))
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { state.subtractTime(context) },
                enabled = running,
                modifier = Modifier
                    .size(44.dp)
                    .offset(shiftIn.dp, shiftUp.dp),
            ) {
                Icon(painterResource(R.drawable.ic_remove_circle_outline), contentDescription = null, tint = controlColor)
            }
            BurnDownRing(fraction, running, Modifier.alpha(1f - progress))
            IconButton(
                onClick = { state.addTime() },
                enabled = running,
                modifier = Modifier
                    .size(44.dp)
                    .offset((-shiftIn).dp, shiftUp.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add_circle_outline), contentDescription = null, tint = controlColor)
            }
        }
        Text(
            text = timeText,
            style = MaterialTheme.typography.titleLarge,
            color = controlColor,
            modifier = Modifier.offset(0.dp, shiftUp.dp),
        )
    }
}

// BurnDownRing draws an 80dp ring that shows the share's time left in white and its time used in
// light blue. With no share running, it's a plain outline.
@Composable
private fun BurnDownRing(fractionLeft: Float, running: Boolean, modifier: Modifier) {
    val burnedColor = colorResource(R.color.zood_blue_light)
    val disabledColor = colorResource(R.color.outline)
    Canvas(modifier.size(80.dp)) {
        val strokeWidth = 10.dp.toPx()
        val half = strokeWidth / 2
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(half, half)
        val stroke = Stroke(width = strokeWidth)
        if (running) {
            val burnedSweep = 360f * (1f - fractionLeft)
            drawArc(burnedColor, -90f, burnedSweep, false, topLeft, arcSize, style = stroke)
            drawArc(Color.White, -90f + burnedSweep, 360f * fractionLeft, false, topLeft, arcSize, style = stroke)
        } else {
            drawArc(disabledColor, 0f, 360f, false, topLeft, arcSize, style = stroke)
        }
    }
}

@Composable
private fun LinkButton(icon: Int, text: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(allCaps(text))
    }
}

// restingOffset returns the sheet's offset at a position, in pixels below fully expanded.
private fun restingOffset(position: SheetPosition, height: Float, peekPx: Float): Float {
    return when (position) {
        SheetPosition.Expanded -> 0f
        SheetPosition.Peeking -> height - peekPx
        SheetPosition.Hidden -> height
    }
}

/**
 * peekProgress returns 1 when the sheet is at its peek height and 0 when it's expanded. It
 * returns 0 when no share is running, because the banner's layout changes only for a running
 * share.
 */
private fun peekProgress(running: Boolean, offset: Float, height: Float, peekPx: Float): Float {
    if (!running || height <= peekPx) {
        return 0f
    }
    val visible = height - offset
    val progress = 1f - (visible - peekPx) / (height - peekPx)
    return max(0f, min(1f, progress))
}

private fun copyLink(context: Context, url: String?) {
    if (url == null) {
        return
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newRawUri("Zood Location URL", Uri.parse(url)))
    Toast.makeText(context, "Link copied to clipboard", Toast.LENGTH_SHORT).show()
}

private fun shareLink(context: Context, url: String?) {
    if (url == null) {
        return
    }
    val sendIntent = Intent(Intent.ACTION_SEND)
    sendIntent.putExtra(Intent.EXTRA_TEXT, url)
    sendIntent.type = "text/plain"
    context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.send_to)))
}
