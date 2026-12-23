package xyz.zood.george.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.IBinder
import android.text.format.DateUtils
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import xyz.zood.george.App
import xyz.zood.george.L
import xyz.zood.george.R
import xyz.zood.george.receiver.ScreenOnReceiver
import java.io.IOException

// ScreamerService plays the ringtone at full volume to help find the phone, until it's dismissed,
// the screen turns on, or 5 minutes pass.
class ScreamerService : Service(), AudioManager.OnAudioFocusChangeListener {

    private var player: MediaPlayer? = null
    private var waitingForFocus = false
    private var screenOnReceiver: ScreenOnReceiver? = null

    enum class Action {
        Start,
        Stop,
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    @UiThread
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // With START_NOT_STICKY, the system never restarts the service with a null intent.
        val extras = intent!!.extras ?: throw RuntimeException("You need to call newIntent to instantiate this service")
        val action = extras.getString(ACTION_ARG)
        if (action.isNullOrEmpty()) {
            throw RuntimeException("How come newIntent didn't add an action to the intent?")
        }

        if (action == Action.Start.name) {
            App.runInBackground { scream() }
        } else if (action == Action.Stop.name) {
            val removeNotification = extras.getBoolean(REMOVE_NOTIFICATION_ARG)
            App.runInBackground { stopScreaming(removeNotification) }
        }

        return START_NOT_STICKY
    }

    @WorkerThread
    private fun scream() {
        showNotification()

        // set the volume to 100
        val mgr = getSystemService(AudioManager::class.java)
        if (mgr == null) {
            L.w("How is there no AudioManager?")
            return
        }
        val audioAttr = getAudioAttributes()
        mgr.setStreamVolume(audioAttr.volumeControlStream, 100, 0)
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttr)
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(this)
            .build()
        val reqResult = mgr.requestAudioFocus(req)
        when (reqResult) {
            AudioManager.AUDIOFOCUS_REQUEST_FAILED -> {
                L.w("Audio focus request failed")
                stopScreaming(true)
                return
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                L.w("Audio focus request delayed")
                waitingForFocus = true
                // TODO: this also logs "granted", though the focus request is only delayed.
                L.i("Audio focus request granted")
            }
            else -> L.i("Audio focus request granted")
        }

        // start playing the ringtone
        val p = MediaPlayer()
        player = p
        try {
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            if (soundUri == null) {
                L.w("Default ringtone not found")
                stopScreaming(true)
                return
            }
            p.setDataSource(this, soundUri)
            @Suppress("DEPRECATION")
            p.setAudioStreamType(AudioManager.STREAM_MUSIC)
            p.isLooping = true
            p.prepare()
        } catch (ex: IOException) {
            val msg = ex.localizedMessage
            if (msg != null) {
                L.w(msg, ex)
            } else {
                L.w("exception without message", ex)
            }
            return
        }
        p.start()

        // listen for SCREEN_ON
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
        val receiver = ScreenOnReceiver()
        screenOnReceiver = receiver
        registerReceiver(receiver, filter)

        App.runInBackground {
            try {
                Thread.sleep(5 * DateUtils.MINUTE_IN_MILLIS)
                stopScreaming(false)
            } catch (_: InterruptedException) {
            }
            val current = player
            if (current != null && current.isPlaying) {
                current.stop()
            }
        }
    }

    private fun showNotification() {
        // we need to create the notification channel
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr != null) {
            val name = getString(R.string.find_my_phone)
            val channel = NotificationChannel(SCREAMER_CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH)
            channel.description = getString(R.string.screamer_channel_description_msg)
            mgr.createNotificationChannel(channel)
        }

        val bldr = NotificationCompat.Builder(this, SCREAMER_CHANNEL_ID)
        bldr.setSmallIcon(R.mipmap.ic_launcher)
        bldr.setContentTitle(getString(R.string.screamer_notification_msg))
        val reqCode = (System.currentTimeMillis() % 1000).toInt()
        val stopIntent = PendingIntent.getService(
            this,
            reqCode,
            newStopIntent(this, true),
            PendingIntent.FLAG_UPDATE_CURRENT,
        )
        bldr.addAction(R.drawable.ic_clear_black_24px, getString(R.string.dismiss), stopIntent)
        ServiceCompat.startForeground(this, NOTIFICATION_ID, bldr.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    private fun stopScreaming(removeNotification: Boolean) {
        val receiver = screenOnReceiver
        if (receiver != null) {
            unregisterReceiver(receiver)
            screenOnReceiver = null
        }

        val p = player
        if (p != null && p.isPlaying) {
            p.stop()
            p.release()
            player = null
        }

        val mgr = getSystemService(AudioManager::class.java)
        if (mgr == null) {
            L.w("How is there no AudioManager?")
            return
        }
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(getAudioAttributes())
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(this)
            .build()
        mgr.abandonAudioFocusRequest(req)

        // The deprecated call, because ServiceCompat.stopForeground's flags have no exact match for
        // stopForeground(false).
        @Suppress("DEPRECATION")
        stopForeground(removeNotification)
    }

    //region OnAudioFocusChangeListener

    override fun onAudioFocusChange(focusChange: Int) {
        if (waitingForFocus && focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            waitingForFocus = false
            return
        }

        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            stopScreaming(false)
        }
    }

    //endregion

    companion object {
        private const val SCREAMER_CHANNEL_ID = "scream_01"
        private const val NOTIFICATION_ID = 92
        private const val ACTION_ARG = "action"
        private const val REMOVE_NOTIFICATION_ARG = "remove_notification"

        private fun getAudioAttributes(): AudioAttributes {
            return AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build()
        }

        fun newStartIntent(context: Context): Intent {
            val i = Intent(context, ScreamerService::class.java)
            i.putExtra(ACTION_ARG, Action.Start.name)
            return i
        }

        fun newStopIntent(context: Context, removeNotification: Boolean): Intent {
            val i = Intent(context, ScreamerService::class.java)
            i.putExtra(ACTION_ARG, Action.Stop.name)
            i.putExtra(REMOVE_NOTIFICATION_ARG, removeNotification)
            return i
        }
    }
}
