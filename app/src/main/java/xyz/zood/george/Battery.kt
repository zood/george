package xyz.zood.george
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.annotation.CheckResult

object Battery {

    class State internal constructor() {
        var level: Int = -1
        var isCharging: Boolean = false
    }

    @CheckResult
    fun getState(context: Context): State {
        val state = State()

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val status = context.registerReceiver(null, filter)
        if (status == null) {
            return state
        }

        state.level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val chargingState = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        state.isCharging = chargingState == BatteryManager.BATTERY_STATUS_CHARGING ||
                chargingState == BatteryManager.BATTERY_STATUS_FULL

        return state
    }
}
