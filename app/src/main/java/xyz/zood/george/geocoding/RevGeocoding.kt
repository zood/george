package xyz.zood.george.geocoding

import android.location.Address

class RevGeocoding internal constructor(address: Address) {
    private val houseNumber: String? = address.subThoroughfare
    private val road: String? = address.thoroughfare
    private val subLocality: String? = address.subLocality
    private val city: String? = address.locality
    private val county: String? = address.subAdminArea
    private val state: String? = address.adminArea
    private val country: String? = address.countryName

    val address: String
        get() = when {
            houseNumber != null && road != null && city != null -> "$houseNumber $road, $city"
            road != null && city != null -> "$road, $city"
            city != null && county != null -> "$city, $county"
            city != null && state != null -> "$city, $state"
            else -> area
        }

    val area: String
        get() {
            if (subLocality != null) {
                return subLocality
            } else if (city != null) {
                return city
            } else if (county != null) {
                return county
            } else if (state != null) {
                return state
            } else if (country != null) {
                return country
            }
            return ""
        }
}
