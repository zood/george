package xyz.zood.george.viewmodels

import androidx.lifecycle.ViewModel
import xyz.zood.george.App
import xyz.zood.george.LiveConnection
import xyz.zood.george.LocationPermissionFlow
import xyz.zood.george.MyLocationUpdates
import xyz.zood.george.ui.TimedShareState

// MainViewModel holds the main screen's state and the jobs it runs while it's showing. It lives
// as long as MainActivity, so the state survives the screen being recreated.
class MainViewModel : ViewModel() {
    val timedShare = TimedShareState()
    val liveConnection = LiveConnection()
    val myLocationUpdates = MyLocationUpdates(App.getApp())
    val locationPermissions = LocationPermissionFlow(myLocationUpdates)

    override fun onCleared() {
        timedShare.release()
    }
}
