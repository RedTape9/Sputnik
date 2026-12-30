package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Checks what a finger and a screen reader need: large enough targets and a name for every control. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h891dp")
class AccessibilityTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://a.example/live", "MP3", 128)
    private val one = Station("1", "Radio Eins", "DE", "de", listOf(stream, stream.copy(url = "https://a.example/aac", codec = "AAC+", kbps = 64)), tags = listOf("pop"), popularity = 9)
    private val two = Station("2", "Radio Zwei", "DE", "de", listOf(stream.copy(url = "https://b.example/live")), tags = listOf("pop"), popularity = 5)
    private val playing = Playback(
        stationId = "1", title = "Radio Eins", station = one, stream = stream, active = true, canSkip = true,
        track = Track("Miles Davis", "So What"), connection = Connection(true),
        listened = ListeningHistory().record(two, 1),
    )

    private fun show(playback: Playback) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one, two), Dispatchers.Unconfined)
        model.setFilters(Filters(minimum = 96))
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}) }
    }

    private fun SemanticsNode.name(): String =
        (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").trim()

    private fun assertUsable(screen: String) {
        val minimum = with(compose.density) { 48.dp.roundToPx() }
        val controls = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("$screen has no controls", controls.isNotEmpty())
        // A control scrolled partly out of view reports only its visible part, so it is measured when fully shown.
        val shown = controls.filter { it.boundsInRoot.height >= it.size.height && it.boundsInRoot.width >= it.size.width }
        val small = shown.map { it to it.touchBoundsInRoot }
            .filter { (_, touch) -> touch.width < minimum || touch.height < minimum }
            .map { (node, touch) -> "${node.name().ifEmpty { "?" }} ${touch.width.toInt()}x${touch.height.toInt()}px" }
        assertEquals("$screen: touch targets below 48 dp ($minimum px)", emptyList<String>(), small)
        val nameless = controls.filter { it.name().isEmpty() }.map { "at ${it.positionInRoot}" }
        assertEquals("$screen: controls without a name for screen readers", emptyList<String>(), nameless)
    }

    @Test fun startScreenControlsAreLargeEnoughAndNamed() {
        show(playing)
        assertUsable("start screen")
    }

    @Test fun playerControlsAreLargeEnoughAndNamed() {
        show(playing)
        compose.onNodeWithTag("expandPlayer").performClick()
        assertUsable("player")
    }

    @Test fun settingsMenuEntriesAreLargeEnoughAndNamed() {
        show(Playback())
        compose.onNodeWithTag("placeStart").performClick()
        compose.onNodeWithTag("settings").performClick()
        assertUsable("settings menu")
    }

    @Test fun everyPageOfTheAppIsUsable() {
        show(playing)
        for (page in listOf("placeSearch", "placeLibrary", "libraryPodcasts", "placeStart", "startRadio", "startPodcasts")) {
            compose.onNodeWithTag(page).performClick()
            assertUsable(page)
        }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        assertUsable("more")
    }

    @Test fun stateIsAlsoSpokenAsText() {
        show(playing.copy(active = false, blocked = Block.WIFI_ONLY))
        compose.onNodeWithText("Warte auf WLAN", substring = true).assertExists()
    }
}
