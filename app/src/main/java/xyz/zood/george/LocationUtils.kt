package xyz.zood.george
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import androidx.work.ListenableWorker
import com.google.common.util.concurrent.SettableFuture
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarError
import xyz.zood.george.api.UserComm
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.database.DB
import xyz.zood.george.service.TimedShareService
import java.io.IOException
import java.util.concurrent.PriorityBlockingQueue

// LocationUtils uploads this device's location to friends' drop boxes and to a running timed
// share, newest first, on its own thread.
object LocationUtils {

    private var lastLocationMessage: UserComm? = null

    // We want the largest timestamp to be at the front/head of the queue.
    private val locationsQueue = PriorityBlockingQueue<Location>(5) { o1, o2 -> o2.time.compareTo(o1.time) }

    @Volatile
    private var future: SettableFuture<ListenableWorker.Result>? = null

    @Volatile
    private var futureTime: Long = 0

    init {
        val thread = HandlerThread("LocationUploader")
        thread.start()
        val handler = Handler(thread.looper)
        handler.post { run() }
        // the thread should never quit, because the run() method never exits
        thread.quitSafely()
    }

    fun getBestProvider(lm: LocationManager): String? {
        val providers = lm.getProviders(true)
        if (providers.isEmpty()) {
            return null
        }
        if (providers.contains("fused")) { // the constant wasn't introduced until SDK 31
            return "fused"
        }
        if (providers.contains(LocationManager.GPS_PROVIDER)) {
            return LocationManager.GPS_PROVIDER
        }
        if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
            return LocationManager.NETWORK_PROVIDER
        }
        return providers[0]
    }

    fun isValidLocation(l: Location): Boolean {
        // Apparently lat and/or lng can be infinite: https://github.com/zood/george/issues/119
        return !(l.latitude.isInfinite() || l.longitude.isInfinite())
    }

    @WorkerThread
    private fun run() {
        while (true) {
            val loc: Location = try {
                locationsQueue.take()
            } catch (ex: InterruptedException) {
                // should never happen
                L.w("LocationUtils.run interrupted", ex)
                continue
            }

            val last = lastLocationMessage
            if (last != null && loc.time <= last.time) {
                L.i("LUtils.run - caught a dupe/old")
                continue
            }

            val ctx = App.getApp()
            val prefs = Prefs.get(ctx)
            val token = prefs.accessToken
            val keyPair = prefs.keyPair
            if (token == null || keyPair == null) {
                L.i("LUtils.run: token or keypair was null, so skipping upload")
                continue
            }

            val batteryState = Battery.getState(ctx)
            val locMsg = UserComm.newLocationInfo(loc, prefs.currentMovement, batteryState.level, batteryState.isCharging)
            val msgBytes = locMsg.toJSON()

            // share to our friends
            val friends = DB.get().getFriendsToShareWith()
            val pkgs = HashMap<String, EncryptedData>(friends.size)
            for (f in friends) {
                // A FriendRecord without its UserRecord is a programming error.
                val user = f.user!!
                val encMsg = Sodium.publicKeyEncrypt(msgBytes, user.publicKey, keyPair.secretKey)
                if (encMsg == null) {
                    L.w("LUtils.run encryption failed for " + user.username)
                    continue
                }
                pkgs[Hex.toHexString(f.sendingBoxId)] = encMsg
            }

            val ls = DB.get().getLimitedShare()
            if (ls != null) {
                if (TimedShareService.IsRunning) {
                    val encMsg = Sodium.publicKeyEncrypt(msgBytes, ls.publicKey, keyPair.secretKey)
                    if (encMsg != null) {
                        pkgs[Hex.toHexString(ls.sendingBoxId)] = encMsg
                    } else {
                        L.w("LUtils.run: limited share encryption failed")
                    }
                } else {
                    L.i("LUtils.run: oops. the limited share isn't running. we'll delete it.")
                    DB.get().deleteLimitedShares()
                }
            }

            lastLocationMessage = locMsg // doesn't matter if we succeed or not
            if (pkgs.isNotEmpty()) {
                val api = OscarClient.newInstance(token)
                try {
                    val response = api.dropMultiplePackages(pkgs).execute()
                    if (response.isSuccessful) {
                        prefs.lastLocationUpdateTime = loc.time
                        // check if there is a future to set
                        val f = future
                        // If there is a future and it's time is less than the time of the message
                        // we just sent, report success.
                        if (f != null && loc.time >= futureTime) {
                            f.set(ListenableWorker.Result.success())
                            future = null
                        }
                    } else {
                        val err = OscarError.fromResponse(response)
                        L.w("LUtils.run error dropping packages - $err")
                        if (err != null && err.code == OscarError.ERROR_INVALID_ACCESS_TOKEN) {
                            if (AuthenticationManager.isLoggedIn(ctx)) {
                                AuthenticationManager.get().logOut(ctx, null)
                            }
                        }
                    }
                } catch (ex: IOException) {
                    L.w("LUtils.run - Failed to upload location because " + ex.localizedMessage)
                }
            }

            // now remove any older locations that have piled up
            locationsQueue.removeIf { it.time <= locMsg.time }
        }
    }

    @AnyThread
    fun upload(location: Location) {
        if (!isValidLocation(location)) {
            return
        }
        locationsQueue.add(location)
    }

    @AnyThread
    fun uploadFuture(location: Location, future: SettableFuture<ListenableWorker.Result>) {
        if (!isValidLocation(location)) {
            future.set(ListenableWorker.Result.success())
            return
        }
        this.future = future
        futureTime = location.time
        locationsQueue.add(location)
    }
}
