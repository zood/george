package xyz.zood.george.database
// LimitedShare is the timed share in the database. DB creates it from NOT NULL columns.
class LimitedShare {
    var id: Long = 0
    lateinit var publicKey: ByteArray
    lateinit var sendingBoxId: ByteArray
}
