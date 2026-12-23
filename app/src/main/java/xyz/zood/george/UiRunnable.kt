package xyz.zood.george
import androidx.annotation.UiThread

fun interface UiRunnable : Runnable {
    @UiThread
    override fun run()
}
