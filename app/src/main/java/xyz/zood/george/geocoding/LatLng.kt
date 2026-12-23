package xyz.zood.george.geocoding

import java.util.Objects

// LatLng is the cache key for reverse geocoding results.
class LatLng internal constructor(val lat: Double, val lng: Double) {

    override fun equals(other: Any?): Boolean {
        if (other == null || javaClass != other.javaClass) return false
        other as LatLng
        return lat.compareTo(other.lat) == 0 && lng.compareTo(other.lng) == 0
    }

    override fun hashCode(): Int = Objects.hash(lat, lng)
}
