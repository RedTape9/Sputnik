package dev.sputnik.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
class PolishTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val a = station("a")
    private val b = station("b")
    private val c = station("c")
    private val song = Track("Miles Davis", "So What")
    private val playing = Playback(stationId = "a", title = "Radio a", station = a, stream = a.streams.first(), active = true, track = song, canSkip = true)

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(a, b, c), Dispatchers.Unconfined)

    @Test fun aFavoriteRemovedByMistakeComesBackWithItsPlaceAndItsCollection() {
        val model = model()
        listOf(a, b, c).forEach(model::toggleFavorite)
        model.createFolder("Morning")
        model.toggleInFolder(1, "b")
        model.pin("b")
        val before = model.state.value
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasContentDescription("Remove Radio b from favorites"))
        compose.onNodeWithContentDescription("Remove Radio b from favorites").performClick()
        compose.runOnIdle { assertEquals(listOf(a, c), model.state.value.saved) }
        compose.onNodeWithText("Radio b removed from favorites").assertExists()
        compose.onNodeWithTag("noticeAction").assertTextEquals("Undo").performClick()
        compose.runOnIdle {
            assertEquals(before.saved, model.state.value.saved)
            assertEquals(before.shelves, model.state.value.shelves)
        }
        compose.onNodeWithTag("notice").assertDoesNotExist()
        assertEquals(before.saved, LocalFavorites(context).load())
    }

    @Test fun savingAFavoriteNeedsNoNotice() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasContentDescription("Save Radio a"))
        compose.onNodeWithContentDescription("Save Radio a").performClick()
        compose.onNodeWithTag("notice").assertDoesNotExist()
    }

    @Test fun theHeartSaysWhereTheSongWentAndARemovalCanBeTakenBack() {
        val commands = mutableListOf<Command>()
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}, commands::add) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("saveSong").performScrollTo().performClick()
        compose.onAllNodesWithText("Saved under Songs and history").onFirst().assertExists()
        compose.onAllNodesWithTag("noticeAction").assertCountEquals(0)
        assertEquals(listOf<Command>(Command.SaveSong(song)), commands)
    }

    @Test fun aSongTakenOutOfTheSavedOnesCanBeTakenBack() {
        val commands = mutableListOf<Command>()
        val kept = playing.copy(songs = Songs().toggle(song))
        compose.setContent { RadioScreen(model(), kept, { _, _ -> }, {}, {}, {}, commands::add) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("saveSong").performScrollTo().performClick()
        compose.onAllNodesWithText("Removed from saved songs").onFirst().assertExists()
        compose.onAllNodesWithTag("noticeAction").onLast().performClick()
        assertEquals(List(2) { Command.SaveSong(song) }, commands)
    }

    @Test fun pausingIsTheMainControlAndEndingItWaitsBehindMore() {
        var stopped = 0
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, { stopped++ }, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerStop").assertDoesNotExist()
        compose.onNodeWithContentDescription("Minimize player").performClick()
        assertEquals(0, stopped)
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("playerStop").performScrollTo().assertTextEquals("End playback").performClick()
        assertEquals(1, stopped)
        compose.onNodeWithTag("playerStation").assertDoesNotExist()
    }

    @Test fun theChoiceOfStreamsIsFoldedAwayUntilItIsAskedFor() {
        val two = a.copy(streams = a.streams + Stream("https://a.example/low", "AAC", 64))
        compose.setContent { RadioScreen(model(), playing.copy(station = two, connection = Connection(true)), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithText("AAC · 64 kbit/s", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("quality").performScrollTo().performClick()
        compose.onNodeWithText("AAC · 64 kbit/s", substring = true).assertExists()
        compose.onNodeWithTag("qualityClose").performClick()
        compose.onNodeWithText("AAC · 64 kbit/s", substring = true).assertDoesNotExist()
    }

    @Test fun aPauseIsOneWordAtTheTopAndMovesNothing() {
        var shown by mutableStateOf(playing)
        compose.setContent { RadioScreen(model(), shown, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        val before = compose.onNodeWithTag("playerMore").fetchSemanticsNode().positionInRoot
        shown = shown.copy(active = false)
        compose.onNodeWithTag("playerStatus").assertTextEquals("Paused")
        assertEquals(before, compose.onNodeWithTag("playerMore").fetchSemanticsNode().positionInRoot)
    }

    @Test fun onTheAirIsShownAsAStateAndAFailureAsAnExplanation() {
        var shown by mutableStateOf(playing)
        compose.setContent { RadioScreen(model(), shown, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        val live = compose.onNodeWithTag("playerStatus").performScrollTo().fetchSemanticsNode().boundsInRoot
        shown = shown.copy(active = false, failure = Failure.CERTIFICATE)
        val failed = compose.onNodeWithTag("playerStatus").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertTrue(failed.height > live.height)
    }
}
