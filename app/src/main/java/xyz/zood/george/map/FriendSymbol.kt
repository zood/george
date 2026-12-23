package xyz.zood.george.map

import android.content.Context
import android.graphics.Bitmap
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.plugins.annotation.Symbol
import org.maplibre.android.plugins.annotation.SymbolManager
import org.maplibre.android.plugins.annotation.SymbolOptions
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import xyz.zood.george.R
import xyz.zood.george.database.FriendLocation
import xyz.zood.george.database.FriendRecord
import java.time.Instant
import java.util.Locale

// FriendSymbol is a friend's marker on the map: their avatar at their location, and a circle for
// the location's accuracy, which shows while the friend is selected.
class FriendSymbol(
    ctx: Context,
    icon: Bitmap,
    private val map: MapLibreMap,
    private val symbolManager: SymbolManager,
    private val style: Style,
    friend: FriendRecord,
    private var currentLocation: FriendLocation,
) : MapLibreMap.OnCameraMoveListener {

    val friendId: Long = friend.id
    private val avatar: Symbol
    private val circleSrc: GeoJsonSource
    private val errCircle: CircleLayer
    // Each new avatar gets a new image name, so the map can't show the old image.
    private var avatarImageName = imageName(friend.id)
    private var lastZoom = map.zoom

    init {
        // the avatar symbol
        style.addImage(avatarImageName, icon)
        val so = SymbolOptions()
            .withLatLng(LatLng(currentLocation.latitude, currentLocation.longitude))
            .withIconImage(avatarImageName)
            .withDraggable(false)
        avatar = symbolManager.create(so)

        // the accuracy circle
        val pt = Point.fromLngLat(currentLocation.longitude, currentLocation.latitude)
        val srcId = String.format(Locale.US, "friend-%d-err-circle-source", friendId)
        circleSrc = GeoJsonSource(srcId, Feature.fromGeometry(pt))
        style.addSource(circleSrc)
        val layerId = String.format(Locale.US, "friend-%d-circle-layer", friendId)
        errCircle = CircleLayer(layerId, srcId)
        errCircle.setProperties(
            PropertyFactory.circleColor(ctx.getColor(R.color.error_circle_fill)),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
            PropertyFactory.circleRadius(currentLocation.getAccuracyRadiusInPixels(map.zoom)),
            PropertyFactory.visibility(Property.NONE),
        )
        errCircle.circleRadiusTransition = TransitionOptions(0, 0, true)
        style.addLayerBelow(errCircle, symbolManager.layerId)

        map.addOnCameraMoveListener(this)
    }

    // deleteSymbol removes the friend's marker from the map.
    fun deleteSymbol() {
        map.removeOnCameraMoveListener(this)
        style.removeLayer(errCircle)
        symbolManager.delete(avatar)
        style.removeSource(circleSrc)
        style.removeImage(avatarImageName)
    }

    fun getLatLng(): LatLng {
        return avatar.latLng
    }

    fun getLocation(): FriendLocation {
        return currentLocation
    }

    fun getSymbol(): Symbol {
        return avatar
    }

    fun onAvatarUpdated(icon: Bitmap) {
        val newImageName = imageName(friendId)
        style.addImage(newImageName, icon)
        avatar.iconImage = newImageName
        style.removeImage(avatarImageName)
        avatarImageName = newImageName
        symbolManager.update(avatar)
    }

    fun setErrorCircleVisible(show: Boolean) {
        var visibility = Property.NONE
        if (show) {
            visibility = Property.VISIBLE
        }
        errCircle.setProperties(PropertyFactory.visibility(visibility))
    }

    fun updateLocation(l: FriendLocation) {
        val lastPoint = Point.fromLngLat(currentLocation.longitude, currentLocation.latitude)
        currentLocation = l
        animateSymbolTo(symbolManager, avatar, LatLng(l.latitude, l.longitude))
        animatePointTo(circleSrc, lastPoint, Point.fromLngLat(l.longitude, l.latitude))
        errCircle.setProperties(PropertyFactory.circleRadius(l.getAccuracyRadiusInPixels(map.zoom)))
    }

    // onCameraMove resizes the accuracy circle, which is in meters, for the new zoom.
    override fun onCameraMove() {
        if (map.zoom == lastZoom) {
            return
        }
        lastZoom = map.zoom
        errCircle.setProperties(PropertyFactory.circleRadius(currentLocation.getAccuracyRadiusInPixels(lastZoom)))
    }

    override fun toString(): String {
        return friendId.toString()
    }
}

private fun imageName(friendId: Long): String {
    return String.format(Locale.US, "friend-%d-%d", friendId, Instant.now().nano)
}

// FriendSymbolTracker holds the FriendSymbols on the map, by friend id.
class FriendSymbolTracker(private val sm: SymbolManager, private val map: MapLibreMap, private val style: Style) {

    private val idToSymbol = HashMap<Long, FriendSymbol>()

    fun clear() {
        idToSymbol.clear()
    }

    fun get(friendId: Long): FriendSymbol? {
        return idToSymbol[friendId]
    }

    fun get(symbol: Symbol): FriendSymbol? {
        for (s in idToSymbol.values) {
            if (s.getSymbol() == symbol) {
                return s
            }
        }
        return null
    }

    fun hideErrorCircle() {
        for (fs in idToSymbol.values) {
            fs.setErrorCircleVisible(false)
        }
    }

    // put adds a friend's marker to the map, unless it's already there, and returns it.
    fun put(ctx: Context, icon: Bitmap, f: FriendRecord, l: FriendLocation): FriendSymbol {
        val existing = idToSymbol[f.id]
        if (existing != null) {
            return existing
        }
        val fs = FriendSymbol(ctx, icon, map, sm, style, f, l)
        idToSymbol[f.id] = fs
        return fs
    }

    fun removeFriend(friendId: Long) {
        val fs = idToSymbol[friendId]
        if (fs == null) {
            return
        }
        fs.deleteSymbol()
        idToSymbol.remove(friendId)
    }
}
