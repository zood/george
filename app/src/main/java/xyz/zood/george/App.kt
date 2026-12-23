package xyz.zood.george

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import androidx.appcompat.app.AppCompatDelegate
import xyz.zood.george.api.TaskSender
import xyz.zood.george.database.DB
import xyz.zood.george.receiver.PassiveLocationReceiver
import xyz.zood.george.worker.LocationWorker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

class App : Application() {

    // Both are set at the start of onCreate, before anything can use them.
    private lateinit var uiThreadHandler: Handler
    private lateinit var executor: ExecutorService

    override fun onCreate() {
        sApp = this
        L.resetLog(this)
        L.i("========================")
        L.i("      App.onCreate")
        L.i("========================")
        super.onCreate()

        AppCompatDelegate.setCompatVectorFromResourcesEnabled(true)
        applyNightMode(Prefs.get(this).nightMode)

        val result = Sodium.init()
        if (result != 0 && result != 1) {
            throw RuntimeException("sodium_init failed. Unsafe to proceed in this state.")
        }

        uiThreadHandler = Handler(Looper.myLooper()!!)
        executor = Executors.newCachedThreadPool()
        DB.init(this, false)
        TaskSender.get().start(this)

        // perform this in the background because querying the AuthenticationManager the first time
        // will load the Prefs from disk
        val ctx: Context = this
        runInBackground {
            if (AuthenticationManager.isLoggedIn(ctx)) {
                LocationWorker.scheduleLocationWorker(ctx)
                PassiveLocationReceiver.requestUpdates(ctx)
            }
        }
    }

    companion object {
        @Volatile
        private var sApp: App? = null

        var isInForeground: Boolean = false

        var isLimitedShareRunning: Boolean = false

        // applyNightMode switches the app to mode, one of AppCompatDelegate's MODE_NIGHT_FOLLOW_SYSTEM,
        // MODE_NIGHT_NO, or MODE_NIGHT_YES. Android 12 and later are told the app's mode, so the
        // launch screen matches it too. Earlier versions rely on AppCompat.
        @UiThread
        fun applyNightMode(@AppCompatDelegate.NightMode mode: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val uiMode: Int = when (mode) {
                    AppCompatDelegate.MODE_NIGHT_NO -> {
                        UiModeManager.MODE_NIGHT_NO
                    }
                    AppCompatDelegate.MODE_NIGHT_YES -> {
                        UiModeManager.MODE_NIGHT_YES
                    }
                    else -> {
                        // For an app, MODE_NIGHT_AUTO means following the system
                        UiModeManager.MODE_NIGHT_AUTO
                    }
                }
                getApp().getSystemService(UiModeManager::class.java).setApplicationNightMode(uiMode)
            } else {
                AppCompatDelegate.setDefaultNightMode(mode)
            }
        }

        @AnyThread
        fun getApp(): App {
            return sApp!!
        }

        fun getExecutor(): ExecutorService {
            return getApp().executor
        }

        @AnyThread
        fun runOnUiThread(r: UiRunnable) {
            getApp().uiThreadHandler.post(r)
        }

        fun runOnUiThread(r: UiRunnable, delayMs: Long) {
            getApp().uiThreadHandler.postDelayed(r, delayMs)
        }

        fun runOnUiThreadCancellable(delay: Long, r: UiRunnable): Future<*> {
            val app = getApp()
            val task = WorkerRunnable {
                var interrupted = false
                try {
                    Thread.sleep(delay)
                } catch (_: InterruptedException) {
                    interrupted = true
                }
                if (!interrupted) {
                    app.uiThreadHandler.post(r)
                }
            }
            return app.executor.submit(task)
        }

        @AnyThread
        fun runInBackground(r: WorkerRunnable) {
            getApp().executor.execute(r)
        }
    }
}
