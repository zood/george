package xyz.zood.george.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TemporaryFailureTest checks which HTTP errors isTemporaryFailure reports as temporary. TaskSender
 * retries a task after a temporary failure and drops it after any other error. Dropping a task
 * that would succeed later loses a message, and keeping one that never will blocks every task
 * queued behind it.
 */
class TemporaryFailureTest {

    @Test
    fun serverAndProxyErrorsAreTemporary() {
        // oscar's internal error, and the proxy's answers while oscar restarts
        val codes = intArrayOf(500, 502, 503, 504)
        for (code in codes) {
            assertTrue("HTTP $code", isTemporaryFailure(code))
        }
    }

    @Test
    fun timeoutAndRateLimitAreTemporary() {
        assertTrue(isTemporaryFailure(408))
        assertTrue(isTemporaryFailure(429))
    }

    @Test
    fun oscarsClientErrorsArePermanent() {
        // bad request, invalid access token, user not found, and anything else in 4xx
        val codes = intArrayOf(400, 401, 403, 404, 405, 409, 413)
        for (code in codes) {
            assertFalse("HTTP $code", isTemporaryFailure(code))
        }
    }
}
