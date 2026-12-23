package xyz.zood.george.map

import android.animation.ValueAnimator
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.plugins.annotation.Symbol
import org.maplibre.android.plugins.annotation.SymbolManager
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

private const val MOVE_DURATION_MS = 500L

// animateSymbolTo moves a symbol, such as an avatar or this device's dot, to pos in 500ms.
fun animateSymbolTo(sm: SymbolManager, symbol: Symbol, pos: LatLng) {
    val start = symbol.latLng
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = MOVE_DURATION_MS
    animator.addUpdateListener { a ->
        val f = a.animatedValue as Float
        val lat = start.latitude + (pos.latitude - start.latitude) * f
        val lng = start.longitude + (pos.longitude - start.longitude) * f
        symbol.latLng = LatLng(lat, lng)
        sm.update(symbol)
    }
    animator.start()
}

// animatePointTo moves the point of a GeoJSON source, such as an accuracy circle's center, from
// start to end in 500ms.
fun animatePointTo(src: GeoJsonSource, start: Point, end: Point) {
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = MOVE_DURATION_MS
    animator.addUpdateListener { a ->
        val f = a.animatedValue as Float
        val lat = start.latitude() + (end.latitude() - start.latitude()) * f
        val lng = start.longitude() + (end.longitude() - start.longitude()) * f
        src.setGeoJson(Feature.fromGeometry(Point.fromLngLat(lng, lat)))
    }
    animator.start()
}
