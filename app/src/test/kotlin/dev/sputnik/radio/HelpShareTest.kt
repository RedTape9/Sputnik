package dev.sputnik.radio

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class HelpShareTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://live.example/one.mp3", "MP3", 128)
    private val official = Station("official:one.example/live", "Radio One", "DE", "de", listOf(stream))
    private val custom = Station("custom:https://my.example/live", "Mine", "", "", listOf(Stream("https://my.example/live", "MP3", 128)))
    private val jazz = Station("j", "Jazz Lounge", "DE", "de", listOf(stream.copy(url = "https://j.example/live")))

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(official), Dispatchers.Unconfined)
    private fun playing(station: Station) = Playback(stationId = station.id, title = station.name, station = station, stream = station.streams.first(), active = true)

    @Test fun playingStationIsSharedAsTextThroughTheSystemSheet() {
        compose.setContent { RadioScreen(model(), playing(official), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("shareStation").performScrollTo().performClick()
        val chooser = shadowOf(context as Application).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("Radio One\nhttps://live.example/one.mp3", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("text/plain", send.type)
    }

    @Test fun privateStationOffersNoSharing() {
        compose.setContent { RadioScreen(model(), playing(custom), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("shareStation").assertDoesNotExist()
    }

    @Test fun helpAnswersCommonQuestionsInTheAppLanguage() {
        compose.setContent { RadioScreen(model(), Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("help").performScrollTo().performClick()
        compose.onNodeWithText("A station does not play", substring = true).assertExists()
        assertTrue(compose.onAllNodesWithText("mobile data", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun listeningHistoryCanBeSearched() {
        val heard = ListeningHistory().record(official, 1).record(jazz, 2)
        compose.setContent { RadioScreen(model(), Playback(listened = heard), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("history").performScrollTo().performClick()
        compose.onNodeWithTag("historySearch").performTextInput("jazz")
        compose.onNodeWithContentDescription("Remove Jazz Lounge from history").assertExists()
        compose.onNodeWithContentDescription("Remove Radio One from history").assertDoesNotExist()
    }
}
