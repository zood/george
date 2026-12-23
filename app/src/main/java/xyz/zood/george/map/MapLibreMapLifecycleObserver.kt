package xyz.zood.george.map

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.maplibre.android.maps.MapView

// MapLibreMapLifecycleObserver forwards lifecycle events to a MapView.
class MapLibreMapLifecycleObserver(private val map: MapView) : DefaultLifecycleObserver {

    override fun onStart(owner: LifecycleOwner) {
        map.onStart()
    }

    override fun onResume(owner: LifecycleOwner) {
        map.onResume()
    }

    override fun onPause(owner: LifecycleOwner) {
        map.onPause()
    }

    override fun onStop(owner: LifecycleOwner) {
        map.onStop()
    }

    // There's no onDestroy, because the screen can be disposed without the lifecycle ending.
    // FriendsMap.destroy destroys the MapView.
}
