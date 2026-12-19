package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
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
class DataUseTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(Stream("https://a.example/live.mp3", "MP3", 128)))
    private val mb = 1024L * 1024L
    private val mobile = Connection(wifi = false)
    private val wifi = Connection(wifi = true)
    // Midday of day 100, so the calendar day is the same in every time zone the tests may run in.
    private val noon = 100 * 86_400_000L + 43_200_000L
    private lateinit var player: ExoPlayer

    private fun radio() = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), { noon }) { 0L }

    @Before fun init() {
        player = ExoPlayer.Builder(context).build()
    }

    @After fun finish() = player.release()

    @Test fun loadedBytesAreBookedOnTheNetworkTheyCameThroughAndSurviveARestart() {
        val radio = radio()
        radio.connectionChanged(mobile)
        radio.start(listOf(jazz), jazz, null)
        radio.transferred(3 * mb)
        radio.connectionChanged(wifi)
        radio.transferred(5 * mb)
        radio.transferred(100)
        radio.release()
        assertEquals(Traffic(wifi = 5 * mb + 100, mobile = 3 * mb), ListeningPreferences(context).dataUse.today(100))
        assertEquals(Traffic(wifi = 5 * mb + 100, mobile = 3 * mb), radio().state.value.data.today(100))
    }

    @Test fun withStopChosenTheLimitHaltsMobilePlaybackAndWifiBringsItBack() {
        val radio = radio()
        radio.connectionChanged(mobile)
        radio.command(Command.DataLimit(2, AtLimit.Stop))
        radio.start(listOf(jazz), jazz, null)
        radio.transferred(mb)
        radio.tick()
        assertNull(radio.state.value.blocked)
        radio.transferred(mb)
        radio.tick()
        assertEquals(Block.DATA_LIMIT, radio.state.value.blocked)
        assertNull(radio.state.value.stream)
        assertFalse(radio.state.value.dataWarning)
        radio.connectionChanged(wifi)
        assertNull(radio.state.value.blocked)
        assertNotNull(radio.state.value.stream)
        radio.release()
    }

    @Test fun withoutStopTheAppOnlyWarnsAndResettingClearsTheWarning() {
        val radio = radio()
        radio.connectionChanged(mobile)
        radio.command(Command.DataLimit(1, AtLimit.Warn))
        radio.start(listOf(jazz), jazz, null)
        radio.transferred(2 * mb)
        radio.tick()
        assertNull(radio.state.value.blocked)
        assertTrue(radio.state.value.dataWarning)
        radio.command(Command.ResetData)
        assertFalse(radio.state.value.dataWarning)
        assertEquals(DataUse(limitMb = 1), ListeningPreferences(context).dataUse)
        radio.release()
    }

    @Test fun switchingToStopWhileOverTheLimitTakesEffectAtOnce() {
        val radio = radio()
        radio.connectionChanged(mobile)
        radio.start(listOf(jazz), jazz, null)
        radio.transferred(3 * mb)
        radio.command(Command.DataLimit(1, AtLimit.Stop))
        assertEquals(Block.DATA_LIMIT, radio.state.value.blocked)
        radio.command(Command.DataLimit(null, AtLimit.Stop))
        assertNull(radio.state.value.blocked)
        radio.release()
    }

    @Test fun networkSettingsShowTheCountersAndSetLimitAndReset() {
        val use = DataUse(limitMb = 500).add(100, 1536 * mb, mobile = false).add(100, 600 * mb, mobile = true).add(99, 12 * mb, mobile = true)
        val commands = mutableListOf<Command>()
        compose.setContent {
            NetworkDialog(Profiles(), BufferProfile.Normal, { _, _ -> }, use, { commands += it }, today = 100) {}
        }
        compose.onNodeWithTag("dataToday").performScrollTo().assertTextEquals("Today: Wi-Fi 1.5 GB · mobile 600 MB")
        compose.onNodeWithTag("dataMonth").performScrollTo().assertTextContains("mobile 612 MB", substring = true)
        compose.onNodeWithTag("dataOver").performScrollTo().assertExists()
        compose.onNodeWithTag("dataLimit-1000").performScrollTo().performClick()
        compose.onNodeWithTag("dataStop").performScrollTo().performClick()
        compose.onNodeWithTag("resetData").performScrollTo().performClick()
        assertEquals(listOf(Command.DataLimit(1000, AtLimit.Warn), Command.DataLimit(500, AtLimit.Stop), Command.ResetData), commands)
    }

    @Test fun withoutALimitThereIsNothingToStopAt() {
        compose.setContent { NetworkDialog(Profiles(), BufferProfile.Normal, { _, _ -> }, DataUse(), {}, today = 100) {} }
        compose.onNodeWithTag("dataStop").assertDoesNotExist()
        compose.onNodeWithTag("dataOver").assertDoesNotExist()
    }
}
