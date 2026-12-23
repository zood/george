package xyz.zood.george

import android.text.format.DateUtils
import android.util.LongSparseArray
import androidx.annotation.AnyThread
import androidx.annotation.CheckResult
import androidx.annotation.UiThread
import xyz.zood.george.api.UserComm

object UpdateStatusTracker {

    enum class State {
        NotRequested,
        Requested,
        RequestedAndUnresponsive,
        RequestAcknowledged,
        RequestDenied,
        RequestFulfilled,
    }

    internal class Response(
        val responseTime: Long,
        @UserComm.LocationUpdateRequestAction val action: String,
    )

    private val listeners = HashSet<Listener>()
    private val requestTimes = LongSparseArray<Long>()
    private val responses = LongSparseArray<Response>()

    fun addListener(l: Listener) {
        synchronized(UpdateStatusTracker::class.java) {
            listeners.add(l)
        }
    }

    @CheckResult
    @AnyThread
    fun getFriendState(friendId: Long): State {
        val now = System.currentTimeMillis()
        var reqTime: Long? = requestTimes.get(friendId)
        // if this is old data, remove it
        if (reqTime != null && (now - reqTime) > 2 * DateUtils.MINUTE_IN_MILLIS) {
            requestTimes.remove(friendId)
            reqTime = null
        }
        if (reqTime == null) {
            return State.NotRequested
        }

        // check if we have a response
        var resp: Response? = responses.get(friendId)
        // if this is old response data, remove it
        if (resp != null && (now - resp.responseTime) > 2 * DateUtils.MINUTE_IN_MILLIS) {
            responses.remove(friendId)
            // a 2-minute-old response is no longer relevant
            resp = null
        }

        if (resp == null) {
            // no response, so let's check if the request was sent recently
            val sinceReq = now - reqTime
            return when {
                sinceReq < 15000 -> State.Requested
                sinceReq < 60000 -> State.RequestedAndUnresponsive
                else -> State.NotRequested
            }
        }

        return when (resp.action) {
            UserComm.LOCATION_UPDATE_REQUEST_ACTION_STARTING -> State.RequestAcknowledged
            UserComm.LOCATION_UPDATE_REQUEST_ACTION_FINISHED -> State.RequestFulfilled
            else -> {
                if (resp.action != UserComm.LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON) {
                    L.i("Returning friendstate denied, but response action is " + resp.action)
                }
                State.RequestDenied
            }
        }
    }

    @AnyThread
    private fun notifyListeners(friendId: Long) {
        // we don't need to synchronize here, because we're only called from already
        // synchronized methods
        for (l in listeners) {
            App.runOnUiThread { l.onUpdateStatusChanged(friendId) }
        }
    }

    @AnyThread
    fun removeListener(l: Listener) {
        synchronized(UpdateStatusTracker::class.java) {
            listeners.remove(l)
        }
    }

    fun setLastRequestTime(friendId: Long, reqTime: Long) {
        synchronized(UpdateStatusTracker::class.java) {
            requestTimes.put(friendId, reqTime)
            notifyListeners(friendId)
        }
    }

    /** [message] is a validated UserComm action (UserComm.isValid() rejects a missing one). */
    @AnyThread
    fun setUpdateRequestResponse(friendId: Long, respTime: Long, message: String) {
        synchronized(UpdateStatusTracker::class.java) {
            responses.put(friendId, Response(respTime, message))
            notifyListeners(friendId)
        }
    }

    fun interface Listener {
        @UiThread
        fun onUpdateStatusChanged(friendId: Long)
    }
}
