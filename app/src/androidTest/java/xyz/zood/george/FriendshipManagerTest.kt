package xyz.zood.george

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.FriendshipManager.AddFriendResult
import xyz.zood.george.FriendshipManager.OnAddFriendFinishedListener
import xyz.zood.george.api.task.OscarTask
import xyz.zood.george.api.task.QueueConverter
import xyz.zood.george.api.task.SendMessageTask
import xyz.zood.george.crypto.KeyPair
import xyz.zood.george.database.DB
import xyz.zood.george.queue.PersistentQueue
import java.security.SecureRandom

private fun newQueue(): PersistentQueue<OscarTask> {
    return PersistentQueue(requireContext(), null, QueueConverter())
}

private fun requireContext(): Context {
    return ApplicationProvider.getApplicationContext()
}

@RunWith(AndroidJUnit4::class)
class FriendshipManagerTest {
    @Test
    fun testAddFriendMissingUser() {
        val token = "accessToken"
        val kp = KeyPair()
        Sodium.generateKeyPair(kp)
        DB.init(requireContext(), true)
        val queue = newQueue()
        val mgr = FriendshipManager(requireContext(), DB.get(), queue, token, kp)

        // add a fried
        val actualResult = arrayOfNulls<AddFriendResult>(1)
        val actualExtraInfo = arrayOfNulls<String>(1)
        mgr.addFriend("dannyocean", object : OnAddFriendFinishedListener {
            override fun onAddFriendFinished(result: AddFriendResult, extraInfo: String?) {
                actualResult[0] = result
                actualExtraInfo[0] = extraInfo
            }
        })
        Assert.assertEquals(AddFriendResult.UserNotFound, actualResult[0])
        Assert.assertNull(actualExtraInfo[0])

        // no messages should have been sent
        Assert.assertNull(queue.peek())
    }

    @Test
    fun testAddFriendNewFriend() {
        val token = "accessToken"
        val kp = KeyPair()
        Sodium.generateKeyPair(kp)
        DB.init(requireContext(), true)
        val queue = newQueue()
        val mgr = FriendshipManager(requireContext(), DB.get(), queue, token, kp)
        val username = "dannyocean"

        val db = DB.get()
        val friendUserId = ByteArray(Constants.USER_ID_LENGTH)
        SecureRandom().nextBytes(friendUserId)
        val friendKp = KeyPair()
        Sodium.generateKeyPair(friendKp)
        db.addUser(friendUserId, username, friendKp.publicKey)

        val actualResult = arrayOfNulls<AddFriendResult>(1)
        val actualExtraInfo = arrayOfNulls<String>(1)
        mgr.addFriend(username, object : OnAddFriendFinishedListener {
            override fun onAddFriendFinished(result: AddFriendResult, extraInfo: String?) {
                actualResult[0] = result
                actualExtraInfo[0] = extraInfo
            }
        })
        Assert.assertEquals(AddFriendResult.Success, actualResult[0])
        Assert.assertNull(actualExtraInfo[0])

        // 1 message should have been sent
        val task = queue.peek()
        Assert.assertNotNull(task)
        Assert.assertEquals(SendMessageTask.NAME, task!!.apiMethod)
        Assert.assertEquals(token, task.accessToken)

        // the db should list this person as a friend
        val friends = db.getFriends()
        Assert.assertEquals(1, friends.size)
        val f = friends.get(0)
        Assert.assertEquals(username, f.user!!.username)
    }

    @Test
    fun removeFriend() {
        val token = "accessToken"
        val kp = KeyPair()
        Sodium.generateKeyPair(kp)
        DB.init(requireContext(), true)
        val queue = newQueue()
        val mgr = FriendshipManager(requireContext(), DB.get(), queue, token, kp)
        val username = "dannyocean"

        val db = DB.get()
        val friendUserId = ByteArray(Constants.USER_ID_LENGTH)
        SecureRandom().nextBytes(friendUserId)
        val friendKp = KeyPair()
        Sodium.generateKeyPair(friendKp)
        val dannyOcean = db.addUser(friendUserId, username, friendKp.publicKey)

        val boxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(boxId)
        db.sharingGrantedBy(dannyOcean, boxId)
        var friend = db.getFriendByUserId(dannyOcean.id)
        Assert.assertNotNull(friend)

        Assert.assertTrue(mgr.removeFriend(friend!!))

        // we should no longer find a friend record for them
        friend = db.getFriendByUserId(dannyOcean.id)
        Assert.assertNull(friend)
    }

    @Test
    fun startSharingWith() {
        val token = "accessToken"
        val kp = KeyPair()
        Sodium.generateKeyPair(kp)
        DB.init(requireContext(), true)
        val queue = newQueue()
        val mgr = FriendshipManager(requireContext(), DB.get(), queue, token, kp)
        val username = "dannyocean"

        val db = DB.get()
        val friendUserId = ByteArray(Constants.USER_ID_LENGTH)
        SecureRandom().nextBytes(friendUserId)
        val friendKp = KeyPair()
        Sodium.generateKeyPair(friendKp)
        val dannyOcean = db.addUser(friendUserId, username, friendKp.publicKey)

        val receivingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(receivingBoxId)
        db.sharingGrantedBy(dannyOcean, receivingBoxId)
        var friend = db.getFriendByUserId(dannyOcean.id)
        Assert.assertNotNull(friend)

        Assert.assertTrue(mgr.startSharingWith(friend!!))

        // make sure the sending box id was added to the database
        friend = db.getFriendById(friend.id)
        Assert.assertNotNull(friend)
        Assert.assertNotNull(friend!!.sendingBoxId)
    }

    @Test
    fun stopSharingWith() {
        val token = "accessToken"
        val kp = KeyPair()
        Sodium.generateKeyPair(kp)
        DB.init(requireContext(), true)
        val queue = newQueue()
        val mgr = FriendshipManager(requireContext(), DB.get(), queue, token, kp)
        val username = "dannyocean"

        val db = DB.get()
        val friendUserId = ByteArray(Constants.USER_ID_LENGTH)
        SecureRandom().nextBytes(friendUserId)
        val friendKp = KeyPair()
        Sodium.generateKeyPair(friendKp)
        val dannyOcean = db.addUser(friendUserId, username, friendKp.publicKey)

        val sendingBoxId = ByteArray(Constants.DROP_BOX_ID_LENGTH)
        SecureRandom().nextBytes(sendingBoxId)
        db.startSharingWith(dannyOcean, sendingBoxId)

        var friend = db.getFriendByUserId(dannyOcean.id)
        Assert.assertNotNull(friend)

        Assert.assertTrue(mgr.stopSharingWith(friend!!))

        // make sure there is no sending box id on the friend record anymore
        friend = db.getFriendById(friend.id)
        Assert.assertNotNull(friend)
        Assert.assertNull(friend!!.sendingBoxId)
    }
}
