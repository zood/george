package xyz.zood.george

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import xyz.zood.george.map.friendMarkerBitmap
import xyz.zood.george.ui.letterColors

// MarkerIconsTest checks the map marker for a user without an avatar photo: a circle in their
// letter color, transparent outside it.
@RunWith(AndroidJUnit4::class)
class MarkerIconsTest {

    @Test
    fun letterMarker() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        // No avatar file exists for this name, so it gets a letter marker.
        val username = "markericontest"
        val bitmap = friendMarkerBitmap(ctx, username)
        val size = ctx.resources.getDimensionPixelSize(R.dimen.thirtySix)
        assertEquals(size, bitmap.width)
        assertEquals(size, bitmap.height)

        val colors = letterColors(username)
        // Inside the circle, away from the letter: the background color.
        assertEquals(colors.background, bitmap.getPixel(size / 2, size / 10))
        // The corners are outside the circle.
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(size - 1, size - 1))
    }
}
