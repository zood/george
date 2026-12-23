package xyz.zood.george
import androidx.annotation.WorkerThread

fun interface WorkerRunnable : Runnable {
    @WorkerThread
    override fun run()
}
