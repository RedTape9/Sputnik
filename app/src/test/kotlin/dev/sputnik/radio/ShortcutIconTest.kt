package dev.sputnik.radio

import android.content.Context
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShortcutIconTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station("1", "Radio Rocks", "UA", "uk", listOf(Stream("https://one.example/live", "MP3", 128)))
    private fun logo(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    @Test fun theShortcutShowsTheStationsLogoLargeOnWhite() {
        val icon = stationIcon(station, logo(100, 100))
        assertEquals(Color.RED, icon.getPixel(icon.width / 2, icon.height / 2))
        assertEquals(Color.WHITE, icon.getPixel(4, 4))
        val row = (0 until icon.width).count { icon.getPixel(it, icon.height / 2) == Color.RED }
        // More than half of the side, yet inside the part every home screen keeps visible.
        assertTrue("logo is $row of ${icon.width} wide", row > icon.width * 0.55 && row < icon.width * 0.67)
    }

    @Test fun aWideLogoKeepsItsProportions() {
        val icon = stationIcon(station, logo(200, 50))
        val wide = (0 until icon.width).count { icon.getPixel(it, icon.height / 2) == Color.RED }
        val tall = (0 until icon.height).count { icon.getPixel(icon.width / 2, it) == Color.RED }
        assertEquals(4f, wide / tall.toFloat(), 0.2f)
    }

    @Test fun aStationWithoutALogoGetsItsLettersOnItsOwnColour() {
        val icon = stationIcon(station, null)
        val colours = shortcutTints.let { it[tint(station.name, it.size)] }
        assertEquals(colours.container.toArgb(), icon.getPixel(4, 4))
        val lettered = (0 until icon.width).any { icon.getPixel(it, icon.height / 2) == colours.content.toArgb() }
        assertTrue(lettered)
    }

    @Test fun pinningAsksTheHomeScreenForAShortcutWithTheStationsPictureAndName() {
        val asked = CountDownLatch(1)
        StationShortcuts.pin(context, station) { _, _ -> logo(64, 64).also { asked.countDown() } }
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        val manager = context.getSystemService(ShortcutManager::class.java)
        var pinned = manager.pinnedShortcuts.firstOrNull()
        for (attempt in 1..50) { if (pinned != null) break; Thread.sleep(40); pinned = manager.pinnedShortcuts.firstOrNull() }
        assertEquals("Radio Rocks", pinned?.shortLabel.toString())
        assertEquals("station-1", pinned?.id)
    }
}
