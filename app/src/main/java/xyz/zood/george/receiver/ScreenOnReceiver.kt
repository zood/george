package xyz.zood.george.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import xyz.zood.george.L
import xyz.zood.george.service.ScreamerService

class ScreenOnReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        L.i("ScreenOnReceiver.onReceive")

        val i = ScreamerService.newStopIntent(context, false)
        ContextCompat.startForegroundService(context, i)
    }
}
