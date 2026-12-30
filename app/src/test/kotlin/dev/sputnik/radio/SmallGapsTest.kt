package dev.sputnik.radio

import android.content.Context
import android.content.pm.ShortcutManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class SmallGapsTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val high = Stream("https://a.example/high", "MP3", 320)
    private val low = Stream("https://a.example/low", "MP3", 64)
    private val both = Station("a", "Radio Both", "DE", "de", listOf(high, low))
    private val loud = Station("b", "Radio Loud", "DE", "de", listOf(high))
    private val capped = Playback(connection = Connection(wifi = false), profiles = Profiles(mobile = Profile(limit = 128)))

    private fun model(vararg stations: Station) =
        RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), stations.toList(), Dispatchers.Unconfined)

    @Test fun aStationAboveTheLimitIsExplainedBeforeAnythingStarts() {
        var played = false
        var settings = 0
        compose.setContent { RadioScreen(model(loud), capped, { _, _ -> played = true }, {}, {}, {}, { settings++ }) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio Loud"))
        compose.onNodeWithText("Radio Loud").performClick()
        compose.onNodeWithTag("limitConflict").assertTextContains("128 kbit/s", substring = true)
        compose.onNodeWithTag("variant-320").assertIsNotEnabled()
        assertFalse(played)
        compose.onNodeWithTag("openLimit").performClick()
        compose.onNodeWithTag("saveNetwork").assertExists()
    }

    @Test fun onlyStreamsWithinTheLimitCanBeChosen() {
        var chosen: Stream? = null
        compose.setContent { RadioScreen(model(both), capped, { _, stream -> chosen = stream }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio Both"))
        compose.onNodeWithText("Radio Both").performClick()
        compose.onNodeWithTag("limitConflict").assertExists()
        compose.onNodeWithTag("variant-320").assertIsNotEnabled()
        compose.onNodeWithTag("variant-64").performClick()
        compose.runOnIdle { assertEquals(low, chosen) }
    }

    @Test fun withoutALimitNothingIsExplainedAndASingleStreamStartsAtOnce() {
        var played = false
        compose.setContent { RadioScreen(model(loud), Playback(connection = Connection(true)), { _, _ -> played = true }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio Loud"))
        compose.onNodeWithText("Radio Loud").performClick()
        compose.runOnIdle { assertTrue(played) }
        compose.onNodeWithTag("limitConflict").assertDoesNotExist()
    }

    private fun playing(detected: Int?) = Playback(
        stationId = "b", title = "Radio Loud", station = loud, stream = high, active = true,
        connection = Connection(true), detectedKbps = detected,
    )

    @Test fun theMeasuredBitrateIsShownAsAnEstimateOrAsUnknown() {
        compose.setContent { RadioScreen(model(loud), playing(256), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("quality").performScrollTo().performClick()
        compose.onNodeWithTag("detected").assertTextEquals("Detected: ≈ 256 kbit/s")
    }

    @Test fun withoutAMeasurementTheAppSaysUnknownInsteadOfNothing() {
        compose.setContent { RadioScreen(model(loud), playing(null), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("quality").performScrollTo().performClick()
        compose.onNodeWithTag("detected").assertTextEquals("Detected: unknown")
    }

    @Test fun theFirstFavoritesBecomeQuickActionsThatStartTheirStation() {
        val favorites = (1..6).map { Station("s$it", "Radio $it", "DE", "de", listOf(low)) }
        StationShortcuts.publish(context, favorites)
        val shortcuts = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts
        assertEquals(listOf("Radio 1", "Radio 2", "Radio 3", "Radio 4"), shortcuts.map { it.shortLabel.toString() })
        val intent = shortcuts.first().intent!!
        assertEquals(PLAY_STATION, intent.action)
        assertEquals("s1", intent.getStringExtra(STATION_ID))
        StationShortcuts.publish(context, emptyList())
        assertTrue(context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.isEmpty())
    }
}
