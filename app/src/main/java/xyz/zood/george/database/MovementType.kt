package xyz.zood.george.database
// MovementType is how a user is moving. Its val is the stored and wire value.
enum class MovementType(val `val`: String) {
    Vehicle("vehicle"),
    Bicycle("bicycle"),
    OnFoot("on_foot"),
    Running("running"),
    Stationary("stationary"),
    Tilting("tilting"),
    Walking("walking"),
    Unknown("unknown");

    companion object {
        fun get(value: String?): MovementType {
            for (mt in entries) {
                if (mt.`val` == value) {
                    return mt
                }
            }
            return Unknown
        }
    }
}
