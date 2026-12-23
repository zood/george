package xyz.zood.george

import android.content.Context
import android.location.Location
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.api.CommType
import xyz.zood.george.api.OscarAPI
import xyz.zood.george.api.OscarClient
import xyz.zood.george.api.OscarSocket
import xyz.zood.george.api.OutboundMessage
import xyz.zood.george.api.PushNotification
import xyz.zood.george.api.UserComm
import xyz.zood.george.crypto.EncryptedData
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendLocation
import xyz.zood.george.database.MovementType
import xyz.zood.george.database.Snapshot
import xyz.zood.george.worker.BackupDatabaseWorker
import java.io.EOFException
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * EndToEndTest runs against the PRODUCTION server (api.zood.xyz) with two dedicated test accounts.
 * It's skipped unless the accounts are passed as instrumentation arguments. Never commit them.
 *
 *   -e e2eUserA <username> -e e2eUserB <username> -e e2ePassword <password>
 *
 * A logs into the app through AuthenticationManager. B is driven at the protocol level, with the
 * credentials from its own login. The test covers login (challenge, KDF, key unwrapping, backup
 * restore), authenticated API calls, FriendshipManager's queued sends through TaskSender,
 * MessageProcessor handling a grant, LocationUtils uploading to a drop box, OscarSocket delivering
 * a dropped package, and a new login restoring BackupDatabaseWorker's backup. It can run
 * repeatedly with the same accounts.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndTest {

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()

    private class Creds(val username: String, val token: String, val keyPair: KeyPair, val userId: ByteArray)

    private class ReceivedPackage(val boxId: ByteArray, val data: EncryptedData)

    private var socket: OscarSocket? = null

    // --- helpers ----------------------------------------------------------------------------

    private fun resetLocalState() {
        Prefs.get(ctx).clearAll()
        DB.get().deleteAllData()
    }

    /**
     * Backups are scheduled with a 10 second delay and WorkManager keeps them across process
     * restarts. Left pending, one can fire in a later run right after a login and before the test
     * has rebuilt the friendship, uploading an empty backup. So the test cancels them at the start
     * and the end, and before logging in again.
     */
    private fun cancelPendingWork() {
        WorkManager.getInstance(ctx).cancelAllWork().result.get(10, TimeUnit.SECONDS)
    }

    private fun logIn(username: String, password: String): Creds {
        resetLocalState()
        val latch = CountDownLatch(1)
        var result: String? = null
        var detail: String? = null
        val watcher = AuthenticationManager.LoginWatcher { err, d ->
            result = err.name
            detail = d
            latch.countDown()
        }
        AuthenticationManager.get().logIn(ctx, username, password, watcher)
        assertTrue("login timed out for $username", latch.await(90, TimeUnit.SECONDS))
        assertEquals("login result for $username (detail: $detail)", "None", result)
        assertTrue(AuthenticationManager.isLoggedIn(ctx))

        val prefs = Prefs.get(ctx)
        return Creds(prefs.username!!, prefs.accessToken!!, prefs.keyPair!!, prefs.userId!!)
    }

    private fun api(c: Creds): OscarAPI {
        return OscarClient.newInstance(c.token)
    }

    // waitFor checks condition every 1.5 seconds until it's true, and fails after 45 seconds.
    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 45_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) {
                return
            }
            Thread.sleep(1500)
        }
        throw AssertionError("timed out waiting for $what")
    }

    private fun decrypt(ed: EncryptedData, sender: Creds, recipient: Creds): UserComm? {
        val bytes = Sodium.publicKeyDecrypt(ed.cipherText, ed.nonce, sender.keyPair.publicKey, recipient.keyPair.secretKey)
        if (bytes == null) {
            return null
        }
        return UserComm.fromJSON(bytes)
    }

    private fun encrypt(comm: UserComm, sender: Creds, recipient: Creds): EncryptedData {
        return Sodium.publicKeyEncrypt(comm.toJSON(), recipient.keyPair.publicKey, sender.keyPair.secretKey)!!
    }

    // drainMessages deletes every pending message for c, so later polling sees only this run's
    // messages.
    private fun drainMessages(c: Creds) {
        val msgs = api(c).getMessages().execute().body()
        if (msgs == null) {
            return
        }
        for (m in msgs) {
            api(c).deleteMessage(m.id).execute()
        }
    }

    private fun testLocation(lat: Double, lng: Double, accuracy: Float): Location {
        val l = Location("e2e")
        l.latitude = lat
        l.longitude = lng
        l.accuracy = accuracy
        l.time = System.currentTimeMillis()
        return l
    }

    @After
    fun tearDown() {
        val s = socket
        if (s != null) {
            s.disconnect()
        }
        if (args.getString("e2eUserA") != null) {
            cancelPendingWork()
            resetLocalState()
        }
    }

    // --- the test ---------------------------------------------------------------------------

    @Test
    fun twoAccountsBecomeFriendsAndExchangeLocations() {
        val userA = args.getString("e2eUserA")
        val userB = args.getString("e2eUserB")
        val password = args.getString("e2ePassword")
        if (userA == null || userB == null || password == null) {
            assumeTrue("e2e credentials not provided", false)
            return
        }
        cancelPendingWork()

        // 1. B logs in, and the test keeps its credentials. A's login in step 2 wipes the device
        //    as if B never existed.
        val b = logIn(userB, password)
        assertTrue("authenticated call with B's token", api(b).getMessages().execute().isSuccessful)
        drainMessages(b)

        // 2. A logs in. That's who the app is from here on.
        val a = logIn(userA, password)
        assertEquals(userA, a.username)
        drainMessages(a)

        // 3. A searches for B, as the add friend screen does, and adds B as a friend.
        val found = api(a).searchForUser(b.username).execute().body()
        assertNotNull("search for ${b.username}", found)
        assertArrayEquals("server's public key for B", b.keyPair.publicKey, found!!.publicKey)
        assertArrayEquals(b.userId, found.id)
        val db = DB.get()
        if (db.getUser(b.username) == null) {
            db.addUser(found.id, found.username, found.publicKey)
        }
        val fm = FriendshipManager(ctx, db, OscarClient.getQueue(ctx), a.token, a.keyPair)
        val addLatch = CountDownLatch(1)
        var addResult: FriendshipManager.AddFriendResult? = null
        fm.addFriend(b.username) { result, _ ->
            addResult = result
            addLatch.countDown()
        }
        assertTrue(addLatch.await(30, TimeUnit.SECONDS))
        assertEquals(FriendshipManager.AddFriendResult.Success, addResult)
        val bUserIdInA = db.getUser(b.username)!!.id
        val boxA = db.getFriendByUserId(bUserIdInA)!!.sendingBoxId!!

        // 4. B receives A's sharing grant (queued by A, sent by TaskSender) carrying boxA.
        waitFor("B to receive A's location sharing grant") {
            var gotGrant = false
            val msgs = api(b).getMessages().execute().body()
            if (msgs != null) {
                for (m in msgs) {
                    if (!m.senderId!!.contentEquals(a.userId)) {
                        continue
                    }
                    val ed = EncryptedData()
                    ed.cipherText = m.cipherText!!
                    ed.nonce = m.nonce!!
                    val comm = decrypt(ed, a, b)
                    if (comm != null && comm.type == CommType.LocationSharingGrant && comm.dropBox!!.contentEquals(boxA)) {
                        gotGrant = true
                    }
                }
            }
            gotGrant
        }
        drainMessages(b)

        // 5. B grants A, with a fresh box. A's app fetches and processes the message.
        val boxB = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(boxB)
        val grant = encrypt(UserComm.newLocationSharingGrant(boxB), b, a)
        val om = OutboundMessage()
        om.cipherText = grant.cipherText
        om.nonce = grant.nonce
        assertTrue(api(b).sendMessage(Hex.toHexString(a.userId), om).execute().isSuccessful)
        waitFor("A to process B's grant") {
            MessageProcessor.retrieveAndProcessNewMessages(a.token)
            val friend = db.getFriendByUserId(bUserIdInA)
            friend != null && boxB.contentEquals(friend.receivingBoxId)
        }

        // 6. LocationUtils uploads A's location into boxA, and B downloads and decrypts it.
        val locA = testLocation(34.1478, -118.1445, 7.5f)
        LocationUtils.upload(locA)
        var commA: UserComm? = null
        waitFor("B to pick up A's location") {
            var pkg: EncryptedData? = null
            try {
                pkg = api(b).pickUpPackage(Hex.toHexString(boxA)).execute().body()
            } catch (e: EOFException) {
                // An empty box comes back as an empty body, which Retrofit's Gson converter rejects.
            }
            if (pkg != null) {
                val comm = decrypt(pkg, a, b)
                if (comm != null && comm.type == CommType.LocationInfo && comm.time == locA.time) {
                    commA = comm
                }
            }
            commA != null
        }
        val pickedUp = commA!!
        assertEquals(locA.latitude, pickedUp.latitude, 0.0)
        assertEquals(locA.longitude, pickedUp.longitude, 0.0)
        assertEquals(locA.accuracy, pickedUp.accuracy!!, 0f)

        // 7. B drops a location into boxB. A's OscarSocket, with a watch on boxB, delivers it, and
        //    the app stores it in the DB as LiveConnection does.
        val packages = LinkedBlockingQueue<ReceivedPackage>()
        val connected = CountDownLatch(1)
        val s = OscarSocket(object : OscarSocket.Listener {
            override fun onConnect() {
                connected.countDown()
            }

            override fun onDisconnect(code: Int, reason: String?) {}

            override fun onPackageReceived(boxId: ByteArray, data: EncryptedData) {
                packages.add(ReceivedPackage(boxId, data))
            }

            override fun onPushNotificationReceived(notification: PushNotification) {}
        })
        socket = s
        s.connect(a.token)
        assertTrue("socket connect", connected.await(30, TimeUnit.SECONDS))
        s.watch(boxB)
        Thread.sleep(2000) // give the server a moment to register the watch

        val locB = testLocation(51.5007, -0.1246, 3.25f)
        val commB = UserComm.newLocationInfo(locB, MovementType.Walking, 64, true)
        assertTrue(api(b).dropPackage(Hex.toHexString(boxB), encrypt(commB, b, a)).execute().isSuccessful)

        val friendB = db.getFriendByUserId(bUserIdInA)!!
        var loc: FriendLocation? = null
        waitFor("A's socket to deliver B's location") {
            val received = packages.poll(1, TimeUnit.SECONDS)
            if (received != null && received.boxId.contentEquals(boxB)) {
                val data = received.data
                val result = MessageProcessor.decryptAndProcess(ctx, friendB.user!!.userId, data.cipherText, data.nonce)
                assertEquals("Success", result.name)
                val stored = db.getFriendLocation(friendB.id)
                if (stored != null && stored.time == locB.time) {
                    loc = stored
                }
            }
            loc != null
        }
        val delivered = loc!!
        assertEquals(locB.latitude, delivered.latitude, 0.0)
        assertEquals(locB.longitude, delivered.longitude, 0.0)
        assertEquals(3.25f, delivered.accuracy!!, 0f)
        assertEquals(MovementType.Walking, delivered.movement)
        assertEquals(64, delivered.batteryLevel)
        assertEquals(true, delivered.batteryCharging)

        // 8. The real backup worker uploads A's DB, and logging in again restores it.
        s.disconnect()
        socket = null
        BackupDatabaseWorker.scheduleBackup(ctx)
        val symmetricKey = Prefs.get(ctx).symmetricKey!!
        waitFor("A's backup to contain the friendship with B") {
            var found = false
            val enc = api(a).getDatabaseBackup().execute().body()
            if (enc != null) {
                val json = Sodium.symmetricKeyDecrypt(enc.cipherText, enc.nonce, symmetricKey)
                if (json != null) {
                    val snapshot = Snapshot.fromJson(json)
                    if (snapshot != null) {
                        for (f in snapshot.friends) {
                            if (b.userId.contentEquals(f.userId) && boxA.contentEquals(f.sendingBoxId) &&
                                boxB.contentEquals(f.receivingBoxId)
                            ) {
                                found = true
                            }
                        }
                    }
                }
            }
            found
        }

        cancelPendingWork()
        logIn(userA, password)
        val restoredUser = db.getUser(b.username)
        assertNotNull("B restored from A's backup", restoredUser)
        assertArrayEquals(b.userId, restoredUser!!.userId)
        assertArrayEquals(b.keyPair.publicKey, restoredUser.publicKey)
        val restoredFriend = db.getFriendByUserId(restoredUser.id)
        assertNotNull("friendship restored from A's backup", restoredFriend)
        assertArrayEquals(boxA, restoredFriend!!.sendingBoxId)
        assertArrayEquals(boxB, restoredFriend.receivingBoxId)
    }
}
