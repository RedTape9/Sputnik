package dev.sputnik.radio

import android.content.Context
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
@Config(sdk = [35])
class WideLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stations = (1..30).map { Station("s$it", "Radio $it", "DE", "de", listOf(Stream("https://s$it.example/live", "MP3", 128))) }
    private val playing = Playback(stationId = "s1", title = "Radio 1", station = stations[0], stream = stations[0].streams[0], active = true)

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), stations, Dispatchers.Unconfined)

    @Test @Config(qualifiers = "en-w1280dp-h800dp-land")
    fun onAWideWindowSearchAndStationsStandSideBySide() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        val overview = compose.onNodeWithTag("overview").fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("stations").fetchSemanticsNode().boundsInRoot
        assertTrue(overview.right <= list.left)
        compose.onNodeWithTag("settings").assertIsDisplayed()
        compose.onNodeWithText("Radio 2").assertIsDisplayed()
        compose.onNodeWithTag("expandPlayer").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-port")
    fun onAPhoneEverythingStaysInOneColumn() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("overview").assertDoesNotExist()
        compose.onNodeWithTag("stations").assertExists()
        compose.onNodeWithTag("settings").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w891dp-h411dp-land")
    fun inLandscapeThePlayerShowsPauseWithoutScrolling() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerFavorite").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Pause").onLast().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-port")
    fun farDownTheListOneTapLeadsBackToTheTop() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("toTop").assertDoesNotExist()
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio 29"))
        compose.onNodeWithTag("listSwitch").assertDoesNotExist()
        compose.onNodeWithTag("toTop").assertIsDisplayed().performClick()
        compose.onNodeWithTag("listSwitch").assertIsDisplayed()
        compose.onNodeWithTag("toTop").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en-w1280dp-h800dp-land")
    fun onAWideWindowTheButtonBringsTheStationListBackToItsStart() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio 29"))
        compose.onNodeWithTag("toTop").performClick()
        compose.onNodeWithText("Radio 2").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w1280dp-h800dp-land")
    fun closingAStationCardKeepsTheSearchAndThePlaceInTheList() {
        val model = model()
        compose.setContent { RadioScreen(model, playing, { _, _ -> }, {}, {}, {}) }
        model.setQuery("Radio 2")
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio 29"))
        model.showCard(stations[28])
        compose.onNodeWithTag("cardName").assertExists()
        model.closeCard()
        compose.onNodeWithText("Radio 29").assertIsDisplayed()
        assertEquals("Radio 2", model.state.value.filters.query)
    }
}
