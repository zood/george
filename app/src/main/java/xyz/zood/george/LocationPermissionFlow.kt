package xyz.zood.george

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.UiThread
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.ActivityCompat
import androidx.core.location.LocationManagerCompat
import xyz.zood.george.database.DB

/**
 * LocationPermissionFlow requests the location permissions the main screen uses: foreground
 * location, to show and share the device's location, and background location, to keep sharing it
 * while the app isn't open. It shows a rationale first when Android recommends one, and a banner
 * after the user denies a request.
 */
class LocationPermissionFlow(private val myLocationUpdates: MyLocationUpdates) {

    enum class Dialog {
        None,
        // ForegroundRationale explains why the app uses foreground location.
        ForegroundRationale,
        // BackgroundRationale explains why the app uses background location.
        BackgroundRationale,
        // BackgroundRationaleForAddFriend is BackgroundRationale with a "no thanks" button.
        BackgroundRationaleForAddFriend,
        // ForegroundFix explains how to grant foreground location after the user denied it.
        ForegroundFix,
        // BackgroundFix explains how to grant background location after the user denied it.
        BackgroundFix,
    }

    // Request lists the permission requests. Each has its own launcher, because each result is
    // handled differently.
    enum class Request {
        Foreground,
        Background,
        BackgroundForAddFriend,
    }

    // Requester launches a permission request. Requests are made only while one is set.
    fun interface Requester {
        fun request(request: Request, permissions: Array<String>)
    }

    val dialog = mutableStateOf(Dialog.None)
    val foregroundBanner = mutableStateOf(false)
    val backgroundBanner = mutableStateOf(false)
    // foregroundFixCanAsk reports whether Android can still show its foreground location request.
    // When it can't, the permission can only be granted in the app's settings.
    val foregroundFixCanAsk = mutableStateOf(false)
    private var requester: Requester? = null

    @UiThread
    fun setRequester(r: Requester?) {
        requester = r
    }

    // onStart checks the location permissions and requests the missing ones.
    @UiThread
    fun onStart(activity: Activity) {
        // A missing permission doesn't turn its banner on, because Android has no "not asked yet"
        // state. A banner turns on only after the user denies a request.
        if (Permissions.checkBackgroundLocationPermission(activity)) {
            backgroundBanner.value = false
        }
        if (Permissions.checkForegroundLocationPermission(activity)) {
            foregroundBanner.value = false
            foregroundGranted(activity)
            return
        }

        if (dialog.value == Dialog.ForegroundRationale) {
            return
        }
        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)) {
            dialog.value = Dialog.ForegroundRationale
        } else {
            request(Request.Foreground, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    // onAddFriendClicked reports whether the add friend screen can be shown. Without background
    // location, it requests that permission and returns false.
    @UiThread
    fun onAddFriendClicked(activity: Activity): Boolean {
        if (Permissions.checkBackgroundLocationPermission(activity)) {
            return true
        }
        askForBackground(activity, true)
        return false
    }

    //region Answers from Android's permission dialogs

    @UiThread
    fun onForegroundResult(activity: Activity) {
        if (Permissions.checkForegroundLocationPermission(activity)) {
            foregroundBanner.value = false
            foregroundGranted(activity)
        } else {
            foregroundBanner.value = true
        }
    }

    @UiThread
    fun onBackgroundResult(activity: Activity) {
        if (Permissions.checkBackgroundLocationPermission(activity)) {
            backgroundBanner.value = false
            verifyLocationServicesEnabled(activity)
        } else {
            backgroundBanner.value = true
        }
    }

    // onBackgroundForAddFriendResult reports whether the add friend screen can be shown.
    @UiThread
    fun onBackgroundForAddFriendResult(activity: Activity): Boolean {
        return Permissions.checkBackgroundLocationPermission(activity)
    }

    //endregion

    //region The dialogs' buttons

    @UiThread
    fun onRationaleOk() {
        val shown = dialog.value
        dialog.value = Dialog.None
        when (shown) {
            Dialog.ForegroundRationale -> request(Request.Foreground, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
            Dialog.BackgroundRationale -> request(Request.Background, Permissions.backgroundLocationPermissions)
            Dialog.BackgroundRationaleForAddFriend -> request(Request.BackgroundForAddFriend, Permissions.backgroundLocationPermissions)
            else -> {}
        }
    }

    @UiThread
    fun dismissDialog() {
        dialog.value = Dialog.None
    }

    @UiThread
    fun onForegroundBannerClicked(activity: Activity) {
        foregroundFixCanAsk.value = ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
        dialog.value = Dialog.ForegroundFix
    }

    @UiThread
    fun onBackgroundBannerClicked() {
        dialog.value = Dialog.BackgroundFix
    }

    @UiThread
    fun onForegroundFix(activity: Activity) {
        dialog.value = Dialog.None
        // When Android recommends a rationale, it can still show its request. Otherwise the
        // permission can only be granted in the app's settings.
        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)) {
            request(Request.Foreground, Permissions.foregroundLocationPermissions)
        } else {
            showAppSettings(activity)
        }
    }

    @UiThread
    fun onBackgroundFix(activity: Activity) {
        dialog.value = Dialog.None
        showAppSettings(activity)
    }

    //endregion

    @UiThread
    private fun foregroundGranted(activity: Activity) {
        myLocationUpdates.start(activity)

        // Sharing with friends while the app isn't open requires background location.
        App.runInBackground {
            val haveFriends = !DB.get().getFriends().isEmpty()
            if (haveFriends && !Permissions.checkBackgroundLocationPermission(activity)) {
                App.runOnUiThread { askForBackground(activity, false) }
            }
        }
    }

    @UiThread
    private fun askForBackground(activity: Activity, fromAddFriend: Boolean) {
        if (dialog.value == Dialog.BackgroundRationale || dialog.value == Dialog.BackgroundRationaleForAddFriend) {
            return
        }
        // requester is null if the main screen was disposed during the check for friends.
        if (requester == null) {
            return
        }
        if (fromAddFriend) {
            dialog.value = Dialog.BackgroundRationaleForAddFriend
        } else if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            dialog.value = Dialog.BackgroundRationale
        } else {
            request(Request.Background, Permissions.backgroundLocationPermissions)
        }
    }

    private fun request(request: Request, permissions: Array<String>) {
        val r = requester
        if (r != null) {
            r.request(request, permissions)
        }
    }

    private fun verifyLocationServicesEnabled(activity: Activity) {
        val lm = activity.getSystemService(LocationManager::class.java)
        if (LocationManagerCompat.isLocationEnabled(lm)) {
            return
        }
        if (requester == null) {
            return
        }
        Toast.makeText(activity, R.string.location_services_are_disabled, Toast.LENGTH_LONG).show()
    }

    private fun showAppSettings(activity: Activity) {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        i.data = Uri.fromParts("package", activity.packageName, null)
        activity.startActivity(i)
    }
}
