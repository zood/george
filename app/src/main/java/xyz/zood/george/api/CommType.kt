package xyz.zood.george.api
/**
 * Message types exchanged between users. [val] is the wire value (CommTypeAdapter).
 */
enum class CommType(val `val`: String) {
    AvatarRequest("avatar_request"),
    AvatarUpdate("avatar_update"),
    BrowseDevices("browse_devices"),
    Debug("debug"),
    DeviceInfo("device_info"),
    LocationInfo("location_info"),
    LocationSharingGrant("location_sharing_grant"),
    LocationUpdateRequest("location_update_request"),
    LocationUpdateRequestReceived("location_update_request_received"),
    LocationSharingRevocation("location_sharing_revocation"),
    Scream("scream"),
    ScreamBegan("scream_began"),
    Unknown("unknown");

    companion object {
        fun get(value: String?): CommType {
            for (ct in entries) {
                if (ct.`val` == value) {
                    return ct
                }
            }
            return Unknown
        }
    }
}
