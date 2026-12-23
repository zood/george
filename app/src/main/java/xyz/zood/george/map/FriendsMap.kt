package xyz.zood.george.map

import android.content.Context
import android.location.Location
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.OnMapReadyCallback
import org.maplibre.android.maps.Style
import org.maplibre.android.plugins.annotation.OnSymbolClickListener
import org.maplibre.android.plugins.annotation.Symbol
import org.maplibre.android.plugins.annotation.SymbolManager
import org.maplibre.android.style.sources.GeoJsonOptions
import xyz.zood.george.App
import xyz.zood.george.AvatarManager
import xyz.zood.george.Constants
import xyz.zood.george.L
import xyz.zood.george.Prefs
import xyz.zood.george.R
import xyz.zood.george.Utils
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendLocation
import xyz.zood.george.database.FriendRecord
import kotlin.math.max

private const val LIGHT_MAP_STYLE = "https://www.zood.xyz/static/map-style.json"
private const val DARK_MAP_STYLE = "https://www.zood.xyz/static/map-style-dark.json"

// FOLLOW_NOBODY is the value of FriendsMap.following when the camera follows nobody.
const val FOLLOW_NOBODY = -1L
// FOLLOW_ME is the value of FriendsMap.following when the camera follows this device.
const val FOLLOW_ME = 0L

/**
 * FriendsMap is the main screen's map. It shows a marker for each friend with a known location
 * and a dot for this device, and its camera can follow a friend or this device. Show it with
 * FriendsMapView, and call destroy when it's no longer needed.
 */
class FriendsMap(private val ctx: Context, private val listener: Listener) : OnMapReadyCallback, OnSymbolClickListener {

    interface Listener {
        // onMapClicked is called when the user taps the map away from the markers.
        @UiThread
        fun onMapClicked()

        // onMyLocationClicked is called when the user taps this device's dot.
        @UiThread
        fun onMyLocationClicked()

        // onFriendClicked is called when the user taps a friend's marker. The camera then
        // follows the friend.
        @UiThread
        fun onFriendClicked(friendId: Long, location: FriendLocation)
    }

    val mapView: MapView
    // following is the id of the friend that the camera follows, or FOLLOW_ME or FOLLOW_NOBODY.
    val following = mutableLongStateOf(FOLLOW_NOBODY)
    private var map: MapLibreMap? = null
    // symbolTracker and myLocationSymbol are null until the map style loads, and after destroy.
    private var symbolTracker: FriendSymbolTracker? = null
    private var myLocationSymbol: MyLocationSymbol? = null
    private var isFlyingCameraToMyLocation = false

    // avatarListener updates a friend's marker when their avatar changes. It's declared before
    // init, which registers it.
    private val avatarListener = object : AvatarManager.Listener {
        override fun onAvatarUpdated(username: String?) {
            if (username == null) {
                return
            }
            App.runInBackground { updateAvatar(username) }
        }
    }

    init {
        MapLibre.getInstance(ctx)
        val options = MapLibreMapOptions.createFromAttributes(ctx)
            .foregroundLoadColor(ctx.getColor(R.color.map_placeholder))
        mapView = MapView(ctx, options)
        mapView.getMapAsync(this)
        mapView.onCreate(null)
        AvatarManager.addListener(avatarListener)
    }

    @UiThread
    fun destroy() {
        AvatarManager.removeListener(avatarListener)
        symbolTracker = null
        myLocationSymbol = null
        map = null
        mapView.onDestroy()
    }

    // isReady reports whether the map has loaded and can show friends.
    fun isReady(): Boolean {
        return symbolTracker != null
    }

    override fun onMapReady(map: MapLibreMap) {
        this.map = map
        var mapStyle = LIGHT_MAP_STYLE
        if (Utils.isNightMode(ctx)) {
            mapStyle = DARK_MAP_STYLE
        }
        map.setStyle(mapStyle) { style -> onStyleLoaded(map, style) }
        val pos = Prefs.get(ctx).cameraPosition
        if (pos != null) {
            map.moveCamera(CameraUpdateFactory.newCameraPosition(pos))
        }
        map.addOnFlingListener {
            if (!isFlyingCameraToMyLocation) {
                following.longValue = FOLLOW_NOBODY
            }
        }
    }

    private fun onStyleLoaded(map: MapLibreMap, style: Style) {
        if (this.map == null) {
            // destroy was called while the style was loading.
            return
        }
        val gjOpts = GeoJsonOptions().withTolerance(0.05f)
        val sm = SymbolManager(mapView, map, style, null, null, gjOpts)
        sm.addClickListener(this)
        sm.iconAllowOverlap = true
        sm.textAllowOverlap = true
        symbolTracker = FriendSymbolTracker(sm, map, style)
        myLocationSymbol = MyLocationSymbol(sm, map, style)

        // This listener is added after the SymbolManager's click listener, so a click on a marker
        // isn't also handled as a click on the map.
        // https://github.com/mapbox/mapbox-gl-native/issues/15718#issuecomment-983202888
        map.addOnMapClickListener {
            following.longValue = FOLLOW_NOBODY
            val tracker = symbolTracker
            if (tracker != null) {
                tracker.hideErrorCircle()
            }
            listener.onMapClicked()
            false // don't intercept the event
        }

        // The friends' markers are added once the style has loaded, because they go into
        // symbolTracker.
        App.runInBackground {
            val db = DB.get()
            for (f in db.getFriends()) {
                val location = db.getFriendLocation(f.id)
                if (location != null) {
                    addMarker(f, location)
                }
            }
        }
    }

    @WorkerThread
    private fun addMarker(friend: FriendRecord, loc: FriendLocation) {
        val user = friend.user
        if (user == null) {
            return
        }
        val icon = friendMarkerBitmap(ctx, user.username)
        App.runOnUiThread {
            val tracker = symbolTracker
            if (tracker != null) {
                tracker.put(ctx, icon, friend, loc)
            }
        }
    }

    // followMe moves the camera to this device and makes it follow this device.
    @UiThread
    fun followMe() {
        following.longValue = FOLLOW_ME
        flyCameraToMyLocation()
    }

    /**
     * selectFriend makes the camera follow a friend and returns the friend's location, or null
     * if the friend isn't on the map. If alreadyShown is true, it only centers the camera on the
     * friend.
     */
    @UiThread
    fun selectFriend(friendId: Long, alreadyShown: Boolean): FriendLocation? {
        val tracker = symbolTracker
        val m = map
        if (tracker == null || m == null) {
            return null
        }
        val fs = tracker.get(friendId)
        if (fs == null) {
            return null
        }

        if (alreadyShown) {
            following.longValue = friendId
            m.animateCamera(CameraUpdateFactory.newLatLng(fs.getLatLng()))
            return fs.getLocation()
        }

        val prev = tracker.get(following.longValue)
        if (prev != null) {
            prev.setErrorCircleVisible(false)
        }

        following.longValue = friendId
        val zoom = max(m.cameraPosition.zoom, Constants.DEFAULT_ZOOM_LEVEL.toDouble())
        val cp = CameraPosition.Builder()
            .target(fs.getLatLng())
            .zoom(zoom)
            .bearing(0.0)
            .tilt(0.0)
            .build()
        m.animateCamera(CameraUpdateFactory.newCameraPosition(cp))
        fs.setErrorCircleVisible(true)
        return fs.getLocation()
    }

    override fun onAnnotationClick(symbol: Symbol): Boolean {
        val me = myLocationSymbol
        if (me != null && symbol == me.getSymbol()) {
            listener.onMyLocationClicked()
            return true
        }

        val tracker = symbolTracker
        val m = map
        if (tracker == null || m == null) {
            return true
        }
        val fs = tracker.get(symbol)
        if (fs == null) {
            // what did we click on?
            return true
        }

        if (following.longValue != fs.friendId) {
            val prev = tracker.get(following.longValue)
            if (prev != null) {
                prev.setErrorCircleVisible(false)
            }
        }
        following.longValue = fs.friendId
        m.animateCamera(CameraUpdateFactory.newLatLng(fs.getLatLng()))
        fs.setErrorCircleVisible(true)
        listener.onFriendClicked(fs.friendId, fs.getLocation())
        return true
    }

    // onFriendLocationUpdated moves the friend's marker, adding it if needed, and moves the
    // camera with the friend if it follows them.
    @UiThread
    fun onFriendLocationUpdated(loc: FriendLocation) {
        val tracker = symbolTracker
        if (tracker != null) {
            val fs = tracker.get(loc.friendId)
            if (fs != null) {
                fs.updateLocation(loc)
            } else {
                App.runInBackground {
                    val friend = DB.get().getFriendById(loc.friendId)
                    if (friend != null) {
                        addMarker(friend, loc)
                    }
                }
            }
        }

        val m = map
        if (following.longValue == loc.friendId && m != null) {
            m.animateCamera(CameraUpdateFactory.newLatLng(LatLng(loc.latitude, loc.longitude)))
        }
    }

    // removeFriend removes the friend's marker and stops following the friend.
    @UiThread
    fun removeFriend(friendId: Long) {
        if (following.longValue == friendId) {
            following.longValue = FOLLOW_NOBODY
        }
        val tracker = symbolTracker
        if (tracker != null) {
            tracker.removeFriend(friendId)
        }
    }

    @UiThread
    fun onMyLocationChanged(location: Location) {
        val me = myLocationSymbol
        if (me == null) {
            return
        }
        me.updateLocation(ctx, location)

        val m = map
        if (following.longValue == FOLLOW_ME && m != null && !isFlyingCameraToMyLocation) {
            m.animateCamera(CameraUpdateFactory.newLatLng(LatLng(location.latitude, location.longitude)))
        }
    }

    // saveCamera stores the camera position, which the map restores when it's created again.
    @UiThread
    fun saveCamera() {
        val m = map
        if (m != null) {
            Prefs.get(ctx).cameraPosition = m.cameraPosition
        }
    }

    private fun flyCameraToMyLocation() {
        val m = map
        val me = myLocationSymbol
        if (m == null || me == null) {
            return
        }
        val ll = me.getLatLng()
        if (ll == null) {
            return
        }

        val zoom = max(m.cameraPosition.zoom, Constants.DEFAULT_ZOOM_LEVEL.toDouble())
        val cp = CameraPosition.Builder()
            .zoom(zoom)
            .target(ll)
            .bearing(0.0)
            .tilt(0.0)
            .build()
        isFlyingCameraToMyLocation = true
        m.animateCamera(CameraUpdateFactory.newCameraPosition(cp), object : MapLibreMap.CancelableCallback {
            override fun onCancel() {
                isFlyingCameraToMyLocation = false
            }

            override fun onFinish() {
                isFlyingCameraToMyLocation = false
            }
        })
    }

    @WorkerThread
    private fun updateAvatar(username: String) {
        val db = DB.get()
        val user = db.getUser(username)
        if (user == null) {
            L.w("FriendsMap.updateAvatar for a user we don't know about: $username")
            return
        }
        val friend = db.getFriendByUserId(user.id)
        if (friend == null) {
            return
        }
        val icon = friendMarkerBitmap(ctx, username)
        App.runOnUiThread {
            val tracker = symbolTracker
            if (tracker != null) {
                val s = tracker.get(friend.id)
                if (s != null) {
                    s.onAvatarUpdated(icon)
                }
            }
        }
    }
}

// FriendsMapView shows the map and forwards the screen's lifecycle events to its MapView.
@Composable
fun FriendsMapView(friendsMap: FriendsMap, modifier: Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(friendsMap, lifecycle) {
        val observer = MapLibreMapLifecycleObserver(friendsMap.mapView)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // When the map leaves the composition, the lifecycle can stop later or not at all,
            // so the MapView is paused and stopped here.
            val state = lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.RESUMED)) {
                friendsMap.mapView.onPause()
            }
            if (state.isAtLeast(Lifecycle.State.STARTED)) {
                friendsMap.mapView.onStop()
            }
        }
    }
    AndroidView(factory = { friendsMap.mapView }, modifier = modifier)
}
