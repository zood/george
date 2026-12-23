package xyz.zood.george.api
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.text.format.DateUtils
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import retrofit2.Call
import xyz.zood.george.CloudLogger
import xyz.zood.george.L
import xyz.zood.george.api.task.AddFcmTokenTask
import xyz.zood.george.api.task.DeleteFcmTokenTask
import xyz.zood.george.api.task.DeleteMessageTask
import xyz.zood.george.api.task.DropPackageTask
import xyz.zood.george.api.task.SendMessageTask
import java.io.IOException

// TaskSender sends the tasks in OscarClient's persistent queue, one at a time, on its own thread.
class TaskSender private constructor() {

    private val handler: Handler

    @Volatile
    private var isRunning = false

    init {
        val thread = HandlerThread(TaskSender::class.java.simpleName)
        thread.start()
        handler = Handler(thread.looper)
    }

    @WorkerThread
    private fun processQueue(ctx: Context) {
        val queue = OscarClient.getQueue(ctx)
        val pwrMgr = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager?
        if (pwrMgr == null) {
            CloudLogger.log("PowerManager is null")
            return
        }

        while (true) {
            val task = queue.blockingPeek()
            val api = OscarClient.newInstance(task.accessToken)
            // TODO: a malformed task (missing fields) throws here, outside the try, so the exception
            // escapes processQueue.
            val call: Call<*> = when (task.apiMethod) {
                AddFcmTokenTask.NAME -> api.addFcmToken((task as AddFcmTokenTask).body)
                DeleteFcmTokenTask.NAME -> api.deleteFcmToken((task as DeleteFcmTokenTask).fcmToken)
                DeleteMessageTask.NAME -> api.deleteMessage((task as DeleteMessageTask).messageId)
                DropPackageTask.NAME -> {
                    val dpt = task as DropPackageTask
                    api.dropPackage(dpt.hexBoxId!!, dpt.pkg!!)
                }
                SendMessageTask.NAME -> {
                    val smt = task as SendMessageTask
                    val om = OutboundMessage()
                    om.cipherText = smt.message.cipherText
                    om.nonce = smt.message.nonce
                    om.urgent = smt.urgent
                    om.isTransient = smt.isTransient
                    api.sendMessage(smt.hexUserId, om)
                }
                else -> throw RuntimeException("Unknown task type")
            }

            val wakeLock = pwrMgr.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zoodlocation:tasksenderlock")
            // retryLater is set when the server failed temporarily, and delays the next attempt.
            var retryLater = false
            try {
                wakeLock.acquire(30 * DateUtils.SECOND_IN_MILLIS)
                val response = call.execute()
                if (response.isSuccessful) {
                    queue.poll()
                } else {
                    val err = OscarError.fromResponse(response)
                    L.i("problem executing task: " + call.request().method + " " + call.request().url + " (HTTP " + response.code() + ")")
                    if (err != null) {
                        L.i("  $err")
                    }
                    if (isTemporaryFailure(response.code())) {
                        // The server or its proxy failed temporarily, for example while restarting.
                        // The task stays at the head of the queue and is sent again in a minute,
                        // as after a lost connection.
                        retryLater = true
                    } else {
                        // The server will never accept this request, because it's malformed (400),
                        // the access token expired (401), or the user doesn't exist (404). Sending
                        // it again would block every task behind it, so it's dropped.
                        L.w("TaskSender dropping " + task.apiMethod + " after HTTP " + response.code())
                        queue.poll()
                    }
                }
            } catch (e: IOException) {
                L.w("task (" + task.apiMethod + ") exception", e)
                // a connection problem. we'll try again when the connection is back.
                sleep(60 * DateUtils.SECOND_IN_MILLIS)
                continue
            } catch (t: Throwable) {
                L.w("processQueue - Throwable", t)
                queue.poll()
            } finally {
                try {
                    // There's a chance that this wakelock may time out right before we release it
                    // If that happens, calling release will throw an Exception.
                    wakeLock.release()
                } catch (_: Exception) {
                }
            }
            if (retryLater) {
                sleep(60 * DateUtils.SECOND_IN_MILLIS)
            }
        }
    }

    /**
     * A wrapped up version of Thread.sleep() that converts the InterruptedException into a RuntimeException
     * so we don't have try-catches littering our code everytime we want to sleep.
     * Also, we never interrupt threads in Zood, so the RuntimeException should never really occur.
     * @param millis Duration to sleep in milliseconds
     */
    private fun sleep(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (ie: InterruptedException) {
            throw RuntimeException("Interrupted while sleeping", ie)
        }
    }

    @AnyThread
    @Synchronized
    fun start(ctx: Application) {
        if (isRunning) {
            return
        }
        isRunning = true
        handler.post { processQueue(ctx) }
    }

    companion object {
        @Volatile
        private var sSingleton: TaskSender? = null

        @AnyThread
        fun get(): TaskSender {
            synchronized(TaskSender::class.java) {
                var s = sSingleton
                if (s == null) {
                    s = TaskSender()
                    sSingleton = s
                }
                return s
            }
        }
    }
}

// isTemporaryFailure reports whether a request that failed with httpCode can succeed if it's sent
// again later: a server error, a timeout, or too many requests.
internal fun isTemporaryFailure(httpCode: Int): Boolean {
    // Oscar returns 500 when its database fails, and its proxy returns 502, 503 or 504 while
    // oscar restarts. Oscar's other errors, 400, 401 and 404, are permanent.
    return httpCode >= 500 || httpCode == 408 || httpCode == 429
}
