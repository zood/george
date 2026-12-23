package xyz.zood.george.worker

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.text.format.DateUtils
import androidx.annotation.AnyThread
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import androidx.work.Constraints
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import xyz.zood.george.App
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.L
import xyz.zood.george.LocationUtils
import xyz.zood.george.Permissions
import xyz.zood.george.Prefs
import java.time.Duration
import java.util.UUID

// LocationWorker uploads this device's location periodically in the background. Enqueued work
// refers to this class by name, so its name and package must not change.
class LocationWorker(ctx: Context, params: WorkerParameters) : ListenableWorker(ctx, params), LocationListenerCompat {

    private var future: SettableFuture<Result>? = null
    private var locMgr: LocationManager? = null

    // The background location permission is checked before requesting updates.
    @SuppressLint("MissingPermission")
    override fun startWork(): ListenableFuture<Result> {
//        L.i("LW.startWork");
        val f = SettableFuture.create<Result>()
        future = f

        val ctx = applicationContext
        if (!AuthenticationManager.isLoggedIn(ctx)) {
            L.i("LW.doWork cancelling because not logged in")
            WorkManager.getInstance(ctx).cancelWorkById(ID)
            f.set(Result.success())
            return f
        }

        if (App.isInForeground || App.isLimitedShareRunning) {
            L.i("LW.doWork returning from startWork() because because App.isInForeground || App.isLimitedShareRunning")
            f.set(Result.success())
            return f
        }

        // The run is skipped if a location was uploaded in the last 2 minutes.
        val timeSince = System.currentTimeMillis() - Prefs.get(ctx).lastLocationUpdateTime
        if (timeSince < 2 * DateUtils.MINUTE_IN_MILLIS) {
            f.set(Result.success())
            return f
        }

        if (!Permissions.checkBackgroundLocationPermission(ctx)) {
            f.set(Result.success())
            return f
        }

        val lm: LocationManager? = ctx.getSystemService(LocationManager::class.java)
        if (lm == null) {
            f.set(Result.success())
            return f
        }
        locMgr = lm
        val provider = LocationUtils.getBestProvider(lm)
        if (provider == null) {
            f.set(Result.success())
            return f
        }

        val req = LocationRequestCompat.Builder(0).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        LocationManagerCompat.requestLocationUpdates(lm, provider, req, App.getExecutor(), this)

        return f
    }

    @SuppressLint("MissingPermission")
    override fun onLocationChanged(location: Location) {
        // Updates are only requested after startWork set both fields.
        LocationUtils.uploadFuture(location, future!!) // asynchronous
        LocationManagerCompat.removeUpdates(locMgr!!, this)
    }

    @SuppressLint("MissingPermission")
    override fun onStopped() {
        super.onStopped()

        L.i("LW.onStopped called")
        val lm = locMgr
        if (lm != null) {
            LocationManagerCompat.removeUpdates(lm, this)
        }
        val f = future
        if (f != null && !f.isDone) {
            f.set(Result.failure())
        }
    }

    companion object {
        val ID: UUID = UUID.fromString("f7b3aa9e-4f0b-4eed-a2fb-97a09e48fbc9")

        @AnyThread
        fun scheduleLocationWorker(ctx: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresCharging(false)
                .setRequiresDeviceIdle(false)
                .build()
            val req = PeriodicWorkRequest.Builder(LocationWorker::class.java, Duration.ofMinutes(15))
                .setConstraints(constraints)
                .setId(ID)
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }

        @AnyThread
        fun unscheduleLocationWorker(ctx: Context) {
            WorkManager.getInstance(ctx).cancelWorkById(ID)
        }
    }
}
