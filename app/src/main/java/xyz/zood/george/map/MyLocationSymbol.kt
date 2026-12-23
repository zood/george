package xyz.zood.george.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Location
import androidx.core.content.ContextCompat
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
import xyz.zood.george.Utils
import kotlin.math.cos
import kotlin.math.pow

// MyLocationSymbol is this device's location on the map: a blue dot and a circle for the
// location's accuracy. It appears with the first location update.
class MyLocationSymbol(
    private val symbolManager: SymbolManager,
    private val map: MapLibreMap,
    private val style: Style,
) : MapLibreMap.OnCameraMoveListener {

    private var dot: Symbol? = null
    private var circleSource: GeoJsonSource? = null
    private var errCircle: CircleLayer? = null
    private var lastLocation: Location? = null
    private var lastZoom = map.zoom

    // getLatLng returns the dot's location, or null before the first location update.
    fun getLatLng(): LatLng? {
        val d = dot
        if (d == null) {
            return null
        }
        return d.latLng
    }

    fun getSymbol(): Symbol? {
        return dot
    }

    fun updateLocation(ctx: Context, l: Location) {
        val d = dot
        val src = circleSource
        val circle = errCircle
        val last = lastLocation
        if (d == null || src == null || circle == null || last == null) {
            createSymbol(ctx, l)
            return
        }
        val lastPoint = Point.fromLngLat(last.longitude, last.latitude)
        lastLocation = l
        animateSymbolTo(symbolManager, d, LatLng(l.latitude, l.longitude))
        animatePointTo(src, lastPoint, Point.fromLngLat(l.longitude, l.latitude))
        circle.setProperties(PropertyFactory.circleRadius(accuracyInPixels(l)))
    }

    private fun createSymbol(ctx: Context, location: Location) {
        lastLocation = location

        style.addImage("my-blue-dot-symbol", blueDotBitmap(ctx))
        val so = SymbolOptions()
            .withLatLng(LatLng(location.latitude, location.longitude))
            .withIconImage("my-blue-dot-symbol")
            .withDraggable(false)
        dot = symbolManager.create(so)

        val pt = Point.fromLngLat(location.longitude, location.latitude)
        val src = GeoJsonSource("my-error-circle-source", Feature.fromGeometry(pt))
        style.addSource(src)
        circleSource = src
        val circle = CircleLayer("my-error-circle-layer-id", "my-error-circle-source")
        circle.setProperties(
            PropertyFactory.circleColor(Color.parseColor("#8032b6f4")),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
            PropertyFactory.circleRadius(accuracyInPixels(location)),
        )
        circle.circleRadiusTransition = TransitionOptions(0, 0, true)
        style.addLayerBelow(circle, symbolManager.layerId)
        errCircle = circle

        // The circle exists now, so camera moves can resize it.
        map.addOnCameraMoveListener(this)
    }

    // accuracyInPixels converts the location's accuracy from meters to pixels at the current
    // zoom. https://groups.google.com/g/google-maps-js-api-v3/c/hDRO4oHVSeM/m/osOYQYXg2oUJ
    private fun accuracyInPixels(l: Location): Float {
        val metersPerPixel = 156543.03392 * cos(l.latitude * Math.PI / 180) / 2.0.pow(map.zoom)
        return (l.accuracy / metersPerPixel).toFloat()
    }

    override fun onCameraMove() {
        if (map.zoom == lastZoom) {
            return
        }
        lastZoom = map.zoom
        val circle = errCircle
        val last = lastLocation
        if (circle != null && last != null) {
            circle.setProperties(PropertyFactory.circleRadius(accuracyInPixels(last)))
        }
    }
}

// blueDotBitmap draws the dot for this device's location: a white disc with a soft shadow and a
// Zood blue center.
private fun blueDotBitmap(ctx: Context): Bitmap {
    val size = Utils.dpsToPix(ctx, 24)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2.0f

    val white = Paint()
    white.style = Paint.Style.FILL
    white.color = Color.WHITE
    white.isAntiAlias = true
    white.setShadowLayer(3f, 0f, 1f, 0x33000000)
    canvas.drawCircle(c, c, Utils.dpsToPix(ctx, 24) / 2.0f, white)

    val blue = Paint()
    blue.style = Paint.Style.FILL
    blue.color = ContextCompat.getColor(ctx, R.color.zood_blue)
    blue.isAntiAlias = true
    canvas.drawCircle(c, c, Utils.dpsToPix(ctx, 10) / 2.0f, blue)
    return bitmap
}
