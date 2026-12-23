package xyz.zood.george.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import xyz.zood.george.App
import xyz.zood.george.FriendshipManager
import xyz.zood.george.L
import xyz.zood.george.LocationPermissionFlow
import xyz.zood.george.R
import xyz.zood.george.UpdateStatusTracker
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.UserComm
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendLocation
import xyz.zood.george.database.FriendRecord
import xyz.zood.george.map.FOLLOW_ME
import xyz.zood.george.map.FriendsMap
import xyz.zood.george.map.FriendsMapView
import xyz.zood.george.network.Network
import xyz.zood.george.viewmodels.MainViewModel
import java.util.Locale

// MainDialog lists the main screen's dialogs, except the location permission dialogs.
enum class MainDialog {
    None,
    // ConnectionInfo explains the "unable to connect" banner.
    ConnectionInfo,
    // DataRestricted explains how to lift Android's background data restriction.
    DataRestricted,
    // RemoveFriend confirms removing a friend.
    RemoveFriend,
    // RemoveFriendError reports that removing a friend failed.
    RemoveFriendError,
}

// MainScreenState holds the main screen's state: the map, the info panel and the dialogs.
// Call start and stop as the screen starts and stops, and dispose when the screen is gone.
class MainScreenState(
    private val activity: ComponentActivity,
    private val accessToken: String,
    private val keyPair: KeyPair,
    val viewModel: MainViewModel,
    private val onShowAddFriend: () -> Unit,
    private val onShowSafetyNumber: (username: String, publicKey: ByteArray) -> Unit,
) : FriendsMap.Listener, InfoPanelListener, DB.Listener, UpdateStatusTracker.Listener {

    val infoPanel = InfoPanelState()
    val map = FriendsMap(activity, this)
    val dialog = mutableStateOf(MainDialog.None)
    // dataRestricted is true when Android restricts the app's background data.
    val dataRestricted = mutableStateOf(false)
    // friendToRemove is the friend that the remove friend dialog is for.
    private var friendToRemove: FriendRecord? = null
    private val friendshipManager = FriendshipManager(activity, DB.get(), OscarClient.getQueue(activity), accessToken, keyPair)
    private var disposed = false

    init {
        DB.get().addListener(this)
        viewModel.myLocationUpdates.setListener { location -> map.onMyLocationChanged(location) }
    }

    @UiThread
    fun start() {
        App.isInForeground = true
        dataRestricted.value = Network.isBackgroundDataRestricted(activity)
        viewModel.locationPermissions.onStart(activity)
        UpdateStatusTracker.addListener(this)
        viewModel.liveConnection.start(activity, accessToken)
    }

    @UiThread
    fun stop() {
        UpdateStatusTracker.removeListener(this)
        map.saveCamera()
        viewModel.myLocationUpdates.stop()
        viewModel.liveConnection.stop()
        App.isInForeground = false
    }

    @UiThread
    fun dispose() {
        disposed = true
        DB.get().removeListener(this)
        viewModel.myLocationUpdates.setListener(null)
        map.destroy()
    }

    //region The controls

    @UiThread
    fun onFriendSelected(friend: FriendRecord) {
        viewModel.timedShare.collapse()
        if (!map.isReady()) {
            return
        }
        val alreadyShown = infoPanel.getFriendId() == friend.id
        val loc = map.selectFriend(friend.id, alreadyShown)
        if (loc == null) {
            // The friend has no location on the map.
            showInfoPanel(friend, null)
            return
        }
        if (!alreadyShown) {
            showInfoPanel(friend, loc)
        }
    }

    @UiThread
    fun onMyLocationButtonClicked() {
        map.followMe()
        infoPanel.hide()
    }

    @UiThread
    fun onAddFriendClicked() {
        if (viewModel.locationPermissions.onAddFriendClicked(activity)) {
            showAddFriendSoon()
        }
    }

    /**
     * showAddFriendSoon posts a call to show the add friend screen to the main thread. Showing
     * it right after the background location permission is granted gives a black screen on
     * some devices.
     */
    @UiThread
    fun showAddFriendSoon() {
        App.runOnUiThread {
            if (!disposed) {
                onShowAddFriend()
            }
        }
    }

    @UiThread
    fun onRemoveFriendConfirmed() {
        dialog.value = MainDialog.None
        val friend = friendToRemove
        friendToRemove = null
        if (friend == null) {
            return
        }
        App.runInBackground {
            onRemoveFriendFinished(friendshipManager.removeFriend(friend))
        }
    }

    @UiThread
    fun onFixDataRestriction() {
        dialog.value = MainDialog.None
        val i = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS)
        i.data = Uri.fromParts("package", activity.packageName, null)
        activity.startActivity(i)
    }

    @UiThread
    private fun showInfoPanel(friend: FriendRecord, loc: FriendLocation?) {
        infoPanel.show(friend, loc)

        // if the location data for the friend is really old, request a refresh
        if (loc != null && System.currentTimeMillis() - loc.time > DateUtils.MINUTE_IN_MILLIS * 20) {
            onInfoPanelLocationRequested(friend)
        }
    }

    //endregion

    //region FriendshipManager results

    @WorkerThread
    private fun onStartShareFinished(success: Boolean) {
        if (!success) {
            App.runOnUiThread {
                Toast.makeText(activity, R.string.toast_enable_sharing_error_msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    @WorkerThread
    private fun onStopShareFinished(success: Boolean) {
        if (!success) {
            App.runOnUiThread {
                Toast.makeText(activity, R.string.toast_disable_sharing_error_msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    @WorkerThread
    private fun onRemoveFriendFinished(success: Boolean) {
        if (!success) {
            App.runOnUiThread {
                if (!disposed) {
                    dialog.value = MainDialog.RemoveFriendError
                }
            }
        }
    }

    //endregion

    //region FriendsMap.Listener

    override fun onMapClicked() {
        infoPanel.hide()
    }

    override fun onMyLocationClicked() {
        infoPanel.hide()
    }

    override fun onFriendClicked(friendId: Long, location: FriendLocation) {
        if (infoPanel.getFriendId() == friendId) {
            return
        }
        App.runInBackground {
            val friend = DB.get().getFriendById(friendId)
            if (friend != null) {
                App.runOnUiThread { showInfoPanel(friend, location) }
            }
        }
    }

    //endregion

    //region InfoPanelListener

    override fun onInfoPanelLocationRequested(friend: FriendRecord) {
        App.runInBackground { requestLocation(friend) }
    }

    @WorkerThread
    private fun requestLocation(friend: FriendRecord) {
        val user = friend.user
        if (user == null) {
            return
        }
        if (friend.receivingBoxId == null) {
            L.w(user.username + " doesn't share their location with us")
            return
        }
        L.i("requesting location from " + user.username)
        val comm = UserComm.newLocationUpdateRequest()
        UpdateStatusTracker.setLastRequestTime(friend.id, System.currentTimeMillis())
        val errMsg = OscarClient.queueSendMessage(OscarClient.getQueue(activity), user, keyPair, accessToken, comm.toJSON(), true, true)
        if (errMsg != null) {
            L.w("manual location request failed: $errMsg")
        }
    }

    override fun onInfoPanelRemoveFriend(friend: FriendRecord) {
        friendToRemove = friend
        dialog.value = MainDialog.RemoveFriend
    }

    override fun onInfoPanelSendLocation(username: String, location: FriendLocation?) {
        if (location == null) {
            // the friend isn't sharing their location with us
            return
        }
        val i = Intent(Intent.ACTION_VIEW)
        val geoStr = String.format(Locale.ENGLISH, "geo:0,0?q=%f,%f(%s)", location.latitude, location.longitude, username)
        i.data = Uri.parse(geoStr)
        activity.startActivity(i)
    }

    override fun onInfoPanelShareToggled(friend: FriendRecord, shouldShare: Boolean) {
        App.runInBackground {
            if (shouldShare) {
                onStartShareFinished(friendshipManager.startSharingWith(friend))
            } else {
                onStopShareFinished(friendshipManager.stopSharingWith(friend))
            }
        }
    }

    override fun onInfoPanelViewSafetyNumber(friend: FriendRecord) {
        val user = friend.user
        if (user != null) {
            onShowSafetyNumber(user.username, user.publicKey)
        }
    }

    //endregion

    //region DB.Listener

    override fun onFriendLocationUpdated(loc: FriendLocation) {
        val friend = infoPanel.getFriend()
        if (friend != null && friend.id == loc.friendId) {
            showInfoPanel(friend, loc)
        }
        map.onFriendLocationUpdated(loc)
    }

    override fun onFriendRemoved(friendId: Long) {
        map.removeFriend(friendId)
        if (infoPanel.getFriendId() == friendId) {
            infoPanel.hide()
        }
    }

    override fun onLocationSharingGranted(userId: Long) {
        val friend = DB.get().getFriendByUserId(userId)
        if (friend == null) {
            return
        }
        App.runOnUiThread {
            if (infoPanel.getFriendId() == friend.id) {
                showInfoPanel(friend, null)
            }
        }
    }

    override fun onLocationSharingRevoked(userId: Long) {
        val friend = DB.get().getFriendByUserId(userId)
        if (friend == null) {
            return
        }
        App.runOnUiThread {
            map.removeFriend(friend.id)
            if (infoPanel.getFriendId() == friend.id) {
                showInfoPanel(friend, null)
            }
        }
    }

    override fun onStartedSharingWithUser(userId: Long) {
        updateInfoPanelFriend(userId)
    }

    override fun onStoppedSharingWithUser(userId: Long) {
        updateInfoPanelFriend(userId)
    }

    @WorkerThread
    private fun updateInfoPanelFriend(userId: Long) {
        val friend = DB.get().getFriendByUserId(userId)
        if (friend == null) {
            L.w("MainScreenState.updateInfoPanelFriend couldn't obtain a FriendRecord")
            return
        }
        App.runOnUiThread {
            if (infoPanel.getFriendId() == friend.id) {
                infoPanel.updateFriendRecord(friend)
            }
        }
    }

    //endregion

    override fun onUpdateStatusChanged(friendId: Long) {
        if (infoPanel.getFriendId() == friendId) {
            infoPanel.updateRefreshProgressBarState(friendId)
        }
    }
}

// MainScreen shows the map of friends' locations, with the friends bar below it and the buttons,
// banners, info panel and timed share sheet over it.
@Composable
fun MainScreen(
    accessToken: String,
    keyPair: KeyPair,
    onShowSettings: () -> Unit,
    onShowAddFriend: () -> Unit,
    onShowSafetyNumber: (username: String, publicKey: ByteArray) -> Unit,
) {
    val activity = LocalActivity.current as ComponentActivity
    val state = remember {
        val viewModel = ViewModelProvider(activity).get(MainViewModel::class.java)
        MainScreenState(activity, accessToken, keyPair, viewModel, onShowAddFriend, onShowSafetyNumber)
    }

    // The launchers must be set up before the lifecycle effect below, because start can launch
    // a permission request.
    val permissions = state.viewModel.locationPermissions
    val foregroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissions.onForegroundResult(activity)
    }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissions.onBackgroundResult(activity)
    }
    val addFriendLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (permissions.onBackgroundForAddFriendResult(activity)) {
            state.showAddFriendSoon()
        }
    }
    DisposableEffect(permissions) {
        permissions.setRequester { request, perms ->
            when (request) {
                LocationPermissionFlow.Request.Foreground -> foregroundLauncher.launch(perms)
                LocationPermissionFlow.Request.Background -> backgroundLauncher.launch(perms)
                LocationPermissionFlow.Request.BackgroundForAddFriend -> addFriendLauncher.launch(perms)
            }
        }
        onDispose { permissions.setRequester(null) }
    }
    DisposableEffect(state) {
        onDispose { state.dispose() }
    }
    LifecycleStartEffect(state) {
        state.start()
        onStopOrDispose { state.stop() }
    }

    // While a timed share is running, the top of its sheet shows above the friends bar, and the
    // timed share button and the info panel move up by the same height.
    val timedShare = state.viewModel.timedShare
    var shiftTarget = 0.dp
    if (timedShare.running.value) {
        shiftTarget = -dimensionResource(R.dimen.timed_share_sheet_peek_height)
    }
    val shift = animateDpAsState(shiftTarget)
    // The map and the bars' backgrounds extend to the screen's edges. The controls are inset by
    // sides to stay out of display cutouts and landscape navigation bars.
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val surface = colorResource(R.color.surface)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // On a screen wider than it is tall, such as a foldable's inner display, the info panel
        // and the timed share sheet are a card at the start edge. On a taller screen they span
        // its width.
        val wide = maxWidth > maxHeight
        var cardMaxWidth = Dp.Infinity
        if (wide) {
            cardMaxWidth = ContentMaxWidth
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(surface)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                FriendsMapView(state.map, Modifier.fillMaxSize())
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(sides)
                        .widthIn(max = cardMaxWidth)
                        .fillMaxWidth()
                        .offset { IntOffset(0, shift.value.roundToPx()) }
                ) {
                    InfoPanel(state.infoPanel, state)
                }
                TopControls(state, activity, onShowSettings)
                // The info panel covers the timed share button's position.
                if (!state.infoPanel.visible.value) {
                    TimedShareButton(
                        timedShare,
                        Modifier
                            .align(Alignment.BottomEnd)
                            .windowInsetsPadding(sides)
                            .offset {
                                // On a wide screen the sheet is a card at the start edge, clear of
                                // the button, so the button doesn't move.
                                var y = shift.value.roundToPx()
                                if (wide) {
                                    y = 0
                                }
                                IntOffset(0, y)
                            }
                            .padding(16.dp),
                    )
                }
                // The sheet slides up from behind the friends bar. The clip hides it while it's
                // collapsed.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxHeight()
                        .widthIn(max = cardMaxWidth)
                        .fillMaxWidth()
                        .clipToBounds()
                ) {
                    TimedShareSheet(timedShare)
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .shadow(12.dp)
                    .background(surface)
                    .windowInsetsPadding(sides)
            ) {
                FriendsBarWithData(
                    onFriendSelected = { friend -> state.onFriendSelected(friend) },
                    onAddFriend = { state.onAddFriendClicked() },
                )
            }
        }
    }

    MainDialogs(state)
    PermissionDialogs(permissions, activity)
}

// TopControls shows the problem banners below the status bar, and the settings and my location
// buttons below the banners.
@Composable
private fun TopControls(state: MainScreenState, activity: Activity, onShowSettings: () -> Unit) {
    val permissions = state.viewModel.locationPermissions
    Column(Modifier.fillMaxWidth()) {
        // The map shows behind the status bar.
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Banner(state.dataRestricted.value, R.string.background_data_is_restricted, R.string.fix) {
            state.dialog.value = MainDialog.DataRestricted
        }
        Banner(state.viewModel.liveConnection.disconnected.value, R.string.unable_to_connect_to_zood_servers, R.string.info) {
            state.dialog.value = MainDialog.ConnectionInfo
        }
        Banner(permissions.foregroundBanner.value, R.string.location_permission_needed, R.string.fix) {
            permissions.onForegroundBannerClicked(activity)
        }
        Banner(permissions.backgroundBanner.value, R.string.background_location_permission_needed, R.string.fix) {
            permissions.onBackgroundBannerClicked()
        }

        Column(
            Modifier
                .align(Alignment.End)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MapButton(
                icon = R.drawable.ic_settings_24dp,
                label = stringResource(R.string.settings),
                iconColor = colorResource(R.color.text_secondary),
                onClick = onShowSettings,
            )
            var myLocationColor = colorResource(R.color.text_secondary)
            if (state.map.following.longValue == FOLLOW_ME) {
                myLocationColor = colorResource(R.color.colorAccent)
            }
            MapButton(
                icon = R.drawable.ic_my_location_black_24dp,
                label = stringResource(R.string.my_location),
                iconColor = myLocationColor,
                onClick = { state.onMyLocationButtonClicked() },
            )
        }
    }
}

// TimedShareButton opens the timed share sheet. It's blue while a timed share is running.
@Composable
private fun TimedShareButton(timedShare: TimedShareState, modifier: Modifier) {
    val running = timedShare.running.value
    var containerColor = colorResource(R.color.surface)
    var iconColor = colorResource(R.color.zood_blue)
    if (running) {
        containerColor = colorResource(R.color.zood_blue_dark)
        iconColor = Color.White
    }
    MapButton(
        icon = R.drawable.ic_pin,
        label = stringResource(R.string.timed_share),
        iconColor = iconColor,
        onClick = { timedShare.expand() },
        containerColor = containerColor,
        // The blue fill shows on the dark map without an outline.
        outlined = !running,
        modifier = modifier,
    )
}

// MapButton is a floating action button over the map. In the dark theme an outlined button has
// a visible outline, because a shadow doesn't show on the dark map.
@Composable
private fun MapButton(
    @DrawableRes icon: Int,
    label: String,
    iconColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = colorResource(R.color.surface),
    outlined: Boolean = true,
) {
    var outlineColor = Color.Transparent
    if (outlined) {
        outlineColor = colorResource(R.color.map_button_outline)
    }
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.border(1.dp, outlineColor, FloatingActionButtonDefaults.shape),
        containerColor = containerColor,
        contentColor = iconColor,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

// Banner is a red strip that describes a problem, with a button that explains or fixes it. It
// slides open and closed.
@Composable
private fun Banner(visible: Boolean, @StringRes message: Int, @StringRes action: Int, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(colorResource(R.color.zood_red))
        ) {
            // The red background extends to the screen's edges, and the text and button are inset
            // to stay out of display cutouts.
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                )
                TextButton(
                    onClick = onClick,
                    colors = ButtonDefaults.textButtonColors(contentColor = colorResource(R.color.zood_blue)),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(allCaps(stringResource(action)))
                }
            }
            val onePixel = (1f / LocalDensity.current.density).dp
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(onePixel)
                    .background(colorResource(R.color.zood_grey))
            )
        }
    }
}

@Composable
private fun MainDialogs(state: MainScreenState) {
    val close = { state.dialog.value = MainDialog.None }
    when (state.dialog.value) {
        MainDialog.None -> {}
        MainDialog.ConnectionInfo -> MessageDialog(
            title = null,
            message = stringResource(R.string.unable_to_connect_msg),
            confirmText = stringResource(R.string.ok),
            onConfirm = close,
            dismissText = null,
            onDismiss = close,
        )
        MainDialog.DataRestricted -> MessageDialog(
            title = stringResource(R.string.data_restricted),
            message = stringResource(R.string.background_data_restricted_msg),
            confirmText = stringResource(R.string.system_settings),
            onConfirm = { state.onFixDataRestriction() },
            dismissText = stringResource(R.string.ignore),
            onDismiss = close,
        )
        MainDialog.RemoveFriend -> MessageDialog(
            title = stringResource(R.string.remove_friend_interrogative),
            message = stringResource(R.string.remove_friend_prompt_msg),
            confirmText = stringResource(R.string.remove),
            onConfirm = { state.onRemoveFriendConfirmed() },
            dismissText = stringResource(R.string.cancel),
            onDismiss = close,
        )
        MainDialog.RemoveFriendError -> MessageDialog(
            title = stringResource(R.string.unexpected_error),
            message = stringResource(R.string.remove_friend_error_msg),
            confirmText = stringResource(R.string.ok),
            onConfirm = close,
            dismissText = null,
            onDismiss = close,
        )
    }
}

@Composable
private fun PermissionDialogs(permissions: LocationPermissionFlow, activity: Activity) {
    val dismiss = { permissions.dismissDialog() }
    val rationaleOk = { permissions.onRationaleOk() }
    when (permissions.dialog.value) {
        LocationPermissionFlow.Dialog.None -> {}
        LocationPermissionFlow.Dialog.ForegroundRationale -> MessageDialog(
            title = stringResource(R.string.permission_request),
            message = stringResource(R.string.foreground_location_permission_reason_msg),
            confirmText = stringResource(R.string.ok),
            onConfirm = rationaleOk,
            dismissText = null,
            onDismiss = {},
            cancelable = false,
        )
        LocationPermissionFlow.Dialog.BackgroundRationale -> MessageDialog(
            title = stringResource(R.string.permission_request),
            message = stringResource(R.string.background_location_permission_reason_msg),
            confirmText = stringResource(R.string.ok),
            onConfirm = rationaleOk,
            dismissText = null,
            onDismiss = {},
            cancelable = false,
        )
        LocationPermissionFlow.Dialog.BackgroundRationaleForAddFriend -> MessageDialog(
            title = stringResource(R.string.permission_request),
            message = stringResource(R.string.background_location_permission_reason_msg),
            confirmText = stringResource(R.string.ok),
            onConfirm = rationaleOk,
            dismissText = stringResource(R.string.no_thanks),
            onDismiss = dismiss,
            cancelable = false,
        )
        LocationPermissionFlow.Dialog.ForegroundFix -> {
            var msgId = R.string.grant_foreground_location_permission_via_settings_msg
            if (permissions.foregroundFixCanAsk.value) {
                msgId = R.string.grant_foreground_location_permission_msg
            }
            MessageDialog(
                title = stringResource(R.string.location_permission),
                message = stringResource(msgId),
                confirmText = stringResource(R.string.fix),
                onConfirm = { permissions.onForegroundFix(activity) },
                dismissText = stringResource(R.string.ignore),
                onDismiss = dismiss,
            )
        }
        LocationPermissionFlow.Dialog.BackgroundFix -> MessageDialog(
            title = stringResource(R.string.background_permission),
            message = stringResource(R.string.grant_background_location_permission_via_settings_msg),
            confirmText = stringResource(R.string.fix),
            onConfirm = { permissions.onBackgroundFix(activity) },
            dismissText = stringResource(R.string.ignore),
            onDismiss = dismiss,
        )
    }
}

// MessageDialog is an AlertDialog with a message and one or two buttons. A dialog that isn't
// cancelable ignores back and taps outside it.
@Composable
private fun MessageDialog(
    title: String?,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String?,
    onDismiss: () -> Unit,
    cancelable: Boolean = true,
) {
    var titleContent: (@Composable () -> Unit)? = null
    if (title != null) {
        titleContent = { Text(title) }
    }
    var dismissButton: (@Composable () -> Unit)? = null
    if (dismissText != null) {
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissText)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = titleContent,
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmText)
            }
        },
        dismissButton = dismissButton,
        properties = DialogProperties(dismissOnBackPress = cancelable, dismissOnClickOutside = cancelable),
    )
}
