package xyz.zood.george.database

import org.junit.Assert.assertEquals
import org.junit.Test

// FriendLocationTest tests getAccuracyRadiusInPixels, which sizes a friend's accuracy circle on
// the map. Accuracy is optional in a location message, so a location without it must not throw.
class FriendLocationTest {

    private fun location(latitude: Double, accuracy: Float?): FriendLocation {
        return FriendLocation(1, latitude, 0.0, 0, accuracy, null, null, MovementType.Stationary, null, null)
    }

    @Test
    fun noAccuracyMeansNoCircle() {
        assertEquals(0f, location(51.5, null).getAccuracyRadiusInPixels(15.0), 0f)
    }

    @Test
    fun nonsenseAccuracyMeansNoCircle() {
        assertEquals(0f, location(51.5, 0f).getAccuracyRadiusInPixels(15.0), 0f)
        assertEquals(0f, location(51.5, -20f).getAccuracyRadiusInPixels(15.0), 0f)
    }

    @Test
    fun radiusFollowsTheZoom() {
        // At the equator, zoom 0 is 156543.03392 meters per pixel, and each zoom level halves it.
        val loc = location(0.0, 100f)
        assertEquals(100.0 / 156543.03392, loc.getAccuracyRadiusInPixels(0.0).toDouble(), 1e-9)
        // At zoom 15: 4.777 meters per pixel, so 100 meters is about 20.9 pixels.
        assertEquals(20.93, loc.getAccuracyRadiusInPixels(15.0).toDouble(), 0.01)
    }
}
