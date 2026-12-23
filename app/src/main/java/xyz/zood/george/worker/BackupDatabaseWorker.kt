package xyz.zood.george.worker

import android.content.Context
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import xyz.zood.george.AuthenticationManager
import xyz.zood.george.L
import xyz.zood.george.Prefs
import xyz.zood.george.Sodium
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.database.DB
import java.io.IOException
import java.time.Duration
import java.util.UUID

// BackupDatabaseWorker uploads an encrypted snapshot of the database to the server. Enqueued work
// refers to this class by name, so its name and package must not change.
class BackupDatabaseWorker(context: Context, workerParams: WorkerParameters) : Worker(context, workerParams) {

    override fun doWork(): Result {
        L.i("BackupDB.doWork")
        val ctx = applicationContext
        if (!AuthenticationManager.isLoggedIn(ctx)) {
            return Result.success()
        }

        return uploadSnapshot()
    }

    @WorkerThread
    private fun uploadSnapshot(): Result {
        val ctx = applicationContext
        val snapshot = DB.get().getSnapshot()

        val symmetricKey = Prefs.get(ctx).symmetricKey
        val token = Prefs.get(ctx).accessToken
        if (symmetricKey == null || token.isNullOrEmpty()) {
            return Result.success()
        }

        val snapshotBytes = snapshot.toJson()
        val encData = Sodium.symmetricKeyEncrypt(snapshotBytes, symmetricKey)
        if (encData == null) {
            L.w("\tsnapshot encryption failed")
            return Result.failure()
        }
        try {
            val response = OscarClient.newInstance(token).saveDatabaseBackup(encData).execute()
            if (!response.isSuccessful) {
                val err = OscarError.fromResponse(response)
                L.w("Encrypted db backup failed: $err")
                L.w("\terror from server: $err")
                return Result.failure()
            }
            L.i("BackupDB completed")
            return Result.success()
        } catch (_: IOException) {
            // network error
            L.w("\tsnapshot upload failed")
            return Result.failure()
        }
    }

    companion object {
        @AnyThread
        fun scheduleBackup(ctx: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresCharging(false)
                .setRequiresDeviceIdle(false)
                .build()
            val req = OneTimeWorkRequest.Builder(BackupDatabaseWorker::class.java)
                .setId(UUID.randomUUID())
                .setConstraints(constraints)
                // in case additional db operations will be performed after this request
                .setInitialDelay(Duration.ofSeconds(10))
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }
}
