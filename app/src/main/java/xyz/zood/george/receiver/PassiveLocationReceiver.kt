package xyz.zood.george.receiver

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import xyz.zood.george.App
import xyz.zood.george.L
import xyz.zood.george.LocationUtils
import xyz.zood.george.Permissions

class PassiveLocationReceiver : BroadcastReceiver() {

    @UiThread
    override fun onReceive(context: Context, intent: Intent?) {
//        L.i("PLR.onReceive");
        // Don't report the location if we're in the foreground, because they'll just be duplicates
        if (App.isInForeground || App.isLimitedShareRunning) {
            return
        }

        if (intent == null) {
            return
        }

        // Missing extras are a programming error.
        @Suppress("DEPRECATION")
        val location = intent.extras!!.get(LocationManager.KEY_LOCATION_CHANGED) as Location?
        if (location == null) {
            return
        }

        LocationUtils.upload(location)
    }

    companion object {
        private const val LOCATION_REQUEST_CODE = 788

        private val handler: Handler

        // only read and written on the handler's thread
        private var isRunning = false

        init {
            val thread = HandlerThread(PassiveLocationReceiver::class.java.simpleName)
            thread.start()
            handler = Handler(thread.looper)
        }

        @AnyThread
        private fun newIntent(context: Context): Intent {
            return Intent(context, PassiveLocationReceiver::class.java)
        }

        @AnyThread
        private fun newPendingIntent(context: Context): PendingIntent {
            return PendingIntent.getBroadcast(
                context,
                LOCATION_REQUEST_CODE,
                newIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        }

        @AnyThread
        fun requestUpdates(context: Context) {
            L.i("PLR.requestUpdates")
            handler.post { requestUpdatesNow(context) }
        }

        @WorkerThread
        private fun requestUpdatesNow(context: Context) {
            if (isRunning) {
                return
            }

            if (!Permissions.checkBackgroundLocationPermission(context)) {
                return
            }

            val lm = context.getSystemService(LocationManager::class.java)

            // make sure the device has a 'passive' provider.
            val providers = lm.allProviders
            if (!providers.contains(LocationManager.PASSIVE_PROVIDER)) {
                // no 'passive' provider so don't request passive location updates
                return
            }

            // the background location permission was checked above
            @Suppress("MissingPermission")
            lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 1000, 1f, newPendingIntent(context))
            isRunning = true
        }

        @AnyThread
        fun stopUpdates(context: Context) {
            L.i("PLR.stopUpdates")
            handler.post { stopUpdatesNow(context) }
        }

        @WorkerThread
        private fun stopUpdatesNow(context: Context) {
            if (!isRunning) {
                return
            }

            val lm = context.getSystemService(LocationManager::class.java)
            lm.removeUpdates(newPendingIntent(context))
            isRunning = false
        }
    }
}
