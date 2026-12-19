package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class ListeningHistoryPlayerTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://a.example/live.mp3", "MP3", 128)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(stream), tags = listOf("jazz"))
    private val rock = Station("b", "Rock Two", "DE", "de", listOf(stream), tags = listOf("rock"))
    private val bebop = Station("c", "Bebop FM", "DE", "de", listOf(Stream("https://c.example/live", "MP3", 128)), tags = listOf("jazz"), popularity = 3)
    private lateinit var player: ExoPlayer
    private var now = 0L

    private fun radio() = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), { 1_000 + now }) { now }

    @Before fun init() {
        player = ExoPlayer.Builder(context).build()
    }

    @After fun finish() = player.release()

    @Test fun everyTunedStationIsRememberedNewestFirstAcrossRestarts() {
        val radio = radio()
        radio.connectionChanged(Connection(true))
        radio.start(listOf(jazz, rock), jazz, null)
        now = 50
        radio.command(Command.Skip(1))
        assertEquals(listOf(Listened(rock, 1_050), Listened(jazz, 1_000)), radio.state.value.listened.entries)
        radio.release()
        assertEquals(rock, radio().state.value.listened.last)
    }

    @Test fun historyCanBeTrimmedClearedAndSwitchedOff() {
        val radio = radio()
        radio.connectionChanged(Connection(true))
        radio.start(listOf(jazz, rock), jazz, null)
        radio.command(Command.Skip(1))
        radio.command(Command.ForgetStation("b"))
        assertEquals(listOf(jazz), radio.state.value.listened.stations)
        radio.command(Command.RecordStations(false))
        radio.command(Command.Skip(1))
        assertEquals(listOf(jazz), LocalListening(context).history.stations)
        radio.command(Command.ClearStations)
        assertTrue(LocalListening(context).history.entries.isEmpty())
        assertFalse(LocalListening(context).history.enabled)
        radio.release()
    }

    @Test fun continuingFromTheWidgetKeepsAManualStreamChoice() {
        val two = jazz.copy(streams = listOf(stream, Stream("https://a.example/low.mp3", "MP3", 64)))
        val radio = radio()
        radio.connectionChanged(Connection(true))
        radio.start(listOf(two), two, two.streams.last())
        radio.command(Command.Stop)
        radio.resume(listOf(two), two)
        assertEquals(two.streams.last(), radio.state.value.stream)
        assertTrue(radio.state.value.pinned)
        radio.release()
    }

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz, rock, bebop), Dispatchers.Unconfined)

    @Test fun lastStationIsOfferedForContinuingAndStartsWithOneTap() {
        var played: Station? = null
        val heard = ListeningHistory().record(jazz, 1).record(rock, 2)
        compose.setContent { RadioScreen(model(), Playback(listened = heard), { station, _ -> played = station }, {}, {}, {}) }
        compose.onNodeWithTag("continue-b").assertIsDisplayed()
        compose.onNodeWithTag("continue-a").assertExists()
        compose.onNodeWithTag("continue-b").performClick()
        compose.runOnIdle { assertEquals(rock, played) }
    }

    @Test fun whatWasHeardShapesTheSuggestionsEvenWithoutFavorites() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(listened = ListeningHistory().record(jazz, 1)), { _, _ -> }, {}, {}, {}) }
        compose.runOnIdle { assertEquals(listOf("c"), model.state.value.forYou.map { it.id }.take(1)) }
    }

    @Test fun historyIsManagedFromTheSettings() {
        val commands = mutableListOf<Command>()
        val heard = ListeningHistory().record(jazz, 1).record(rock, 2)
        compose.setContent { RadioScreen(model(), Playback(listened = heard), { _, _ -> }, {}, {}, {}, commands::add) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("history").performClick()
        compose.onNodeWithContentDescription("Remove Jazz One from history").performClick()
        compose.onNodeWithTag("recordHistory").performClick()
        compose.onNodeWithTag("clearHistory").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(Command.ForgetStation("a"), Command.RecordStations(false), Command.ClearStations), commands)
        }
    }
}
