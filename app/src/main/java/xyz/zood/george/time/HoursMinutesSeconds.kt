package xyz.zood.george.time

class HoursMinutesSeconds(milliseconds: Long) {
    val hours: Int
    val minutes: Int
    val seconds: Int

    init {
        val secs = (milliseconds / 1000).toInt()
        hours = secs / 3600
        val surplusSeconds = secs % 3600
        minutes = surplusSeconds / 60
        seconds = surplusSeconds % 60
    }
}
