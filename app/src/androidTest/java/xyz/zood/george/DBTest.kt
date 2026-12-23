package xyz.zood.george

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import xyz.zood.george.database.DB
import xyz.zood.george.database.MovementType
import xyz.zood.george.database.Snapshot
import xyz.zood.george.database.UserRecord
import java.security.SecureRandom

private var u1Id: Long = 0
private val u1UserId = ByteArray(Constants.USER_ID_LENGTH)
private const val u1Username = "🍿 alpha 🍿"
private val u1PublicKey = ByteArray(Constants.PUBLIC_KEY_LENGTH)
private var f1Id: Long = 0
private val f1Sid = ByteArray(Constants.DROP_BOX_ID_LENGTH)
private val f1Rid = ByteArray(Constants.DROP_BOX_ID_LENGTH)

private var u2Id: Long = 0
private val u2UserId = ByteArray(Constants.USER_ID_LENGTH)
private const val u2Username = "🥗 beta 🥗"
private val u2PublicKey = ByteArray(Constants.PUBLIC_KEY_LENGTH)
private var f2Id: Long = 0
private val f2Sid = ByteArray(Constants.DROP_BOX_ID_LENGTH)

private var u3Id: Long = 0
private val u3UserId = ByteArray(Constants.USER_ID_LENGTH)
private const val u3Username = "🍚 delta 🍚"
private val u3PublicKey = ByteArray(Constants.PUBLIC_KEY_LENGTH)
private var f3Id: Long = 0
private val f3Rid = ByteArray(Constants.DROP_BOX_ID_LENGTH)

private lateinit var ctx: Context

// DBTest tests DB. The tests run in name order, and each one uses the database that the earlier
// ones left.
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DBTest {
    @Test
    fun test010AddUser() {
        val u1: UserRecord
        val u2: UserRecord
        val u3: UserRecord
        try {
            u1 = DB.get().addUser(u1UserId, u1Username, u1PublicKey)
            u2 = DB.get().addUser(u2UserId, u2Username, u2PublicKey)
            u3 = DB.get().addUser(u3UserId, u3Username, u3PublicKey)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        // make sure the values we get back, are the same as what we put in
        Assert.assertEquals(u1Username, u1.username)
        Assert.assertArrayEquals(u1UserId, u1.userId)
        Assert.assertArrayEquals(u1PublicKey, u1.publicKey)
        // and make sure we received a local id for this user
        if (u1.id < 1) {
            Assert.fail("Invalid local id: " + u1.id)
            return
        }
        u1Id = u1.id

        // Store the ids for u2 and u3
        if (u2.id < 1) {
            Assert.fail("Invalid local id: " + u2.id)
            return
        }
        u2Id = u2.id

        if (u3.id < 1) {
            Assert.fail("Invalid local id: " + u3.id)
        }
        u3Id = u3.id

        Assert.assertNotEquals(u1Id, u2Id)
        Assert.assertNotEquals(u2Id, u3Id)
        Assert.assertNotEquals(u3Id, u1Id)
    }

    @Test
    fun test020GetUserByLocalId() {
        val u1 = DB.get().getUser(u1Id)
        Assert.assertNotNull(u1)

        Assert.assertEquals(u1Id, u1!!.id)
        Assert.assertArrayEquals(u1UserId, u1.userId)
        Assert.assertEquals(u1Username, u1.username)
        Assert.assertArrayEquals(u1PublicKey, u1.publicKey)
    }

    @Test
    fun test030GetUserByUsername() {
        val u1 = DB.get().getUser(u1Username)
        Assert.assertNotNull(u1)

        Assert.assertEquals(u1Id, u1!!.id)
        Assert.assertArrayEquals(u1UserId, u1.userId)
        Assert.assertEquals(u1Username, u1.username)
        Assert.assertArrayEquals(u1PublicKey, u1.publicKey)

        Assert.assertNotNull(DB.get().getUser(u2Username))
        Assert.assertNotNull(DB.get().getUser(u3Username))
    }

    @Test
    fun test040GetUserByUserId() {
        val u1 = DB.get().getUser(u1UserId)
        Assert.assertNotNull(u1)

        Assert.assertEquals(u1Id, u1!!.id)
        Assert.assertArrayEquals(u1UserId, u1.userId)
        Assert.assertEquals(u1Username, u1.username)
        Assert.assertArrayEquals(u1PublicKey, u1.publicKey)
    }

    @Test
    fun test050FullSharing() {
        val u1 = DB.get().getUser(u1Id)
        Assert.assertNotNull(u1)

        try {
            DB.get().sharingGrantedBy(u1!!, f1Rid)
            DB.get().startSharingWith(u1, f1Sid)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        val f1 = DB.get().getFriendByUserId(u1Id)
        Assert.assertNotNull(f1)
        if (f1!!.id < 1) {
            Assert.fail("Invalid friend id: " + f1.id)
            return
        }
        f1Id = f1.id
        Assert.assertEquals(u1Id, f1.userId)
        Assert.assertArrayEquals(f1Rid, f1.receivingBoxId)
        Assert.assertArrayEquals(f1Sid, f1.sendingBoxId)
    }

    @Test
    fun test060SendingOnly() {
        val u2 = DB.get().getUser(u2Id)
        Assert.assertNotNull(u2)

        try {
            DB.get().startSharingWith(u2!!, f2Sid)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        val f2 = DB.get().getFriendByUserId(u2Id)
        Assert.assertNotNull(f2)
        f2Id = f2!!.id
        Assert.assertEquals(u2Id, f2.userId)
        Assert.assertArrayEquals(f2Sid, f2.sendingBoxId)
        Assert.assertNull(f2.receivingBoxId)
    }

    @Test
    fun test070ReceivingOnly() {
        val u3 = DB.get().getUser(u3Id)
        Assert.assertNotNull(u3)

        try {
            DB.get().sharingGrantedBy(u3!!, f3Rid)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        val f3 = DB.get().getFriendByUserId(u3Id)
        Assert.assertNotNull(f3)
        f3Id = f3!!.id
        Assert.assertEquals(u3Id, f3.userId)
        Assert.assertArrayEquals(f3Rid, f3.receivingBoxId)
        Assert.assertNull(f3.sendingBoxId)
    }

    @Test
    fun test080GetFriends() {
        val friends = DB.get().getFriends()
        Assert.assertEquals(3, friends.size)
    }

    @Test
    fun test090GetFriendById() {
        val f1 = DB.get().getFriendById(f1Id)
        Assert.assertNotNull(f1)

        val f2 = DB.get().getFriendById(f2Id)
        Assert.assertNotNull(f2)

        val f3 = DB.get().getFriendById(f3Id)
        Assert.assertNotNull(f3)
    }

    @Test
    fun test100GetFriendByReceivingBoxId() {
        val f1 = DB.get().getFriendByReceivingBoxId(f1Rid)
        Assert.assertNotNull(f1)
        Assert.assertEquals(f1Id, f1!!.id)

        val f3 = DB.get().getFriendByReceivingBoxId(f3Rid)
        Assert.assertNotNull(f3)
        Assert.assertEquals(f3Id, f3!!.id)

        val bad = DB.get().getFriendByReceivingBoxId(ByteArray(Constants.DROP_BOX_ID_LENGTH))
        Assert.assertNull(bad)
    }

    @Test
    fun test110StopSending() {
        val u2 = DB.get().getUser(u2Id)
        Assert.assertNotNull(u2)

        try {
            DB.get().stopSharingWith(u2!!)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        val f2 = DB.get().getFriendById(f2Id)
        Assert.assertNotNull(f2)
        Assert.assertNull(f2!!.sendingBoxId)
        Assert.assertNull(f2.receivingBoxId)
    }

    @Test
    fun test120StopReceiving() {
        val u3 = DB.get().getUser(u3Id)
        Assert.assertNotNull(u3)

        DB.get().sharingRevokedBy(u3!!)

        val f3 = DB.get().getFriendById(f3Id)
        Assert.assertNotNull(f3)
        Assert.assertNull(f3!!.receivingBoxId)
        Assert.assertNull(f3.sendingBoxId)
    }

    @Test
    fun test130FriendLocation() {
        var loc = DB.get().getFriendLocation(f1Id)
        Assert.assertNull(loc)

        try {
            DB.get().setFriendLocation(f1Id, 3.0, 3.0, 4, 1.0f, 8.0f, 90.0f, MovementType.Bicycle.`val`, 82, true)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        loc = DB.get().getFriendLocation(f1Id)
        Assert.assertNotNull(loc)

        Assert.assertEquals(3.0, loc!!.latitude, 0.0001)
        Assert.assertEquals(3.0, loc.longitude, 0.0001)
        Assert.assertEquals(4L, loc.time)
        Assert.assertNotNull(loc.accuracy)
        Assert.assertEquals(1.0f, loc.accuracy!!, 0.0001f)
        Assert.assertNotNull(loc.speed)
        Assert.assertEquals(8.0f, loc.speed!!, 0.0001f)
        Assert.assertNotNull(loc.bearing)
        Assert.assertEquals(90.0f, loc.bearing!!, 0.0001f)
    }

    @Test
    fun test150LimitedShare() {
        val db = DB.get()
        var ls = db.getLimitedShare()
        Assert.assertNull(ls)

        val pubKey = ByteArray(Constants.PUBLIC_KEY_LENGTH)
        val boxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        val random = SecureRandom()
        random.nextBytes(pubKey)
        random.nextBytes(boxId)
        try {
            db.addLimitedShare(pubKey, boxId)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        ls = db.getLimitedShare()
        Assert.assertNotNull(ls)

        Assert.assertArrayEquals(pubKey, ls!!.publicKey)
        Assert.assertArrayEquals(boxId, ls.sendingBoxId)

        db.deleteLimitedShares()
        ls = db.getLimitedShare()
        Assert.assertNull(ls)
    }

    @Test
    fun test140DeleteAllData() {
        DB.get().deleteAllData()

        Assert.assertEquals(0, DB.get().getFriends().size)
        Assert.assertNull(DB.get().getLimitedShare())
        Assert.assertNull(DB.get().getUser(u1Id))
        Assert.assertNull(DB.get().getUser(u2Id))
        Assert.assertNull(DB.get().getUser(u3Id))
    }

    @Test
    fun test150Restore() {
        val snapshot = Snapshot()
        val usernames = arrayOf("alpha", "beta", "delta")
        val random = SecureRandom()
        for (uname in usernames) {
            val userId = ByteArray(Constants.USER_ID_LENGTH)
            val publicKey = ByteArray(Constants.PUBLIC_KEY_LENGTH)
            random.nextBytes(userId)
            random.nextBytes(publicKey)
            val u = Snapshot.User()
            u.username = uname
            u.userId = userId
            u.publicKey = publicKey
            snapshot.users.add(u)
        }

        for (u in snapshot.users) {
            val f = Snapshot.Friend()
            f.userId = u.userId
            f.receivingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
            f.sendingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
            snapshot.friends.add(f)
        }

        snapshot.schemaVersion = 1
        snapshot.timestamp = System.currentTimeMillis()

        val db = DB.get()
        try {
            db.restoreDatabase(ctx, snapshot)
        } catch (ex: DB.DBException) {
            Assert.fail(ex.localizedMessage)
            return
        }

        // make sure all the data is in there
        for (u in snapshot.users) {
            Assert.assertNotNull(db.getUser(u.userId!!))
        }
        for (f in snapshot.friends) {
            Assert.assertNotNull(db.getFriendByReceivingBoxId(f.receivingBoxId!!))
        }
    }

    companion object {
        // JUnit calls @BeforeClass methods as static methods, so this needs @JvmStatic.
        @JvmStatic
        @BeforeClass
        fun setUp() {
            ctx = InstrumentationRegistry.getInstrumentation().context
            DB.init(ctx, true)

            val rand = SecureRandom()
            rand.nextBytes(u1UserId)
            rand.nextBytes(u1PublicKey)
            rand.nextBytes(f1Sid)
            rand.nextBytes(f1Rid)

            rand.nextBytes(u2UserId)
            rand.nextBytes(u2PublicKey)
            rand.nextBytes(f2Sid)

            rand.nextBytes(u3UserId)
            rand.nextBytes(u3PublicKey)
            rand.nextBytes(f3Rid)
        }
    }
}
