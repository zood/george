package xyz.zood.george.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import xyz.zood.george.R
import xyz.zood.george.UpdateStatusTracker
import xyz.zood.george.database.FriendLocation
import xyz.zood.george.database.FriendRecord
import xyz.zood.george.database.MovementType
import xyz.zood.george.geocoding.ReverseGeocodingCache
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// InfoPanelListener receives the actions the user takes on the info panel.
interface InfoPanelListener {
    fun onInfoPanelLocationRequested(friend: FriendRecord)
    fun onInfoPanelRemoveFriend(friend: FriendRecord)
    fun onInfoPanelSendLocation(username: String, location: FriendLocation?)
    fun onInfoPanelShareToggled(friend: FriendRecord, shouldShare: Boolean)
    fun onInfoPanelViewSafetyNumber(friend: FriendRecord)
}

// InfoPanelState holds the info panel's content and visibility. Change it with show and hide.
class InfoPanelState {
    // friend and location are what the panel shows, or null while the panel is hidden.
    private var friend: FriendRecord? = null
    private var location: FriendLocation? = null

    // shownFriend and shownLocation are what the panel draws. hide doesn't clear them, so the
    // panel keeps its content while it slides out.
    val shownFriend = mutableStateOf<FriendRecord?>(null)
    val shownLocation = mutableStateOf<FriendLocation?>(null)
    val visible = mutableStateOf(false)
    // sharing reports whether the account shares its location with the shown friend. The switch
    // changes it immediately, before the database changes.
    val sharing = mutableStateOf(false)
    val updateStatus = mutableStateOf(UpdateStatusTracker.State.NotRequested)

    fun show(friend: FriendRecord, loc: FriendLocation?) {
        this.friend = friend
        this.location = loc
        shownFriend.value = friend
        shownLocation.value = loc
        sharing.value = friend.sendingBoxId != null
        updateStatus.value = UpdateStatusTracker.getFriendState(friend.id)
        visible.value = true
    }

    fun hide() {
        friend = null
        location = null
        visible.value = false
    }

    fun getFriend(): FriendRecord? {
        return friend
    }

    fun getFriendId(): Long {
        val f = friend
        if (f == null) {
            return -1
        }
        return f.id
    }

    fun isHidden(): Boolean {
        return !visible.value
    }

    // updateFriendRecord replaces the shown friend's record with a newer copy.
    fun updateFriendRecord(update: FriendRecord) {
        val f = friend
        if (f == null || f.id != update.id) {
            return
        }
        friend = update
        shownFriend.value = update
        sharing.value = update.sendingBoxId != null
    }

    fun updateRefreshProgressBarState(friendId: Long) {
        updateStatus.value = UpdateStatusTracker.getFriendState(friendId)
    }
}

// InfoPanel is a card about the selected friend: their location and its age, their battery, and
// controls for refreshing and sharing. It slides in from the start edge.
@Composable
fun InfoPanel(state: InfoPanelState, listener: InfoPanelListener) {
    val slideSpring = spring<IntOffset>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium,
    )
    AnimatedVisibility(
        visible = state.visible.value,
        enter = slideInHorizontally(slideSpring) { width -> -width },
        exit = slideOutHorizontally(slideSpring) { width -> -width },
    ) {
        val friend = state.shownFriend.value
        if (friend != null) {
            PanelCard(friend, state.shownLocation.value, state, listener)
        }
    }
}

@Composable
private fun PanelCard(friend: FriendRecord, loc: FriendLocation?, state: InfoPanelState, listener: InfoPanelListener) {
    val user = friend.user
    if (user == null) {
        return
    }
    val shape = RoundedCornerShape(8.dp)
    val sharingWithUs = friend.receivingBoxId != null
    // now is updated every 15 seconds, to keep the relative times and the refresh button current.
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(friend.id, loc) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            delay(15.seconds)
        }
    }

    Box(
        Modifier
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .fillMaxWidth()
            .shadow(4.dp, shape)
            .clip(shape)
            .background(colorResource(R.color.surface))
    ) {
        Column(Modifier.padding(bottom = 12.dp)) {
            UpdateStatusBar(state.updateStatus.value, show = sharingWithUs && loc != null)
            Row(
                modifier = Modifier.padding(start = 16.dp, top = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = user.username,
                    style = MaterialTheme.typography.titleSmall,
                    color = colorResource(R.color.text_primary),
                )
                if (sharingWithUs && loc != null && loc.bearing != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_sharp_navigation_20dp),
                        contentDescription = null,
                        tint = colorResource(R.color.text_tertiary),
                        modifier = Modifier.rotate(loc.bearing),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            StatusRow(loc, sharingWithUs, now.longValue)
            Spacer(Modifier.height(4.dp))
            Text(
                text = addressText(friend, loc),
                style = MaterialTheme.typography.bodySmall,
                color = colorResource(R.color.text_secondary),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RefreshButton(friend, loc, sharingWithUs, now.longValue, listener)
                Spacer(Modifier.weight(1f))
                val label: String
                if (state.sharing.value) {
                    label = stringResource(R.string.sharing)
                } else {
                    label = stringResource(R.string.not_sharing)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorResource(R.color.text_secondary),
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = state.sharing.value,
                    onCheckedChange = { checked ->
                        state.sharing.value = checked
                        listener.onInfoPanelShareToggled(friend, checked)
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
        }
        OverflowMenu(friend, loc, listener, Modifier.align(Alignment.TopEnd))
    }
}

/**
 * UpdateStatusBar is the strip along the top of the card that shows the state of a location
 * request: yellow while waiting, blue once the friend's phone acknowledged it, red if it was
 * denied.
 */
@Composable
private fun UpdateStatusBar(status: UpdateStatusTracker.State, show: Boolean) {
    var color = Color.Transparent
    when (status) {
        UpdateStatusTracker.State.Requested -> color = colorResource(R.color.zood_canary)
        UpdateStatusTracker.State.RequestedAndUnresponsive -> color = colorResource(R.color.inactive)
        UpdateStatusTracker.State.RequestDenied -> color = colorResource(R.color.zood_red)
        UpdateStatusTracker.State.RequestAcknowledged -> color = colorResource(R.color.zood_blue)
        else -> {}
    }
    if (show && color != Color.Transparent) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
            color = color,
            trackColor = Color.Transparent,
        )
    } else {
        Spacer(Modifier.height(4.dp))
    }
}

// StatusRow shows the friend's battery, how they're moving, and the age of their location. It
// keeps its height when there's nothing to show.
@Composable
private fun StatusRow(loc: FriendLocation?, sharingWithUs: Boolean, now: Long) {
    Row(
        modifier = Modifier
            .padding(start = 16.dp)
            .height(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (sharingWithUs && loc != null) {
            val batteryLevel = loc.batteryLevel
            if (batteryLevel != null) {
                Icon(
                    painter = painterResource(batteryIcon(batteryLevel, loc.batteryCharging == true)),
                    contentDescription = null,
                    tint = colorResource(R.color.zood_green),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.battery_percent_msg, batteryLevel),
                    color = colorResource(R.color.zood_green),
                    fontSize = 12.sp,
                )
            }
            val motion = motionIcon(loc.movement)
            if (motion != 0) {
                Spacer(Modifier.width(4.dp))
                Icon(painterResource(motion), contentDescription = null, tint = colorResource(R.color.text_tertiary))
            }
            Text(
                text = stringResource(R.string.info_panel_last_update_msg, relativeTime(LocalContext.current, loc.time, now)),
                color = colorResource(R.color.text_tertiary),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun RefreshButton(friend: FriendRecord, loc: FriendLocation?, sharingWithUs: Boolean, now: Long, listener: InfoPanelListener) {
    if (!sharingWithUs) {
        // Keeps the row's height when there's no button.
        Spacer(Modifier.height(ButtonDefaults.MinHeight))
        return
    }
    // The button is disabled for two minutes after an update, and shows the time left.
    var enabled = true
    var text = stringResource(R.string.refresh)
    if (loc != null && now - loc.time < 2 * DateUtils.MINUTE_IN_MILLIS) {
        enabled = false
        val secondsSince = (now - loc.time) / 1000
        var minutes = 1
        if (secondsSince <= 60) {
            minutes = 2
        }
        text = stringResource(R.string.wait_duration_msg, minutes)
    }
    ZoodButton(
        text = text,
        onClick = { listener.onInfoPanelLocationRequested(friend) },
        enabled = enabled,
        icon = R.drawable.ic_refresh_24dp,
    )
}

@Composable
private fun OverflowMenu(friend: FriendRecord, loc: FriendLocation?, listener: InfoPanelListener, modifier: Modifier) {
    val open = remember { mutableStateOf(false) }
    Box(modifier.padding(top = 12.dp, end = 12.dp)) {
        IconButton(onClick = { open.value = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_sharp_more_vert_24dp),
                contentDescription = null,
                tint = colorResource(R.color.text_secondary),
            )
        }
        DropdownMenu(expanded = open.value, onDismissRequest = { open.value = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.send_location_ellipsis)) },
                onClick = {
                    open.value = false
                    val user = friend.user
                    if (user != null) {
                        listener.onInfoPanelSendLocation(user.username, loc)
                    }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.view_safety_number)) },
                onClick = {
                    open.value = false
                    listener.onInfoPanelViewSafetyNumber(friend)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_friend)) },
                onClick = {
                    open.value = false
                    listener.onInfoPanelRemoveFriend(friend)
                },
            )
        }
    }
}

// addressText returns the line under the status row: the friend's address, or the reason it
// isn't available.
@Composable
private fun addressText(friend: FriendRecord, loc: FriendLocation?): String {
    if (friend.receivingBoxId == null) {
        return stringResource(R.string.not_sharing_with_you)
    }
    if (loc == null) {
        return stringResource(R.string.waiting_for_location_ellipsis)
    }

    val context = LocalContext.current
    val address = remember(loc.latitude, loc.longitude) { mutableStateOf<String?>(null) }
    DisposableEffect(loc.latitude, loc.longitude) {
        // current is false once the location changes, so a late result is ignored.
        var current = true
        val cached = ReverseGeocodingCache.get(loc.latitude, loc.longitude)
        if (cached != null) {
            address.value = cached.address
        } else {
            ReverseGeocodingCache.fetch(context, loc.latitude, loc.longitude) { rg ->
                if (current) {
                    if (rg != null) {
                        address.value = rg.address
                    } else {
                        address.value = formatCoordinates(loc.latitude, loc.longitude)
                    }
                }
            }
        }
        onDispose {
            current = false
        }
    }
    val text = address.value
    if (text == null) {
        return stringResource(R.string.loading_ellipsis)
    }
    return text
}

// formatCoordinates formats a location with '.' as the decimal separator, so it can't be confused
// with the ',' between the values.
private fun formatCoordinates(lat: Double, lng: Double): String {
    return String.format(Locale.US, "%.5f, %.5f", lat, lng)
}

private fun relativeTime(context: Context, time: Long, now: Long): String {
    if (time >= now - 60 * DateUtils.SECOND_IN_MILLIS) {
        return context.getString(R.string.now)
    }
    return DateUtils.getRelativeTimeSpanString(
        time,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

@DrawableRes
private fun motionIcon(movement: MovementType): Int {
    when (movement) {
        MovementType.Bicycle -> return R.drawable.ic_sharp_bike_20dp
        MovementType.OnFoot, MovementType.Running, MovementType.Walking -> return R.drawable.ic_sharp_walk_20dp
        MovementType.Vehicle -> return R.drawable.ic_sharp_car_20dp
        else -> return 0
    }
}

@DrawableRes
private fun batteryIcon(level: Int, charging: Boolean): Int {
    if (charging) {
        if (level >= 95) return R.drawable.ic_sharp_battery_charging_full_20dp
        if (level >= 85) return R.drawable.ic_sharp_battery_charging_90_20dp
        if (level >= 70) return R.drawable.ic_sharp_battery_charging_80_20dp
        if (level >= 55) return R.drawable.ic_sharp_battery_charging_60_20dp
        if (level >= 40) return R.drawable.ic_sharp_battery_charging_50_20dp
        if (level >= 25) return R.drawable.ic_sharp_battery_charging_30_20dp
        return R.drawable.ic_sharp_battery_charging_20_20dp
    }
    if (level >= 95) return R.drawable.ic_sharp_battery_full_20dp
    if (level >= 85) return R.drawable.ic_sharp_battery_90_20dp
    if (level >= 70) return R.drawable.ic_sharp_battery_80_20dp
    if (level >= 55) return R.drawable.ic_sharp_battery_60_20dp
    if (level >= 40) return R.drawable.ic_sharp_battery_50_20dp
    if (level >= 25) return R.drawable.ic_sharp_battery_30_20dp
    return R.drawable.ic_sharp_battery_20_20dp
}
