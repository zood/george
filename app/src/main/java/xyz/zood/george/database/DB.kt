package xyz.zood.george.database
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.LongSparseArray
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.Size
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import xyz.zood.george.App
import xyz.zood.george.AvatarManager
import xyz.zood.george.CloudLogger
import xyz.zood.george.Constants
import xyz.zood.george.Hex
import xyz.zood.george.L
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

// DB is the local database. Its schema and row encoding are pinned by PersistenceGoldenTest,
// because users' existing databases must keep working after an upgrade.
class DB @WorkerThread private constructor() {

    class DBException : Exception {
        internal constructor(msg: String) : super(msg)
        internal constructor(msg: String, t: Throwable) : super(msg, t)
    }

    private var dbHelper: DBHelper? = null
    private val helper: DBHelper
        get() {
            val h = dbHelper
            if (h == null) {
                throw RuntimeException("You have to call DB.init before using the DB")
            }
            return h
        }

    private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()

    @WorkerThread
    @Throws(DBException::class)
    private fun addFriend(
        userId: Long,
        @Size(Constants.DROP_BOX_ID_LENGTH.toLong()) sendingBoxId: ByteArray?,
        @Size(Constants.DROP_BOX_ID_LENGTH.toLong()) receivingBoxId: ByteArray?,
    ) {
        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.put(FRIENDS_COL_USER_ID, userId)
        cv.put(FRIENDS_COL_SENDING_BOX_ID, sendingBoxId)
        cv.put(FRIENDS_COL_RECEIVING_BOX_ID, receivingBoxId)
        val result = try {
            db.insertOrThrow(FRIENDS_TABLE, null, cv)
        } catch (ex: SQLException) {
            throw DBException("Error creating friend $userId", ex)
        }
        if (result == -1L) {
            throw DBException("Unknown database error while adding friend (-1)")
        }
    }

    @WorkerThread
    @Throws(DBException::class)
    fun addLimitedShare(
        @Size(Constants.PUBLIC_KEY_LENGTH.toLong()) publicKey: ByteArray,
        @Size(Constants.DROP_BOX_ID_LENGTH.toLong()) sendingBoxId: ByteArray,
    ) {
        // to make sure we always have just one at a time, wipe the database before proceeding
        deleteLimitedShares()

        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.put(LIMITED_SHARES_COL_PUBLIC_KEY, publicKey)
        cv.put(LIMITED_SHARES_COL_SENDING_BOX_ID, sendingBoxId)
        val result = try {
            db.insertOrThrow(LIMITED_SHARES_TABLE, null, cv)
        } catch (ex: SQLException) {
            throw DBException(
                "Error adding limited share {pubKey:${Hex.toHexString(publicKey)}, " +
                        "sendingBoxId:${Hex.toHexString(sendingBoxId)}}", ex
            )
        }
        if (result == -1L) {
            throw DBException("Unknown database error adding limited share (-1)")
        }

        // NOTE: We don't bother scheduling a backup here because this data is (purposely) not
        // included in a snapshot.
    }

    @WorkerThread
    @Throws(DBException::class)
    fun addUser(
        @Size(Constants.USER_ID_LENGTH.toLong()) userId: ByteArray,
        username: String,
        @Size(Constants.PUBLIC_KEY_LENGTH.toLong()) publicKey: ByteArray,
    ): UserRecord {
        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.put(USERS_COL_USER_ID, userId)
        cv.put(USERS_COL_USERNAME, username)
        cv.put(USERS_COL_PUBLIC_KEY, publicKey)
        val result = try {
            db.insertOrThrow(USERS_TABLE, null, cv)
        } catch (ex: SQLException) {
            throw DBException("Error inserting user $username", ex)
        }

        val user = UserRecord()
        user.id = result
        user.userId = userId
        user.username = username
        user.publicKey = publicKey
        return user
    }

    @WorkerThread
    fun deleteLimitedShares() {
        helper.writableDatabase.delete(LIMITED_SHARES_TABLE, null, null)
    }

    @WorkerThread
    fun deleteAllData() {
        val db = helper.writableDatabase
        db.delete(FRIENDS_TABLE, null, null)
        db.delete(LOCATIONS_TABLE, null, null)
        db.delete(USERS_TABLE, null, null)
        db.delete(LIMITED_SHARES_TABLE, null, null)
    }

    @WorkerThread
    fun getFriendById(friendId: Long): FriendRecord? {
        var friend: FriendRecord? = null
        val db = helper.readableDatabase
        val selection = "$FRIENDS_COL_ID=?"
        val selectionArgs = arrayOf(friendId.toString())
        db.query(FRIENDS_TABLE, FRIENDS_COLUMNS, selection, selectionArgs, null, null, null).use { c ->
            if (c.moveToNext()) {
                val f = readFriend(c)
                f.user = getUser(f.userId)
                friend = f
            }
        }
        return friend
    }

    @WorkerThread
    @CheckResult
    fun getFriendByReceivingBoxId(@Size(Constants.DROP_BOX_ID_LENGTH.toLong()) boxId: ByteArray): FriendRecord? =
        getFriendMatchingBlob(boxId, FRIENDS_COL_RECEIVING_BOX_ID)

    @WorkerThread
    @CheckResult
    fun getFriendByUserId(userId: Long): FriendRecord? {
        var friend: FriendRecord? = null
        val db = helper.readableDatabase
        val selection = "$FRIENDS_COL_USER_ID=?"
        val args = arrayOf(userId.toString())
        db.query(FRIENDS_TABLE, FRIENDS_COLUMNS, selection, args, null, null, null).use { c ->
            if (c.moveToNext()) {
                val f = readFriend(c)
                f.user = getUser(userId)
                friend = f
            }
        }
        return friend
    }

    @CheckResult
    fun getFriendLocation(friendRecordId: Long): FriendLocation? {
        var fl: FriendLocation? = null
        val db = helper.readableDatabase
        val selection = "$LOCATIONS_COL_FRIEND_ID=?"
        val selectionArgs = arrayOf(friendRecordId.toString())
        db.query(LOCATIONS_TABLE, LOCATIONS_COLUMNS, selection, selectionArgs, null, null, null).use { c ->
            if (c.moveToNext()) {
                val lat = c.getDouble(c.getColumnIndexOrThrow(LOCATIONS_COL_LATITUDE))
                val lng = c.getDouble(c.getColumnIndexOrThrow(LOCATIONS_COL_LONGITUDE))
                val time = c.getLong(c.getColumnIndexOrThrow(LOCATIONS_COL_TIME))

                val accColIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_ACCURACY)
                val acc: Float? = if (c.isNull(accColIdx)) null else c.getFloat(accColIdx)

                val speedColIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_SPEED)
                val speed: Float? = if (c.isNull(speedColIdx)) null else c.getFloat(speedColIdx)

                val bearingColIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_BEARING)
                val bearing: Float? = if (c.isNull(bearingColIdx)) null else c.getFloat(bearingColIdx)

                val movementsColIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_MOVEMENT)
                val movement = MovementType.get(c.getString(movementsColIdx))

                val batteryLevelIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_BATTERY_LEVEL)
                val batteryLevel: Int? = if (c.isNull(batteryLevelIdx)) null else c.getInt(batteryLevelIdx)

                val batteryChargingIdx = c.getColumnIndexOrThrow(LOCATIONS_COL_BATTERY_CHARGING)
                val batteryCharging: Boolean? =
                    if (c.isNull(batteryChargingIdx)) null else c.getInt(batteryChargingIdx) > 0

                fl = FriendLocation(friendRecordId, lat, lng, time, acc, speed, bearing, movement, batteryLevel, batteryCharging)
            }
        }
        return fl
    }

    @WorkerThread
    @CheckResult
    private fun getFriendMatchingBlob(blob: ByteArray, matchingColumn: String): FriendRecord? {
        val sql = "SELECT " + columnList(FRIENDS_COLUMNS) + " FROM $FRIENDS_TABLE WHERE $matchingColumn=?"
        val factory = SQLiteDatabase.CursorFactory { _, driver, editTable, query ->
            query.bindBlob(1, blob)
            SQLiteCursor(driver, editTable, query)
        }
        var fr: FriendRecord? = null
        val db = helper.readableDatabase
        db.rawQueryWithFactory(factory, sql, null, FRIENDS_TABLE).use { c ->
            if (c.moveToNext()) {
                val f = readFriend(c)
                // obtain the UserRecord for this friend
                f.user = getUser(f.userId)
                fr = f
            }
        }
        return fr
    }

    @WorkerThread
    @CheckResult
    fun getFriends(): ArrayList<FriendRecord> {
        val records = ArrayList<FriendRecord>()
        val db = helper.readableDatabase
        db.query(FRIENDS_TABLE, FRIENDS_COLUMNS, null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                val fr = readFriend(cursor)
                fr.user = getUser(fr.userId)
                records.add(fr)
            }
        }
        return records
    }

    @WorkerThread
    @CheckResult
    fun getFriendsToShareWith(): ArrayList<FriendRecord> {
        val records = ArrayList<FriendRecord>()
        val db = helper.readableDatabase
        val selection = "$FRIENDS_COL_SENDING_BOX_ID IS NOT NULL"
        db.query(FRIENDS_TABLE, FRIENDS_COLUMNS, selection, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                val fr = readFriend(cursor)
                fr.user = getUser(fr.userId)
                records.add(fr)
            }
        }
        return records
    }

    @WorkerThread
    @CheckResult
    fun getLimitedShare(): LimitedShare? {
        val db = helper.readableDatabase
        db.query(LIMITED_SHARES_TABLE, LIMITED_SHARES_COLUMNS, null, null, null, null, null).use { c ->
            if (c.moveToNext()) {
                return readLimitedShare(c)
            }
        }
        return null
    }

    @WorkerThread
    @CheckResult
    fun getSchemaVersion(): Int = helper.readableDatabase.version

    @WorkerThread
    @CheckResult
    fun getSnapshot(): Snapshot {
        val snapshot = Snapshot()
        val db = helper.readableDatabase
        db.beginTransaction()
        try {
            val localToGlobalId = LongSparseArray<ByteArray>()
            db.query(USERS_TABLE, USERS_COLUMNS, null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val userRecord = readUser(c)
                    val u = Snapshot.User()
                    localToGlobalId.put(userRecord.id, userRecord.userId)
                    u.userId = userRecord.userId
                    u.publicKey = userRecord.publicKey
                    u.username = userRecord.username
                    snapshot.users.add(u)
                }
            }
            db.query(FRIENDS_TABLE, FRIENDS_COLUMNS, null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val friendRecord = readFriend(c)
                    val f = Snapshot.Friend()
                    val user = getUser(friendRecord.userId)
                    friendRecord.user = user
                    if (user == null) {
                        CloudLogger.log("unable to find a user record for a friend")
                        continue
                    }
                    f.userId = user.userId
                    f.sendingBoxId = friendRecord.sendingBoxId
                    f.receivingBoxId = friendRecord.receivingBoxId
                    snapshot.friends.add(f)
                }
            }

            snapshot.schemaVersion = db.version
            snapshot.timestamp = System.currentTimeMillis()

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val avatar: File = AvatarManager.getMyAvatar(App.getApp())
        try {
            val buffer: ByteArray
            val read: Int
            FileInputStream(avatar).use { fis ->
                buffer = ByteArray(avatar.length().toInt())
                read = fis.read(buffer)
            }
            if (read.toLong() == avatar.length()) {
                snapshot.avatar = buffer
            }
        } catch (_: FileNotFoundException) {
            L.w("No avatar found")
        } catch (ioe: IOException) {
            L.w("Unable to read avatar data", ioe)
        }

        return snapshot
    }

    @WorkerThread
    @CheckResult
    fun getUser(id: ByteArray): UserRecord? {
        val sql = "SELECT " + columnList(USERS_COLUMNS) + " FROM $USERS_TABLE WHERE $USERS_COL_USER_ID=?"
        val factory = SQLiteDatabase.CursorFactory { _, driver, editTable, query ->
            query.bindBlob(1, id)
            SQLiteCursor(driver, editTable, query)
        }
        var ur: UserRecord? = null
        val db = helper.readableDatabase
        db.rawQueryWithFactory(factory, sql, null, USERS_TABLE).use { c ->
            if (c.moveToNext()) {
                ur = readUser(c)
            }
        }
        return ur
    }

    @WorkerThread
    @CheckResult
    fun getUser(username: String): UserRecord? {
        var ur: UserRecord? = null
        val db = helper.readableDatabase
        val selection = "$USERS_COL_USERNAME=?"
        val args = arrayOf(username.lowercase(Locale.US))
        db.query(USERS_TABLE, USERS_COLUMNS, selection, args, null, null, null).use { c ->
            if (c.moveToNext()) {
                ur = readUser(c)
            }
        }
        return ur
    }

    @WorkerThread
    @CheckResult
    fun getUser(id: Long): UserRecord? {
        var ur: UserRecord? = null
        val db = helper.readableDatabase
        val selection = "$USERS_COL_ID=?"
        val args = arrayOf(id.toString())
        db.query(USERS_TABLE, USERS_COLUMNS, selection, args, null, null, null).use { c ->
            if (c.moveToNext()) {
                ur = readUser(c)
            }
        }
        return ur
    }

    @WorkerThread
    @Throws(DBException::class)
    fun removeFriend(friend: FriendRecord) {
        val db = helper.writableDatabase
        // A FriendRecord without its UserRecord is a programming error.
        val user = friend.user!!
        val result = try {
            db.delete(FRIENDS_TABLE, "$FRIENDS_COL_USER_ID=?", arrayOf(user.id.toString()))
        } catch (ex: SQLException) {
            val msg = String.format(Locale.US, "Error removing friend %d (%s)", friend.id, user.username)
            throw DBException(msg, ex)
        }

        if (result != 1) {
            val msg = String.format(
                Locale.US,
                "%d rows affected when attempting to remove 1 friend. Id: %d, Username: %s",
                result, friend.id, user.username
            )
            throw DBException(msg)
        }

        notifyFriendRemoved(friend.id)
    }

    @WorkerThread
    @Throws(DBException::class)
    fun restoreDatabase(ctx: Context, snapshot: Snapshot) {
        val db = helper.writableDatabase
        if (snapshot.schemaVersion > db.version) {
            throw DBException("Snapshot is from a newer database format")
        }

        try {
            db.beginTransaction()
            deleteAllData()

            for (u in snapshot.users) {
                val userId = u.userId
                val username = u.username
                val publicKey = u.publicKey
                if (userId == null || username == null || publicKey == null) {
                    throw DBException("Error inserting user $username: incomplete user in snapshot")
                }
                addUser(userId, username, publicKey)
            }
            for (f in snapshot.friends) {
                val friendUserId = f.userId
                if (friendUserId == null) {
                    throw DBException("Found friend without corresponding user")
                }
                val user = getUser(friendUserId)
                if (user == null) {
                    throw DBException("Found friend without corresponding user")
                }
                addFriend(user.id, f.sendingBoxId, f.receivingBoxId)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val avatar = snapshot.avatar
        if (avatar != null && avatar.isNotEmpty()) {
            try {
                // We can use this method, because we don't need to notify our friends about an avatar change
                val success = AvatarManager.saveAvatar(ctx, AvatarManager.MY_AVATAR, avatar)
                if (!success) {
                    L.w("Failed to restore avatar from backup")
                }
            } catch (ioe: IOException) {
                L.w("Failed to restore avatar to disk", ioe)
            }
        }
    }

    @WorkerThread
    @Throws(DBException::class)
    fun setFriendLocation(
        friendId: Long,
        lat: Double,
        lng: Double,
        time: Long,
        accuracy: Float?,
        speed: Float?,
        bearing: Float?,
        movement: String?,
        batteryLevel: Int?,
        batteryCharging: Boolean?,
    ) {
        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.put(LOCATIONS_COL_FRIEND_ID, friendId)
        cv.put(LOCATIONS_COL_LATITUDE, lat)
        cv.put(LOCATIONS_COL_LONGITUDE, lng)
        cv.put(LOCATIONS_COL_TIME, time)
        if (accuracy != null) {
            cv.put(LOCATIONS_COL_ACCURACY, accuracy)
        }
        if (speed != null) {
            cv.put(LOCATIONS_COL_SPEED, speed)
        }
        if (bearing != null) {
            cv.put(LOCATIONS_COL_BEARING, bearing)
        }
        if (movement != null && movement != MovementType.Unknown.`val`) {
            cv.put(LOCATIONS_COL_MOVEMENT, movement)
        }
        if (batteryLevel != null) {
            cv.put(LOCATIONS_COL_BATTERY_LEVEL, batteryLevel)
        }
        if (batteryCharging != null) {
            // ContentValues.put(String, Boolean) stores 1/0
            cv.put(LOCATIONS_COL_BATTERY_CHARGING, batteryCharging)
        }
        val result = db.replace(LOCATIONS_TABLE, null, cv)
        if (result == -1L) {
            throw DBException("Error occurred while setting friend location")
        }

        notifyFriendLocationUpdated(
            FriendLocation(
                friendId, lat, lng, time, accuracy, speed, bearing,
                MovementType.get(movement), batteryLevel, batteryCharging
            )
        )
    }

    @WorkerThread
    @Throws(DBException::class)
    fun sharingGrantedBy(user: UserRecord, @Size(Constants.DROP_BOX_ID_LENGTH.toLong()) boxId: ByteArray) {
        val friend = getFriendByUserId(user.id)
        if (friend == null) {
            // add a friend record including the drop box id
            addFriend(user.id, null, boxId)
        } else {
            // add the drop box id to the existing friend record
            val db = helper.writableDatabase
            val cv = ContentValues()
            cv.put(FRIENDS_COL_RECEIVING_BOX_ID, boxId)
            val selection = "$FRIENDS_COL_USER_ID=?"
            val args = arrayOf(user.id.toString())
            val result = db.update(FRIENDS_TABLE, cv, selection, args).toLong()
            if (result != 1L) {
                throw DBException("Num affected rows was $result for username '${user.username}'")
            }
        }

        notifySharingGranted(user.id)
    }

    @WorkerThread
    fun sharingRevokedBy(user: UserRecord) {
        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.putNull(FRIENDS_COL_RECEIVING_BOX_ID)
        val whereClause = "$FRIENDS_COL_USER_ID=?"
        val args = arrayOf(user.id.toString())
        db.update(FRIENDS_TABLE, cv, whereClause, args)

        notifySharingRevoked(user.id)
    }

    @WorkerThread
    @Throws(DBException::class)
    fun startSharingWith(user: UserRecord, sendingBoxId: ByteArray) {
        val fr = getFriendByUserId(user.id)
        if (fr == null) {
            addFriend(user.id, sendingBoxId, null)
        } else {
            // if we already have a friend record, just add the sending box id
            val db = helper.writableDatabase
            val cv = ContentValues()
            cv.put(FRIENDS_COL_SENDING_BOX_ID, sendingBoxId)
            val selection = "$FRIENDS_COL_USER_ID=?"
            val args = arrayOf(user.id.toString())
            val result = db.update(FRIENDS_TABLE, cv, selection, args).toLong()
            if (result != 1L) {
                throw DBException("Num affected rows was $result for username '${user.username}'")
            }
        }

        notifyStartedSharingWithUser(user.id)
    }

    @WorkerThread
    @Throws(DBException::class)
    fun stopSharingWith(user: UserRecord) {
        val db = helper.writableDatabase
        val cv = ContentValues()
        cv.putNull(FRIENDS_COL_SENDING_BOX_ID)
        val whereClause = "$FRIENDS_COL_USER_ID=?"
        val args = arrayOf(user.id.toString())
        val result = db.update(FRIENDS_TABLE, cv, whereClause, args).toLong()
        if (result != 1L) {
            throw DBException("Num affected rows was $result for username '${user.username}'")
        }

        notifyStoppedSharingWithUser(user.id)
    }

    private class DBHelper(context: Context, dbName: String?) : SQLiteOpenHelper(context, dbName, null, 1) {

        override fun onCreate(db: SQLiteDatabase) {
            // The CREATE TABLE text is stored in users' databases and pinned by PersistenceGoldenTest.
            val createFriends = ("CREATE TABLE "
                    + FRIENDS_TABLE + " ("
                    + FRIENDS_COL_ID + " INTEGER PRIMARY KEY, "
                    + FRIENDS_COL_USER_ID + " INTEGER UNIQUE NOT NULL, "
                    + FRIENDS_COL_SENDING_BOX_ID + " BLOB, "
                    + FRIENDS_COL_RECEIVING_BOX_ID + " BLOB)")
            db.execSQL(createFriends)

            val createLocations = ("CREATE TABLE "
                    + LOCATIONS_TABLE + " ("
                    + LOCATIONS_COL_FRIEND_ID + " INTEGER PRIMARY KEY, "
                    + LOCATIONS_COL_LATITUDE + " REAL NOT NULL, "
                    + LOCATIONS_COL_LONGITUDE + " REAL NOT NULL, "
                    + LOCATIONS_COL_TIME + " INTEGER NOT NULL, "
                    + LOCATIONS_COL_ACCURACY + " REAL, "
                    + LOCATIONS_COL_SPEED + " REAL, "
                    + LOCATIONS_COL_BEARING + " REAL, "
                    + LOCATIONS_COL_MOVEMENT + " TEXT, "
                    + LOCATIONS_COL_BATTERY_LEVEL + " INTEGER, "
                    + LOCATIONS_COL_BATTERY_CHARGING + " INTEGER)")
            db.execSQL(createLocations)

            val createUsers = ("CREATE TABLE "
                    + USERS_TABLE + " ("
                    + USERS_COL_ID + " INTEGER PRIMARY KEY, "
                    + USERS_COL_USER_ID + " BLOB UNIQUE NOT NULL, "
                    + USERS_COL_USERNAME + " TEXT NOT NULL, "
                    + USERS_COL_PUBLIC_KEY + " BLOB NOT NULL)")
            db.execSQL(createUsers)

            val createLimitedShares = ("CREATE TABLE "
                    + LIMITED_SHARES_TABLE + " ("
                    + LIMITED_SHARES_COL_ID + " INTEGER PRIMARY KEY, "
                    + LIMITED_SHARES_COL_PUBLIC_KEY + " BLOB NOT NULL, "
                    + LIMITED_SHARES_COL_SENDING_BOX_ID + " BLOB NOT NULL)")
            db.execSQL(createLimitedShares)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            L.i("onUpgrade - old: $oldVersion, new: $newVersion")
        }
    }

    //region Listener management

    interface Listener {
        @UiThread
        fun onFriendLocationUpdated(loc: FriendLocation) {}

        @UiThread
        fun onFriendRemoved(friendId: Long) {}

        @WorkerThread
        fun onLocationSharingGranted(userId: Long) {}

        @WorkerThread
        fun onLocationSharingRevoked(userId: Long) {}

        @WorkerThread
        fun onStartedSharingWithUser(userId: Long) {}

        @WorkerThread
        fun onStoppedSharingWithUser(userId: Long) {}
    }

    @AnyThread
    fun addListener(listener: Listener) {
        listeners.add(WeakReference(listener))
    }

    @AnyThread
    private fun notifyFriendLocationUpdated(location: FriendLocation) {
        App.runOnUiThread {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onFriendLocationUpdated(location)
                }
            }
        }
    }

    @AnyThread
    private fun notifyStartedSharingWithUser(userId: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onStartedSharingWithUser(userId)
                }
            }
        }
    }

    @AnyThread
    private fun notifyStoppedSharingWithUser(userId: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onStoppedSharingWithUser(userId)
                }
            }
        }
    }

    @AnyThread
    private fun notifyFriendRemoved(friendId: Long) {
        App.runOnUiThread {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onFriendRemoved(friendId)
                }
            }
        }
    }

    @AnyThread
    private fun notifySharingGranted(userId: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onLocationSharingGranted(userId)
                }
            }
        }
    }

    @AnyThread
    private fun notifySharingRevoked(userId: Long) {
        App.runInBackground {
            for (ref in listeners) {
                val l = ref.get()
                if (l != null) {
                    l.onLocationSharingRevoked(userId)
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

    companion object {
        private const val FRIENDS_TABLE = "friends"
        private const val FRIENDS_COL_ID = "id"
        private const val FRIENDS_COL_USER_ID = "user_id"
        private const val FRIENDS_COL_SENDING_BOX_ID = "sending_box_id"
        private const val FRIENDS_COL_RECEIVING_BOX_ID = "receiving_box_id"
        private val FRIENDS_COLUMNS = arrayOf(
            FRIENDS_COL_ID,
            FRIENDS_COL_USER_ID,
            FRIENDS_COL_SENDING_BOX_ID,
            FRIENDS_COL_RECEIVING_BOX_ID,
        )

        private const val LIMITED_SHARES_TABLE = "limited_shares"
        private const val LIMITED_SHARES_COL_ID = "id"
        private const val LIMITED_SHARES_COL_SENDING_BOX_ID = "sending_box_id"
        private const val LIMITED_SHARES_COL_PUBLIC_KEY = "public_key"
        private val LIMITED_SHARES_COLUMNS = arrayOf(
            LIMITED_SHARES_COL_ID,
            LIMITED_SHARES_COL_SENDING_BOX_ID,
            LIMITED_SHARES_COL_PUBLIC_KEY,
        )

        private const val LOCATIONS_TABLE = "locations"
        private const val LOCATIONS_COL_FRIEND_ID = "friend_id"
        private const val LOCATIONS_COL_LATITUDE = "latitude"
        private const val LOCATIONS_COL_LONGITUDE = "longitude"
        private const val LOCATIONS_COL_TIME = "time"
        private const val LOCATIONS_COL_ACCURACY = "accuracy"
        private const val LOCATIONS_COL_SPEED = "speed"
        private const val LOCATIONS_COL_BEARING = "bearing"
        private const val LOCATIONS_COL_MOVEMENT = "movement"
        private const val LOCATIONS_COL_BATTERY_LEVEL = "battery_level"
        private const val LOCATIONS_COL_BATTERY_CHARGING = "battery_charging"
        private val LOCATIONS_COLUMNS = arrayOf(
            LOCATIONS_COL_FRIEND_ID,
            LOCATIONS_COL_LATITUDE,
            LOCATIONS_COL_LONGITUDE,
            LOCATIONS_COL_TIME,
            LOCATIONS_COL_ACCURACY,
            LOCATIONS_COL_SPEED,
            LOCATIONS_COL_BEARING,
            LOCATIONS_COL_MOVEMENT,
            LOCATIONS_COL_BATTERY_LEVEL,
            LOCATIONS_COL_BATTERY_CHARGING,
        )

        private const val USERS_TABLE = "users"
        private const val USERS_COL_ID = "id"
        private const val USERS_COL_USER_ID = "user_id"
        private const val USERS_COL_USERNAME = "username"
        private const val USERS_COL_PUBLIC_KEY = "public_key"
        private val USERS_COLUMNS = arrayOf(
            USERS_COL_ID,
            USERS_COL_USER_ID,
            USERS_COL_USERNAME,
            USERS_COL_PUBLIC_KEY,
        )

        private val sDb = DB()

        @AnyThread
        fun get(): DB {
            if (sDb.dbHelper == null) {
                throw RuntimeException("You have to call DB.init before using the DB")
            }
            return sDb
        }

        fun init(context: Context, inMemory: Boolean) {
            sDb.dbHelper = DBHelper(context, if (inMemory) null else "thedata2")
        }

        // columnList joins columns with commas, as in "a,b,c", for a SELECT statement.
        private fun columnList(columns: Array<String>): String {
            val sb = StringBuilder()
            for (i in columns.indices) {
                if (i > 0) {
                    sb.append(",")
                }
                sb.append(columns[i])
            }
            return sb.toString()
        }

        @WorkerThread
        @CheckResult
        private fun readFriend(c: Cursor): FriendRecord {
            val f = FriendRecord()
            f.id = c.getLong(c.getColumnIndexOrThrow(FRIENDS_COL_ID))
            f.userId = c.getLong(c.getColumnIndexOrThrow(FRIENDS_COL_USER_ID))
            f.sendingBoxId = c.getBlob(c.getColumnIndexOrThrow(FRIENDS_COL_SENDING_BOX_ID))
            f.receivingBoxId = c.getBlob(c.getColumnIndexOrThrow(FRIENDS_COL_RECEIVING_BOX_ID))
            return f
        }

        @WorkerThread
        @CheckResult
        private fun readLimitedShare(c: Cursor): LimitedShare {
            val ls = LimitedShare()
            ls.id = c.getLong(c.getColumnIndexOrThrow(LIMITED_SHARES_COL_ID))
            ls.publicKey = c.getBlob(c.getColumnIndexOrThrow(LIMITED_SHARES_COL_PUBLIC_KEY))
            ls.sendingBoxId = c.getBlob(c.getColumnIndexOrThrow(LIMITED_SHARES_COL_SENDING_BOX_ID))
            return ls
        }

        @WorkerThread
        @CheckResult
        private fun readUser(c: Cursor): UserRecord {
            val ur = UserRecord()
            ur.id = c.getLong(c.getColumnIndexOrThrow(USERS_COL_ID))
            ur.publicKey = c.getBlob(c.getColumnIndexOrThrow(USERS_COL_PUBLIC_KEY))
            ur.userId = c.getBlob(c.getColumnIndexOrThrow(USERS_COL_USER_ID))
            ur.username = c.getString(c.getColumnIndexOrThrow(USERS_COL_USERNAME))
            return ur
        }
    }
}
