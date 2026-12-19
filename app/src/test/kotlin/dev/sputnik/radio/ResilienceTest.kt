package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class ResilienceTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://one.example/live", "MP3", 128)
    private val one = Station("1", "Radio One", "DE", "de", listOf(stream))

    @Test fun aFactOfAStreamLineIsNeverTornApartWhenTheLineWraps() {
        val line = "MP3 · 320 kbit/s · ≈ 144.0 MB/h".unbroken()
        val facts = line.split(" · ")
        assertEquals(3, facts.size)
        assertTrue(facts.none { ' ' in it })
        assertTrue(facts.drop(1).all { "/\u2060" in it })
        assertEquals("MP3", "MP3".unbroken())
    }

    @Test fun aSearchThatCouldNotBeMadeOffersToTryAgainAndDoesNotClaimThereAreNoMatches() {
        var online = false
        var asked = 0
        val catalog = StationCatalog { asked++; if (online) listOf(one) else throw IOException("offline") }
        val model = RadioModel(catalog, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.runOnIdle { model.setQuery("radio"); model.findOnline() }
        compose.onNodeWithText("Directory unavailable", substring = true).assertIsDisplayed()
        compose.onNodeWithText("No matches", substring = true).assertDoesNotExist()
        online = true
        compose.onNodeWithTag("retrySearch").assertTextEquals("Try again").performClick()
        compose.onNodeWithText("Directory unavailable", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("retrySearch").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(one), model.state.value.visible) }
        assertEquals(2, asked)
    }

    @Test fun anEmptySearchStillSaysThatNothingMatched() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.runOnIdle { model.setQuery("zzz"); model.findOnline() }
        compose.onNodeWithText("No matches", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("retrySearch").assertDoesNotExist()
    }

    @Test fun aChangeOfThePlayersStateIsAnnouncedToScreenReaders() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one), Dispatchers.Unconfined)
        val failed = Playback(stationId = "1", title = "Radio One", station = one, stream = stream, failure = Failure.PLAIN_OFF)
        compose.setContent { RadioScreen(model, failed, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerStatus").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNode(hasText("not encrypted", substring = true) and hasAnyAncestor(hasTestTag("playerStatus")), useUnmergedTree = true).assertIsDisplayed()
    }
}
