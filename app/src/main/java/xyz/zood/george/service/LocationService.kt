package xyz.zood.george.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import xyz.zood.george.App
import xyz.zood.george.L
import xyz.zood.george.LocationUtils
import xyz.zood.george.Permissions
import xyz.zood.george.Prefs
import xyz.zood.george.R
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.UserComm
import xyz.zood.george.database.DB
import java.util.concurrent.Future

// LocationService gets a fresh location for a friend who requested one, then sends the friend a
// message that the request is finished.
class LocationService : Service(), LocationListenerCompat {

    // set in onCreate
    private lateinit var locMgr: LocationManager
    private var timeout: Future<*>? = null
    private var requestingUserId: Long = -1

    override fun onCreate() {
        L.i("LocationService.onCreate")
        super.onCreate()

        locMgr = getSystemService(LocationManager::class.java)
        timeout = App.runOnUiThreadCancellable(30 * DateUtils.SECOND_IN_MILLIS) {
            L.i("LocationService.timer expired")
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        L.i("LocationService.onStartCommand")
        // With START_NOT_STICKY, the system never restarts the service with a null intent.
        requestingUserId = intent!!.getLongExtra(REQUESTING_USER_ID, -1)
        startForegroundService()
        startLocationUpdates()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    override fun onDestroy() {
        L.i("LocationService.onDestroy")
        super.onDestroy()

        stopLocationUpdates()
        val t = timeout
        if (t != null) {
            t.cancel(false)
            timeout = null
        }

        if (requestingUserId != -1L) {
            val prefs = Prefs.get(this)
            val token = prefs.accessToken
            val kp = prefs.keyPair
            val user = DB.get().getUser(requestingUserId)
            if (token != null && kp != null && user != null) {
                val finished = UserComm.newLocationUpdateRequestReceived(UserComm.LOCATION_UPDATE_REQUEST_ACTION_FINISHED)
                val errMsg = OscarClient.queueSendMessage(
                    OscarClient.getQueue(applicationContext), user, kp, token, finished.toJSON(), true, true
                )
                if (errMsg != null) {
                    L.w("LocationService errorNotifyingRequestingUser: $errMsg")
                }
            }
        }
    }

    override fun onLocationChanged(loc: Location) {
        LocationUtils.upload(loc)

        // if we get a location with an accuracy of <= 10 meters, that's good enough.
        val isAccurate = loc.hasAccuracy() && loc.accuracy <= 10
        // Also check that it's a recent value, and not some cached value the system gave us.
        val isRecent = (System.currentTimeMillis() - loc.time) < 30 * DateUtils.SECOND_IN_MILLIS
        if (isAccurate && isRecent) {
            L.i("LocationService - stopping")
            stopSelf()
        }
    }

    private fun startForegroundService() {
        L.i("LocationService.startForegroundService")
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, FINDING_LOCATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.finding_your_location))
            .setSmallIcon(R.drawable.ic_position_service)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    private fun createNotificationChannel() {
        val name = getString(R.string.finding_location)
        val channel = NotificationChannel(FINDING_LOCATION_CHANNEL_ID, name, NotificationManager.IMPORTANCE_MIN)
        channel.description = "Used when trying to find your location."
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    // The background location permission is checked right before requesting updates.
    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val provider = LocationUtils.getBestProvider(locMgr)
        if (provider == null) {
            stopSelf()
            return
        }
        val req = LocationRequestCompat.Builder(500)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
        if (!Permissions.checkBackgroundLocationPermission(this)) {
            stopSelf()
            return
        }
        LocationManagerCompat.requestLocationUpdates(locMgr, provider, req, this, Looper.getMainLooper())
    }

    @SuppressLint("MissingPermission")
    private fun stopLocationUpdates() {
        LocationManagerCompat.removeUpdates(locMgr, this)
    }

    companion object {
        private const val FINDING_LOCATION_CHANNEL_ID = "finding_location_01"
        private const val NOTIFICATION_ID = 44 // arbitrary number
        private const val REQUESTING_USER_ID = "requesting_user_id"

        fun newIntent(context: Context, userId: Long): Intent {
            val intent = Intent(context, LocationService::class.java)
            intent.putExtra(REQUESTING_USER_ID, userId)
            return intent
        }
    }
}
