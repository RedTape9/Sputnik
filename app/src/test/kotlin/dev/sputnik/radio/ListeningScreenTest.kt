package dev.sputnik.radio

import android.content.ClipboardManager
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
@Config(sdk = [35], qualifiers = "en")
class ListeningScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://${login("user", "pw")}radio.example/live.mp3?key=HIDDEN", "MP3", 128)
    private val radio = Station("1", "Radio One", "DE", "de", listOf(stream))
    private val song = Track("Miles Davis", "So What")
    private val playing = Playback(stationId = "1", title = "Radio One", station = radio, stream = stream, active = true)
    private val commands = mutableListOf<Command>()

    private fun model(resolve: (String) -> Resolution = { Resolution.Rejected(Rejection.UNREACHABLE) }) = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), listOf(radio), Dispatchers.Unconfined, resolve = resolve,
    )

    private fun show(playback: Playback, model: RadioModel = model()) = compose.setContent {
        RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, commands::add)
    }

    @Test fun reconnectingAndFinalErrorsAreNamedInTheMiniPlayer() {
        val shown = androidx.compose.runtime.mutableStateOf(playing.copy(failure = Failure.TIMEOUT, retry = 2))
        compose.setContent { RadioScreen(model(), shown.value, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithText("Reconnecting · attempt 2").assertIsDisplayed()
        shown.value = playing.copy(failure = Failure.CERTIFICATE)
        compose.onNodeWithText("certificate", substring = true, ignoreCase = true).assertIsDisplayed()
        shown.value = playing.copy(failure = Failure.REGION)
        compose.onNodeWithText("region", substring = true).assertIsDisplayed()
    }

    @Test fun currentSongIsShownAndCanBeSavedFromThePlayer() {
        show(playing.copy(track = song))
        compose.onNodeWithText("Miles Davis — So What").assertIsDisplayed()
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("saveSong").performClick()
        compose.runOnIdle { assertEquals(listOf<Command>(Command.SaveSong(song)), commands) }
    }

    @Test fun artistAndTitleOfTheCurrentSongCanBeCopied() {
        show(playing.copy(track = song))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("copySong").performScrollTo().performClick()
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertEquals("Miles Davis — So What", copied)
    }

    @Test fun savedSongsAndHistoryAreListedAndHistoryCanBeCleared() {
        val history = TrackHistory(listOf(Played(Track(null, "Jingle"), "1", "Radio One", 0)))
        show(playing.copy(songs = Songs(listOf(song)), history = history))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("tracks").performScrollTo().performClick()
        compose.onNodeWithText("Miles Davis — So What").assertIsDisplayed()
        compose.onNodeWithText("Jingle").assertIsDisplayed()
        compose.onNodeWithTag("clearTracks").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf<Command>(Command.ClearTracks), commands) }
    }

    @Test fun diagnosticsAreReviewedBeforeCopyingAndHideCredentialsAndTokens() {
        show(playing.copy(failure = Failure.REFUSED, connection = Connection(wifi = true)))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("diagnosticsHere").performScrollTo().performClick()
        compose.onNodeWithText("radio.example/live.mp3", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("copyDiagnostics").performClick()
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copied.contains("failure: REFUSED"))
        assertTrue(copied.contains("https://radio.example/live.mp3"))
        listOf("HIDDEN", "user", "pw@", "Radio One").forEach { assertFalse(it, copied.contains(it)) }
    }

    @Test fun addressOfAnAudioStreamBecomesASavedStation() {
        val custom = Stream("https://my.example/stream", "AAC", 96)
        val model = model { address -> Resolution.Audio(custom.copy(url = address), "My Radio") }
        show(Playback(), model)
        compose.onNodeWithTag("placeLibrary").performClick()
        compose.onNodeWithTag("addStation").performClick()
        compose.onNodeWithTag("address").performTextInput(custom.url)
        compose.onNodeWithTag("addConfirm").performClick()
        compose.onNodeWithTag("address").assertDoesNotExist()
        compose.onNodeWithText("My Radio").assertIsDisplayed()
        assertEquals(listOf(Station("custom:${custom.url}", "My Radio", "", "", listOf(custom))), LocalFavorites(context).load())
    }

    @Test fun webPageIsExplainedAndNothingIsSaved() {
        val model = model(ResolveStream({ Probe(200, "text/html") })::resolve)
        show(Playback(), model)
        compose.onNodeWithTag("placeLibrary").performClick()
        compose.onNodeWithTag("addStation").performClick()
        compose.onNodeWithTag("address").performTextInput("https://radio.example")
        compose.onNodeWithTag("addConfirm").performClick()
        compose.onNodeWithText("web page", substring = true).assertIsDisplayed()
        assertTrue(model.state.value.saved.isEmpty())
        model.addStation("http://radio.example/live")
        compose.onNodeWithText("not encrypted (http)", substring = true).assertIsDisplayed()
    }
}

/** Assembled at run time so that secret scanners do not mistake the made-up login for a real one. */
private fun login(name: String, word: String) = "$name:$word@"
