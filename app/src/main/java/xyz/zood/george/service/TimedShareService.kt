package xyz.zood.george.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import xyz.zood.george.App
import xyz.zood.george.CloudLogger
import xyz.zood.george.Constants
import xyz.zood.george.Hex
import xyz.zood.george.L
import xyz.zood.george.LocationUtils
import xyz.zood.george.MainActivity
import xyz.zood.george.Permissions
import xyz.zood.george.Prefs
import xyz.zood.george.R
import xyz.zood.george.Sodium
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import java.lang.ref.WeakReference
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Future

// TimedShareService shares this device's location for 30 minutes with someone who isn't a
// friend, through a link that opens in the web viewer. The link's format is protocol.
class TimedShareService : Service(), LocationListenerCompat {

    private var startTime: Long = 0
    private var shareDuration: Long = 0
    private var isStarted = false

    // keyPair and sendingBoxId are set in startLimitedShare, before the share is reported as
    // started.
    private lateinit var keyPair: KeyPair
    private lateinit var sendingBoxId: ByteArray
    private var locMgr: LocationManager? = null

    private var stopTask: Future<*>? = null

    @UiThread
    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    override fun onCreate() {
        super.onCreate()
        singleton = this
    }

    @UiThread
    override fun onDestroy() {
        if (isStarted) {
            shutdown()
        }
        singleton = null
        super.onDestroy()
    }

    @UiThread
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // With START_NOT_STICKY, the system never restarts the service with a null intent.
        val action = intent!!.getStringExtra(ARG_SERVICE_ACTION)
        if (action == null) {
            throw IllegalArgumentException("You must provide a service action")
        }

        if (!isStarted) {
            isStarted = true
            serviceHandler.post { startLimitedShare() }
        }

        return START_NOT_STICKY
    }

    @AnyThread
    fun getShareDuration(): Long {
        return shareDuration
    }

    @AnyThread
    fun getStartTime(): Long {
        return startTime
    }

    @AnyThread
    fun getUrl(): String {
        // k = the secret key created for this limited share
        // b = the drop box id locations will be dropped into/picked up from
        // i = id of the user sharing their location
        // u = username of the sharing user. not cryptographically required, just sent for presentation purposes
        // https://locationshare.zood.xyz/#k=<hex>&b=<hex>&i=<hex>&u=<username>
        val prefs = Prefs.get(this)
        val id = prefs.userId
        if (id == null) {
            throw RuntimeException("How is the user id null?")
        }
        val username = prefs.username
        if (username == null) {
            throw RuntimeException("How is the username null?")
        }
        return String.format(
            "https://locationshare.zood.xyz/#u=%s&k=%s&b=%s&i=%s",
            username,
            Hex.toHexString(keyPair.secretKey),
            Hex.toHexString(sendingBoxId),
            Hex.toHexString(id),
        )
    }

    @AnyThread
    fun isRunning(): Boolean {
        return isStarted
    }

    private fun scheduleStopTask() {
        // Copy the task into another variable, to avoid the race condition with the null check.
        val task = stopTask
        if (task != null) {
            task.cancel(true)
        }
        stopTask = null
        stopTask = App.runOnUiThreadCancellable(shareDuration) {
            stopTask = null
            stopSelf()
        }
    }

    @AnyThread
    private fun showNotification() {
        // since Android O, we need to create the notification channel
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr != null) {
            val name = getString(R.string.timed_share)
            val channel = NotificationChannel(TIMED_SHARE_CHANNEL_ID, name, NotificationManager.IMPORTANCE_LOW)
            channel.description = "Used only for the location broadcast notification."
            mgr.createNotificationChannel(channel)
        }

        val bldr = NotificationCompat.Builder(this, TIMED_SHARE_CHANNEL_ID)
        bldr.setSmallIcon(R.drawable.ic_timed_share)
        bldr.setContentTitle("Timed share is running")
        bldr.priority = NotificationCompat.PRIORITY_MIN
        val reqCode = (System.currentTimeMillis() % 10000).toInt()
        val openIntent = PendingIntent.getActivity(
            this,
            reqCode,
            MainActivity.newIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        bldr.setContentIntent(openIntent)
        ServiceCompat.startForeground(this, NOTIFICATION_ID, bldr.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    // The foreground location permission is checked first.
    @SuppressLint("MissingPermission")
    @WorkerThread
    private fun startLimitedShare() {
        if (!Permissions.checkForegroundLocationPermission(this)) {
            Toast.makeText(this, R.string.need_background_location_permission, Toast.LENGTH_SHORT).show()
            stopSelf()
            return
        }

        val lm: LocationManager? = getSystemService(LocationManager::class.java)
        locMgr = lm
        if (lm == null) {
            Toast.makeText(this, R.string.location_service_not_available_on_device, Toast.LENGTH_SHORT).show()
            stopSelf()
            return
        }
        val provider = LocationUtils.getBestProvider(lm)
        if (provider == null) {
            Toast.makeText(this, R.string.no_location_provider_available, Toast.LENGTH_SHORT).show()
            stopSelf()
            return
        }

        startTime = System.currentTimeMillis()
        // 30 minutes + 30 seconds. The 30 seconds is so the countdown timer shows
        // 30m for at least a little while. It looks weird to start with '29m'.
        shareDuration = 30L * 60 * 1000 + 30 * 1000
        App.isLimitedShareRunning = true

        showNotification()

        // create a user
        val kp = KeyPair()
        keyPair = kp
        val result = Sodium.generateKeyPair(kp)
        if (result != 0) {
            CloudLogger.log("TimedShareService failed to generate a keypair - result: $result")
            return
        }

        val boxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(boxId)
        sendingBoxId = boxId

        // add the user to the db for LocationUploadService to use
        try {
            DB.get().addLimitedShare(kp.publicKey, boxId)
        } catch (dbe: DB.DBException) {
            L.e("startLimitedShare", dbe)
            return
        }

        IsRunning = true
        isStarted = true
        notifyShareStarted(startTime, shareDuration)

        val req = LocationRequestCompat.Builder(5 * DateUtils.SECOND_IN_MILLIS)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
        LocationManagerCompat.requestLocationUpdates(lm, provider, req, App.getExecutor(), this)

        // schedule a runnable to shut us down
        scheduleStopTask()
    }

    @SuppressLint("MissingPermission")
    @UiThread
    private fun shutdown() {
        isStarted = false
        val task = stopTask
        if (task != null) {
            task.cancel(true)
            stopTask = null
        }
        startTime = 0
        shareDuration = 0
        App.isLimitedShareRunning = false
        @Suppress("DEPRECATION")
        stopForeground(true)
        val lm = locMgr
        if (Permissions.checkForegroundLocationPermission(this) && lm != null) {
            LocationManagerCompat.removeUpdates(lm, this)
        }
        App.runInBackground { DB.get().deleteLimitedShares() }
        IsRunning = false
        notifyShareFinished()
    }

    /**
     * Change the duration of the timed share.
     * @param duration The new duration.
     */
    @UiThread
    fun updateDuration(duration: Long) {
        if (!isStarted) {
            return
        }

        if (duration <= 0) {
            stopSelf()
            return
        }

        shareDuration = duration
        notifyDurationChanged(shareDuration)
        scheduleStopTask()
    }

    @WorkerThread
    override fun onLocationChanged(location: Location) {
        LocationUtils.upload(location)
    }

    //region Listener

    interface Listener {
        @WorkerThread
        fun onTimedShareStarted(startTime: Long, duration: Long) {
        }

        @WorkerThread
        fun onTimedShareFinished() {
        }

        @WorkerThread
        fun onTimedShareDurationChanged(duration: Long) {
        }
    }

    private fun notifyDurationChanged(duration: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onTimedShareDurationChanged(duration)
                }
            }
        }
    }

    @AnyThread
    private fun notifyShareFinished() {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onTimedShareFinished()
                }
            }
        }
    }

    @AnyThread
    private fun notifyShareStarted(startTime: Long, duration: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onTimedShareStarted(startTime, duration)
                }
            }
        }
    }

    //endregion

    companion object {
        private const val ARG_SERVICE_ACTION = "service_action"
        private const val NOTIFICATION_ID = 22 // arbitrary number

        const val ACTION_START = "start"
        const val ACTION_COPY_LINK = "copy_link"
        const val TIMED_SHARE_CHANNEL_ID = "limited_share_01"

        /**
         * IsRunning is checked by LocationUtils. In the event that the process is cleaned
         * up without notice, the record of this limited share would still exist in the database
         * when the app comes back, and location data will continue to be shared with the limited share.
         * That's bad, so LocationUtils checks this to see if the service is actually running,
         * and if it's not, it will wipe the limited share data from the db.
         */
        @Volatile
        var IsRunning = false

        private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()

        private val serviceHandler: Handler

        init {
            val thread = HandlerThread("TimedShareService")
            thread.start()
            serviceHandler = Handler(thread.looper)
        }

        /*
        Service binding is an unreliable mess. Just make this a global. It greatly
        simplifies the ViewModel and TimedShareFragment.
         */
        @Volatile
        private var singleton: TimedShareService? = null

        @AnyThread
        fun get(): TimedShareService? {
            return singleton
        }

        @AnyThread
        private fun isValidServiceAction(action: String?): Boolean {
            return action == ACTION_START || action == ACTION_COPY_LINK
        }

        @AnyThread
        fun newIntent(context: Context, action: String?): Intent {
            if (!isValidServiceAction(action)) {
                throw IllegalArgumentException("Invalid service action")
            }
            val i = Intent(context, TimedShareService::class.java)
            i.putExtra(ARG_SERVICE_ACTION, action)
            return i
        }

        @AnyThread
        fun addListener(listener: Listener) {
            listeners.add(WeakReference(listener))
        }

        @AnyThread
        fun removeListener(listener: Listener) {
            var i = 0
            while (i < listeners.size) {
                val l = listeners[i].get()
                if (l == null || l === listener) {
                    listeners.removeAt(i)
                    continue
                }
                i++
            }
        }
    }
}
