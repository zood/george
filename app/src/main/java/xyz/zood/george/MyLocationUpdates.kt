package xyz.zood.george

import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.annotation.UiThread
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat

/**
 * MyLocationUpdates requests this device's location every second between start and stop. It
 * passes each location to the listener and uploads it to the friends the account shares with.
 * start requires the foreground location permission.
 */
class MyLocationUpdates(ctx: Context) : LocationListenerCompat {

    fun interface Listener {
        @UiThread
        fun onMyLocationChanged(location: Location)
    }

    private val appContext = ctx.applicationContext
    private val locationManager = appContext.getSystemService(LocationManager::class.java)
    private val request = LocationRequestCompat.Builder(1000)
        .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
        .build()
    private var running = false
    private var listener: Listener? = null

    @UiThread
    fun setListener(l: Listener?) {
        listener = l
    }

    @UiThread
    fun start(ctx: Context) {
        if (running) {
            return
        }
        // The permission is checked here too, so the request never runs without it.
        if (!Permissions.checkForegroundLocationPermission(ctx)) {
            return
        }
        val provider = LocationUtils.getBestProvider(locationManager)
        if (provider == null) {
            return
        }
        L.i("using location provider '$provider'")
        LocationManagerCompat.requestLocationUpdates(locationManager, provider, request, App.getExecutor(), this)
        running = true
    }

    @UiThread
    fun stop() {
        if (!running) {
            return
        }
        // Removing updates also requires the permission. Without it there are no updates to
        // remove, because Android kills the app's process when a permission is revoked.
        if (Permissions.checkForegroundLocationPermission(appContext)) {
            LocationManagerCompat.removeUpdates(locationManager, this)
        }
        running = false
    }

    // onLocationChanged is called on a background thread, from App.getExecutor().
    override fun onLocationChanged(location: Location) {
        App.runOnUiThread {
            val l = listener
            if (l != null) {
                l.onMyLocationChanged(location)
            }
        }

        // share the location with all the user's friends
        LocationUtils.upload(location)
    }
}
