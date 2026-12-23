package xyz.zood.george
import android.content.Context
import android.util.Log
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReadWriteLock
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.Volatile
object L {
    private const val TAG = "ZoodLoc"
    const val LOG_FILENAME = "logs.txt"

    @Volatile
    private var logStream: FileOutputStream? = null
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val logLock: ReadWriteLock = ReentrantReadWriteLock(false)

    fun i(msg: String) {
        Log.i(TAG, msg)
//        write(msg.toByteArray(Constants.utf8))
    }

    fun d(msg: String) {
        Log.d(TAG, msg)
//        write(msg.toByteArray(Constants.utf8))
    }

    fun w(msg: String) {
        Log.w(TAG, msg)
//        write(msg.toByteArray(Constants.utf8))
    }

    fun w(msg: String, t: Throwable) {
        Log.w(TAG, msg, t)
//        write(msg.toByteArray(Constants.utf8), t)
    }

    fun e(msg: String, t: Throwable) {
        Log.e(TAG, msg, t)
//        write(msg.toByteArray(Constants.utf8), t)
    }

    @Suppress("unused")
    private fun write(msg: ByteArray) {
        val stream = getStream()
        if (stream == null) {
            return
        }
        logLock.writeLock().lock()
        try {
            val time = dateFormat.format(Date())
            stream.write(time.toByteArray(Constants.utf8))
            stream.write(": ".toByteArray(Constants.utf8))
            stream.write(msg)
            stream.write('\n'.code)
        } catch (e: IOException) {
            Log.e(TAG, "unable to write a action to the log file", e)
        } finally {
            logLock.writeLock().unlock()
        }
    }

    @Suppress("unused")
    private fun write(msg: ByteArray, t: Throwable) {
        val stream = getStream()
        if (stream == null) {
            return
        }
        logLock.writeLock().lock()
        try {
            val time = dateFormat.format(Date())
            stream.write(time.toByteArray(Constants.utf8))
            stream.write(": ".toByteArray(Constants.utf8))
            stream.write(msg)
            stream.write('\n'.code)
            val ps = PrintStream(stream)
            t.printStackTrace(ps)
        } catch (e: IOException) {
            Log.e(TAG, "unable to write an action to the log file", e)
        } finally {
            logLock.writeLock().unlock()
        }
    }

    private fun getStream(): FileOutputStream? {
        if (logStream == null) {
            synchronized(L::class.java) {
                try {
                    logStream = App.getApp().openFileOutput(LOG_FILENAME, Context.MODE_APPEND)
                } catch (e: FileNotFoundException) {
                    Log.e(TAG, "unable to open log file", e)
                }
            }
        }
        return logStream
    }

    fun resetLog(context: Context) {
        logLock.writeLock().lock()
        try {
            val stream = getStream()
            if (stream != null) {
                stream.close()
            }
            logStream = context.openFileOutput(LOG_FILENAME, Context.MODE_PRIVATE)
        } catch (ioe: IOException) {
            Log.e(TAG, "error closing or resetting log file", ioe)
        } finally {
            logLock.writeLock().unlock()
        }
    }
}
