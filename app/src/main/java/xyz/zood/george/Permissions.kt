package xyz.zood.george

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.core.content.ContextCompat

// Ugly method names because https://stackoverflow.com/a/36193309/211180
object Permissions {
    @AnyThread
    @CheckResult
    fun checkBackgroundLocationPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

    @AnyThread
    @CheckResult
    fun checkForegroundLocationPermission(ctx: Context): Boolean {
        for (perm in foregroundLocationPermissions) {
            if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
        }
        return true
    }

    @AnyThread
    @CheckResult
    fun checkActivityRecognitionPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED

    @get:AnyThread
    @get:CheckResult
    val activityRecognitionPermissions: Array<String>
        get() = arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)

    @get:AnyThread
    @get:CheckResult
    val backgroundLocationPermissions: Array<String>
        get() = arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    @get:AnyThread
    @get:CheckResult
    val foregroundLocationPermissions: Array<String>
        get() = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
}
