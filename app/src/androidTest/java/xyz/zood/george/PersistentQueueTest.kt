package xyz.zood.george

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.queue.PersistentQueue
import java.security.SecureRandom

private val stringConverter = object : PersistentQueue.Converter<String> {
    override fun deserialize(bytes: ByteArray): String {
        return String(bytes, Constants.utf8)
    }

    override fun serialize(item: String): ByteArray {
        return item.toByteArray(Constants.utf8)
    }
}

private val bytesConverter = object : PersistentQueue.Converter<ByteArray> {
    override fun deserialize(bytes: ByteArray): ByteArray {
        return bytes
    }

    override fun serialize(item: ByteArray): ByteArray {
        return item
    }
}

private const val element1 = "Hello, world"
private const val element2 = "Goodbye, world"
private const val element3 = "Allah-u-Abha, Abha Kingdom!"

private fun newStringQueue(): PersistentQueue<String> {
    val ctx = InstrumentationRegistry.getInstrumentation().context
    return PersistentQueue(ctx, null, stringConverter)
}

private fun newBytesQueue(): PersistentQueue<ByteArray> {
    val ctx = InstrumentationRegistry.getInstrumentation().context
    return PersistentQueue(ctx, null, bytesConverter)
}

@RunWith(AndroidJUnit4::class)
class PersistentQueueTest {
    @Test
    fun testOffer() {
        val queue = newStringQueue()
        queue.offer(element1)
        Assert.assertEquals(1, queue.size())
    }

    @Test
    fun testPeek() {
        val queue = newStringQueue()
        queue.offer(element1)
        val peeked = queue.peek()
        Assert.assertEquals(element1, peeked)

        // the queue should still contain the element after the peek
        Assert.assertEquals(1, queue.size())
    }

    @Test
    fun testPoll() {
        val queue = newStringQueue()
        queue.offer(element1)

        val polled = queue.poll()
        Assert.assertEquals(element1, polled)
        Assert.assertEquals(0, queue.size())
    }

    @Test
    fun testOrdering() {
        val queue = newStringQueue()
        queue.offer(element1)
        queue.offer(element2)
        queue.offer(element3)

        Assert.assertEquals(3, queue.size())

        Assert.assertEquals(element1, queue.poll())
        Assert.assertEquals(element2, queue.poll())
        Assert.assertEquals(element3, queue.poll())

        Assert.assertEquals(0, queue.size())
    }

    @Test
    fun testTake() {
        val queue = newStringQueue()
        queue.offer(element1)
        queue.offer(element2)

        Assert.assertEquals(element1, queue.take())
        Assert.assertEquals(element2, queue.take())
        Assert.assertEquals(0, queue.size())
    }

    @Test
    fun testBlockingPeek() {
        val queue = newStringQueue()
        queue.offer(element1)
        Assert.assertEquals(element1, queue.blockingPeek())
        Assert.assertEquals(1, queue.size())
    }

    @Test
    fun testNullPoll() {
        val queue = newStringQueue()
        val e = queue.poll()
        Assert.assertNull(e)
    }

    @Test
    fun testChunkSizedObject() {
        val queue = newBytesQueue()
        val bytes = ByteArray(768 * 1024)
        SecureRandom().nextBytes(bytes)
        queue.offer(bytes)
        Assert.assertEquals(1, queue.size())
        val copy = queue.poll()
        Assert.assertArrayEquals(bytes, copy)
    }

    @Test
    fun testChunkSizedPlus1() {
        val queue = newBytesQueue()
        val bytes = ByteArray((768 * 1024) + 1)
        SecureRandom().nextBytes(bytes)
        queue.offer(bytes)
        Assert.assertEquals(1, queue.size())
        val copy = queue.poll()
        Assert.assertArrayEquals(bytes, copy)
    }

    @Test
    fun test2xChunkSizeObject() {
        val queue = newBytesQueue()
        val bytes = ByteArray(768 * 1024 * 2)
        SecureRandom().nextBytes(bytes)
        queue.offer(bytes)
        Assert.assertEquals(1, queue.size())
        val copy = queue.poll()
        Assert.assertArrayEquals(bytes, copy)
    }

    @Test
    fun test1ByteObject() {
        val queue = newBytesQueue()
        val bytes = ByteArray(1)
        SecureRandom().nextBytes(bytes)
        queue.offer(bytes)
        Assert.assertEquals(1, queue.size())
        val copy = queue.poll()
        Assert.assertArrayEquals(bytes, copy)
    }

    @Test
    fun testZeroByteObject() {
        val queue = newBytesQueue()
        val bytes = ByteArray(0)
        queue.offer(bytes)
        Assert.assertEquals(1, queue.size())
        val copy = queue.poll()
        Assert.assertArrayEquals(bytes, copy)
    }
}
