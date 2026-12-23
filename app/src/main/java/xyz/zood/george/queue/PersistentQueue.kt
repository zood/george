package xyz.zood.george.queue
import android.content.ContentValues
import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.annotation.CheckResult
import androidx.annotation.WorkerThread
import xyz.zood.george.L
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Semaphore

/**
 * PersistentQueue is a FIFO queue persisted in SQLite, which stores items as blobs serialized by
 * converter. Its schema and rows are pinned by PersistenceGoldenTest. A null queueName makes an
 * in-memory queue.
 */
class PersistentQueue<E : Any>(context: Context, queueName: String?, private val converter: Converter<E>) {

    private val helper: QueueHelper

    private val semaphore: Semaphore

    init {
        var name: String? = null
        if (queueName != null) {
            name = "queue_$queueName"
        }
        helper = QueueHelper(context, name)
        // This has to be initialized after helper, because it relies on size(), which needs helper
        semaphore = Semaphore(size(), true)
    }

    @WorkerThread
    @CheckResult
    fun blockingPeek(): E {
        try {
            semaphore.acquire()
        } catch (ie: InterruptedException) {
            throw RuntimeException("Interrupted while acquiring semaphore", ie)
        }
        try {
            val element = getHead(false)
            if (element == null) {
                throw RuntimeException("Mismatch between semaphore permits and actual queue count")
            }
            return element
        } finally {
            semaphore.release()
        }
    }

    @WorkerThread
    fun clear() {
        while (true) {
            if (!semaphore.tryAcquire()) {
                return
            }
            getHead(true)
        }
    }

    private fun deleteRow(itemId: Int) {
        val num = helper.writableDatabase.delete(TASKS_TABLE, "$TASKS_COL_ID=?", arrayOf(itemId.toString()))
        if (num != 1) {
            throw RuntimeException("Deleting the queue item affected $num rows")
        }
    }

    @WorkerThread
    private fun getHead(thenDelete: Boolean): E? {
        val db = helper.writableDatabase
        var itemId = 0
        var colSize = 0
        // read back the row, and data length
        db.query(
            TASKS_TABLE, arrayOf(TASKS_COL_ID, "length($TASKS_COL_DATA)"),
            null, null, null, null, "$TASKS_COL_ID ASC", "1"
        ).use { c ->
            if (c.moveToNext()) {
                itemId = c.getInt(0)
                colSize = c.getInt(1)
            }
        }

        // if there was no row, return null
        if (itemId == 0) {
            return null
        }

        // otherwise, read in the data 768 KB at a time
        var offset = 1
        var bytesRead = 0
        var chunkSize = 768 * 1024 // 768 KB
        val buffer = ByteBuffer.allocate(colSize)
        val template = "SELECT substr(%s, %d, %d) FROM %s WHERE id=%d"
        while (bytesRead < colSize) {
            if (bytesRead + chunkSize > colSize) {
                chunkSize = colSize - bytesRead
            }
            val query = String.format(Locale.US, template, TASKS_COL_DATA, offset, chunkSize, TASKS_TABLE, itemId)
            db.rawQuery(query, null).use { c ->
                if (!c.moveToNext()) {
                    throw RuntimeException("No row found while reading data bytes. Something wrong with your math?")
                }
                buffer.put(c.getBlob(0))
            }
            bytesRead += chunkSize
            offset += chunkSize
        }

        val element = converter.deserialize(buffer.array())
        if (thenDelete) {
            deleteRow(itemId)
        }
        return element
    }

    @WorkerThread
    fun offer(e: E) {
        val cv = ContentValues()
        cv.put(TASKS_COL_DATA, converter.serialize(e))
        try {
            helper.writableDatabase.insertOrThrow(TASKS_TABLE, null, cv)
        } catch (ex: SQLException) {
            L.w("PersistentQueue.offer", ex)
            return
        }
        semaphore.release()
    }

    @WorkerThread
    @CheckResult
    fun peek(): E? {
        if (semaphore.tryAcquire()) {
            try {
                val element = getHead(false)
                if (element == null) {
                    throw RuntimeException("Mismatch between semaphore permits and actual queue count")
                }
                return element
            } finally {
                semaphore.release()
            }
        }
        return null
    }

    @WorkerThread
    fun poll(): E? {
        if (semaphore.tryAcquire()) {
            val element = getHead(true)
            if (element == null) {
                throw RuntimeException("Mismatch between semaphore permits and actual queue count")
            }
            return element
        }
        return null
    }

    @CheckResult
    @WorkerThread
    fun size(): Int {
        var cnt = -1
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TASKS_TABLE", null).use { c ->
            if (c.moveToNext()) {
                cnt = c.getInt(0)
            }
        }
        if (cnt == -1) {
            throw RuntimeException("Error counting queue elements")
        }
        return cnt
    }

    @WorkerThread
    fun take(): E {
        try {
            semaphore.acquire()
        } catch (ie: InterruptedException) {
            throw RuntimeException("Interrupted while acquiring semaphore", ie)
        }
        val element = getHead(true)
        if (element == null) {
            throw RuntimeException("Mismatch between semaphore permits and actual queue count")
        }
        return element
    }

    private class QueueHelper(context: Context, queueName: String?) :
        SQLiteOpenHelper(context, queueName, null, 1) {

        override fun onCreate(db: SQLiteDatabase) {
            val createTasks = ("CREATE TABLE "
                    + TASKS_TABLE + " ("
                    + TASKS_COL_ID + " INTEGER PRIMARY KEY, "
                    + TASKS_COL_DATA + " BLOB)")
            db.execSQL(createTasks)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            L.i("QueueHelper.onUpgrade {oldVersion: $oldVersion, newVersion: $newVersion}")
        }
    }

    interface Converter<E> {
        fun deserialize(bytes: ByteArray): E?
        fun serialize(item: E): ByteArray
    }

    companion object {
        private const val TASKS_TABLE = "tasks"
        private const val TASKS_COL_ID = "id"
        private const val TASKS_COL_DATA = "data"
    }
}
