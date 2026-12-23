package xyz.zood.george

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.UserComm
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.UserRecord
import xyz.zood.george.worker.BackupDatabaseWorker
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.LinkedList
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object AvatarManager {
    private const val AVATAR_DIR = "avatars"
    const val MY_AVATAR = "me"

    private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()

    /**
     * cache holds the avatars decoded by loadAvatar, keyed by name and size. Avatars rarely
     * change, so any change clears the whole cache. It holds at most 50 bitmaps of 200px or less,
     * under 8 MB in all. LruCache is safe for concurrent use.
     */
    private val cache = LruCache<String, Bitmap>(50)

    //region Listener management

    @AnyThread
    fun addListener(listener: Listener) {
        listeners.add(WeakReference(listener))
    }

    @AnyThread
    private fun notifyListeners(username: String?) {
        // Copy the items into another list, so we don't block any add/remove operations while
        // notifying listeners.
        val copy = LinkedList(listeners)
        App.runOnUiThread {
            for (ref in copy) {
                val l = ref.get()
                if (l != null) {
                    l.onAvatarUpdated(username)
                }
            }
        }
    }

    @AnyThread
    fun removeListener(listener: Listener) {
        var i = 0
        while (i < listeners.size) {
            val l = listeners[i].get()
            if (l == null || l === listener) {
                listeners.removeAt(i)
                continue
            }
            i++
        }
    }

    //endregion

    @WorkerThread
    fun deleteAll(ctx: Context) {
        cache.evictAll()
        val avatarsDir = File(ctx.filesDir, AVATAR_DIR)
        val avatars = avatarsDir.listFiles()
        if (avatars == null) {
            return
        }
        for (a in avatars) {
            a.delete()
        }
    }

    /**
     * loadAvatar returns the avatar of name, a username or MY_AVATAR, decoded at sizePx by sizePx,
     * or null if there is none. The bitmap is a software bitmap, so it can be drawn on a software
     * Canvas.
     */
    @WorkerThread
    fun loadAvatar(ctx: Context, name: String, sizePx: Int): Bitmap? {
        val key = name.lowercase(Locale.US) + "/" + sizePx
        val cached = cache.get(key)
        if (cached != null) {
            return cached
        }

        val file = getAvatar(ctx, name)
        if (!file.exists()) {
            return null
        }
        val bitmap: Bitmap
        try {
            // An avatar can be a multi-megapixel photo. Decoding it at the target size keeps the
            // full-size image out of memory.
            val source = ImageDecoder.createSource(file)
            bitmap = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.setTargetSize(sizePx, sizePx)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (ex: IOException) {
            L.w("AvatarManager.loadAvatar $name", ex)
            return null
        }
        cache.put(key, bitmap)
        return bitmap
    }

    @CheckResult
    @AnyThread
    fun getAvatar(ctx: Context, username: String): File {
        val avatarsDir = File(ctx.filesDir, AVATAR_DIR)
        return File(avatarsDir, username.lowercase(Locale.US) + ".jpg")
    }

    @CheckResult
    @AnyThread
    fun getMyAvatar(ctx: Context): File {
        return getAvatar(ctx, MY_AVATAR)
    }

    @WorkerThread
    @CheckResult
    @Throws(IOException::class)
    fun saveAvatar(ctx: Context, username: String, imgData: ByteArray): Boolean {
        L.i("AvatarManager.saveAvatar for $username")
        val name = username.lowercase(Locale.US)
        val avatarsDir = File(ctx.filesDir, AVATAR_DIR)
        if (!avatarsDir.exists()) {
            val success = avatarsDir.mkdir()
            if (!success) {
                L.w("Unable to create the avatars directory")
                return false
            }
        }

        // make sure this avatar can be decoded
        if (BitmapFactory.decodeByteArray(imgData, 0, imgData.size) == null) {
            L.w("Unable to decode bitmap from $name")
            return false
        }

        val imgFile = File(avatarsDir, "$name.jpg")
        val fos: FileOutputStream
        try {
            fos = FileOutputStream(imgFile)
        } catch (ex: FileNotFoundException) {
            L.w("opening user avatar file", ex)
            return false
        }
        fos.write(imgData)
        fos.close()

        cache.evictAll()
        notifyListeners(name)
        return true
    }

    @WorkerThread
    @CheckResult
    @Throws(IOException::class)
    fun setMyAvatar(ctx: Context, img: Bitmap): Boolean {
        val avatarsDir = File(ctx.filesDir, AVATAR_DIR)
        if (!avatarsDir.exists()) {
            val success = avatarsDir.mkdir()
            if (!success) {
                L.w("Unable to create the avatars directory to save personal avatar")
                return false
            }
        }

        val imgFile = File(avatarsDir, "$MY_AVATAR.jpg")
        val fos: FileOutputStream
        try {
            fos = FileOutputStream(imgFile)
        } catch (ex: FileNotFoundException) {
            L.w("opening my avatar file", ex)
            return false
        }
        val success = img.compress(Bitmap.CompressFormat.JPEG, 80, fos)
        if (!success) {
            L.w("Failed to compress avatar avatar to file")
            return false
        }
        fos.flush()
        fos.close()

        cache.evictAll()
        notifyListeners(null)
        App.runInBackground {
            try {
                val friends = DB.get().getFriendsToShareWith()
                val users = LinkedList<UserRecord>()
                for (f in friends) {
                    // A FriendRecord without its UserRecord is a programming error.
                    users.add(f.user!!)
                }
                sendAvatarToUsers(ctx, users)
                BackupDatabaseWorker.scheduleBackup(ctx)
            } catch (ex: IOException) {
                L.w("sendAvatarToUsers", ex)
            }
        }
        return true
    }

    @WorkerThread
    @Throws(IOException::class)
    fun sendAvatarToUser(ctx: Context, user: UserRecord) {
        val users = ArrayList<UserRecord>()
        users.add(user)
        sendAvatarToUsers(ctx, users)
    }

    @WorkerThread
    @Throws(IOException::class)
    private fun sendAvatarToUsers(ctx: Context, users: List<UserRecord>) {
        val prefs = Prefs.get(ctx)
        val token = prefs.accessToken
        val keyPair = prefs.keyPair
        if (token == null || keyPair == null) {
            L.i("AvatarManager.sendAvatarToUsers missing token or keypair")
            return
        }
        sendAvatarToUsers(ctx, users, keyPair, token)
    }

    @Throws(IOException::class)
    fun sendAvatarToUsers(ctx: Context, users: List<UserRecord>, keyPair: KeyPair, accessToken: String) {
        val sb = StringBuilder("sendAvatarToUsers: ")
        for (u in users) {
            sb.append(u.username)
            sb.append(",")
        }
        L.i(sb.toString())

        val avatarFile = getMyAvatar(ctx)
        if (!avatarFile.exists()) {
            return
        }
        val buffer = ByteArray(avatarFile.length().toInt())
        var read = 0
        FileInputStream(avatarFile).use { fis ->
            read = fis.read(buffer)
        }
        if (read < avatarFile.length()) {
            L.w("Did not read entire avatar")
            return
        }

        val comm = UserComm.newAvatarUpdate(buffer)
        for (u in users) {
            val errMsg = OscarClient.queueSendMessage(
                OscarClient.getQueue(ctx), u, keyPair, accessToken, comm.toJSON(), false, false
            )
            if (errMsg != null) {
                L.w(errMsg)
            }
        }
    }

    fun interface Listener {
        @UiThread
        fun onAvatarUpdated(username: String?)
    }
}
