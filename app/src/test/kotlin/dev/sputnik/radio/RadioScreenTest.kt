package dev.sputnik.radio

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class RadioScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val low = Stream("https://example.org/a", "AAC", 96, hls = true)
    private val high = Stream("https://example.org/b", "MP3", 320)
    private val radio = Station("1", "Radio One", "DE", "de", listOf(low, high))
    private val other = Station("2", "Test FM", "GB", "en", listOf(low))

    private fun model(api: StationCatalog = StationCatalog { listOf(other) }) =
        RadioModel(api, LocalFavorites(context), listOf(radio), Dispatchers.Unconfined)

    @Test fun changingQualityControlsWhichStreamStarts() {
        var played: Stream? = null
        val model = model()
        compose.setContent {
            RadioScreen(model, Playback(), { _, stream -> played = stream }, {}, {}, {})
        }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").performClick()
        compose.onNodeWithTag("min-192").performClick()
        compose.onNodeWithTag("apply").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio One"))
        compose.onNodeWithText("Radio One").performClick()
        compose.runOnIdle { assertEquals(high, played) }
    }

    @Test fun savedStationsRemainPlayableAfterRestartAndDirectoryFailure() {
        val first = model()
        first.findOnline()
        assertTrue(first.state.value.visible.contains(other))
        first.toggleFavorite(other)
        val next = model(StationCatalog { throw IOException() })
        next.findOnline()
        assertTrue(next.state.value.failed)
        next.showFavorites(true)
        assertEquals(listOf(other), next.state.value.visible)
        next.toggleFavorite(other)
        assertTrue(next.state.value.visible.isEmpty())
    }

    @Test fun selectingGermanInTheMenuDoesNotFilterTheStations() {
        var tag = ""
        val model = model()
        compose.setContent {
            RadioScreen(model, Playback(), { _, _ -> }, {}, {}, { tag = it })
        }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("language").performScrollTo().performClick()
        compose.onNodeWithText("Deutsch").performClick()
        compose.runOnIdle {
            assertEquals("de", tag)
            assertEquals(listOf(radio), model.state.value.visible)
        }
    }

    @Test fun radioMetadataAndHlsTypeArePassedToMedia3() {
        val item = radio.mediaItem(low)
        assertEquals(Uri.parse(low.url), item.localConfiguration?.uri)
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        assertEquals("Radio One", item.mediaMetadata.title)
        // Other streams name their audio type, which a TV or speaker needs before it can play them.
        assertEquals(high.mediaType(), radio.mediaItem(high).localConfiguration?.mimeType)
    }

    @Test fun clearReturnsToFeaturedAfterAnEmptyQueryDirectorySearch() {
        val model = model()
        compose.setContent {
            RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {})
        }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithContentDescription("Search Radio Browser").performClick()
        compose.onNodeWithText("Test FM").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio One"))
        compose.onNodeWithText("Radio One").assertIsDisplayed()
    }

    @Test fun savingFromFilteredResultsPreservesOtherVariants() {
        val model = model()
        model.setFilters(Filters(minimum = 192))
        model.toggleFavorite(model.state.value.visible.single())
        model.setFilters(Filters())
        model.showFavorites(true)
        assertEquals(listOf(low, high), model.state.value.visible.single().streams)
    }

    @Test fun streamSelectionUsesTheRequestedVariant() {
        val model = model()
        var played: Stream? = null
        compose.setContent {
            RadioScreen(model, Playback(), { _, stream -> played = stream }, {}, {}, {})
        }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio One"))
        compose.onNodeWithText("Radio One").performClick()
        compose.onNodeWithText("96 kbit/s", substring = true).performClick()
        compose.runOnIdle { assertEquals(low, played) }
    }

    @Test fun networkSettingsAllowAMobileCapIndependentlyOfWifi() {
        val model = model()
        var command: Command? = null
        compose.setContent {
            RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, { if (it is Command.Network) command = it })
        }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("network").performScrollTo().performClick()
        compose.onNodeWithTag("mobile-128").performScrollTo().performClick()
        compose.onNodeWithTag("saveNetwork").performClick()
        compose.runOnIdle {
            assertEquals(Command.Network(Profiles(mobile = Profile(limit = 128))), command)
        }
    }

    @Test fun expandedPlayerExposesSkipAndTimerActions() {
        val model = model()
        val commands = mutableListOf<Command>()
        val state = Playback(stationId = "1", title = "Radio One", station = radio, stream = high, canSkip = true)
        compose.setContent {
            RadioScreen(model, state, { _, _ -> }, {}, {}, {}, commands::add)
        }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("next").performScrollTo().performClick()
        compose.onNodeWithTag("timer").performScrollTo().performClick()
        compose.onNodeWithTag("sleep-30").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Command.Skip(1), Command.Sleep(1_800_000)), commands)
        }
    }
}
