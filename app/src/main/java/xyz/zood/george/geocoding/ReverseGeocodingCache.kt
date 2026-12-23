package xyz.zood.george.geocoding

import android.content.Context
import android.location.Geocoder
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import xyz.zood.george.App
import xyz.zood.george.L
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

object ReverseGeocodingCache {
    private val cache = ConcurrentHashMap<LatLng, RevGeocoding>()
    private val ongoingRequests = ConcurrentHashMap<LatLng, CopyOnWriteArrayList<OnCachedListener>>()

    // The blocking getFromLocation() is deprecated as of API 33 in favor of a callback variant, but
    // we're already on a worker thread and it works on every API level we support.
    @Suppress("DEPRECATION")
    @WorkerThread
    private fun fetchNow(ctx: Context, ll: LatLng) {
        try {
            // Devices without a geocoder backend (usually ones without Google Play Services)
            if (!Geocoder.isPresent()) {
                notifyListeners(ll, null)
                return
            }
            val addresses = Geocoder(ctx).getFromLocation(ll.lat, ll.lng, 1)
            if (addresses.isNullOrEmpty()) {
                notifyListeners(ll, null)
                return
            }
            val rg = RevGeocoding(addresses[0])
            if (rg.address.isEmpty()) {
                notifyListeners(ll, null)
                return
            }
            cache[ll] = rg
            notifyListeners(ll, rg)
        } catch (t: Throwable) {
            L.w("Reverse geocoding failed", t)
            notifyListeners(ll, null)
        } finally {
            ongoingRequests.remove(ll)
        }
    }

    fun fetch(ctx: Context, lat: Double, lng: Double, l: OnCachedListener?) {
        val latLng = LatLng(lat, lng)
        // Is there already a listener for this LatLng? If so, just add this new listener and get out of here
        val existing = ongoingRequests[latLng]
        if (existing != null) {
            if (l != null) {
                existing.add(l)
            }
            return
        }

        val listeners = CopyOnWriteArrayList<OnCachedListener>()
        if (l != null) {
            listeners.add(l)
        }
        ongoingRequests[latLng] = listeners
        App.runInBackground { fetchNow(ctx, latLng) }
    }

    fun get(lat: Double, lng: Double): RevGeocoding? = cache[LatLng(lat, lng)]

    private fun notifyListeners(ll: LatLng, addr: RevGeocoding?) {
        val listeners = ongoingRequests[ll] ?: return
        for (l in listeners) {
            App.runOnUiThread { l.onReverseGeocodingCached(addr) }
        }
    }

    fun interface OnCachedListener {
        @UiThread
        fun onReverseGeocodingCached(addr: RevGeocoding?)
    }
}
