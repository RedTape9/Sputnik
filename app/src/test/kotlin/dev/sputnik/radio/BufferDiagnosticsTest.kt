package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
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
class BufferDiagnosticsTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val high = Stream("https://a.example/high.mp3", "MP3", 192)
    private val low = Stream("https://a.example/low.mp3", "MP3", 64)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(high, low))
    private val rock = Station("b", "Rock Two", "DE", "de", listOf(high))
    private lateinit var player: ExoPlayer
    private val applied = mutableListOf<BufferProfile>()
    private var now = 0L

    private fun radio() =
        RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), { now }, { applied += it }) { now }

    @Before fun init() {
        player = ExoPlayer.Builder(context).build()
    }

    @After fun finish() = player.release()

    @Test fun chosenBufferProfileIsAppliedAtOnceAndAgainAfterARestart() {
        val radio = radio()
        assertEquals(BufferProfile.Normal, radio.state.value.technical.buffer)
        radio.command(Command.Buffer(BufferProfile.Unstable))
        assertEquals(listOf(BufferProfile.Normal, BufferProfile.Unstable), applied)
        assertEquals(BufferProfile.Unstable, radio.state.value.technical.buffer)
        radio.release()
        radio().release()
        assertEquals(BufferProfile.Unstable, applied.last())
    }

    @Test fun stallsAreCountedAndTheReasonForALowerStreamIsKept() {
        val radio = radio()
        radio.connectionChanged(Connection(true))
        radio.start(listOf(jazz, rock), jazz, null)
        assertEquals(0, radio.state.value.technical.stalls)
        repeat(2) {
            radio.onIsPlayingChanged(true)
            now += 5_000
            radio.onPlaybackStateChanged(Player.STATE_BUFFERING)
        }
        radio.tick()
        assertEquals(2, radio.state.value.technical.stalls)
        assertEquals(SwitchReason.Stalls, radio.state.value.technical.lastSwitch)
        assertEquals(low, radio.state.value.stream)
        radio.command(Command.Skip(1))
        assertEquals(Technical(stalls = 0, buffer = BufferProfile.Normal), radio.state.value.technical.copy(bufferedMs = null))
        radio.release()
    }

    @Test fun everyLoadingRuleOfMedia3IsPassedOnSoAnUpgradeCannotSilentlyDropOne() {
        fun signatures(type: Class<*>) = type.declaredMethods
            .filter { java.lang.reflect.Modifier.isPublic(it.modifiers) && !it.isSynthetic }
            .map { it.name + it.parameterTypes.joinToString(",", "(", ")") { p -> p.name } }.toSet()
        val missing = signatures(androidx.media3.exoplayer.DefaultLoadControl::class.java) - signatures(ProfiledLoading::class.java)
        assertEquals(emptySet<String>(), missing)
    }

    @Test fun aPlayerBuiltWithProfiledLoadingPreparesAStation() {
        val loading = ProfiledLoading()
        val profiled = ExoPlayer.Builder(context).setLoadControl(loading).build()
        loading.profile = BufferProfile.Unstable
        profiled.setMediaItem(androidx.media3.common.MediaItem.fromUri("https://a.example/live.mp3"))
        profiled.prepare()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        profiled.stop()
        profiled.release()
    }

    @Test fun nothingAboutStallsIsClaimedWhileNoStationIsChosen() {
        val radio = radio()
        radio.tick()
        assertNull(radio.state.value.technical.stalls)
        radio.release()
    }

    @Test fun bufferProfileIsChosenInTheNetworkSettingsWithItsCostExplained() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz), Dispatchers.Unconfined)
        val commands = mutableListOf<Command>()
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, { commands += it }) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("network").performScrollTo().performClick()
        compose.onNodeWithTag("buffer-Normal").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("buffer-Unstable").performScrollTo().performClick()
        compose.onNodeWithText("loads up to two minutes ahead", substring = true).assertExists()
        compose.onNodeWithTag("saveNetwork").performClick()
        assertTrue(commands.contains(Command.Buffer(BufferProfile.Unstable)))
    }

    @Test fun diagnosticsShowFormatBufferAndStalls() {
        val playback = Playback(
            stationId = "a", title = "Jazz One", station = jazz, stream = high, active = true,
            technical = Technical("audio/mpeg", 2, 44_100, 8_400, 1, SwitchReason.Network, BufferProfile.FastStart),
        )
        compose.setContent { DiagnosticsDialog(playback) {} }
        for (line in listOf("format: audio/mpeg", "channels: 2", "sample rate: 44100 Hz", "buffered: 8.4 s", "stalls: 1", "last switch: Network", "buffer profile: FastStart"))
            compose.onNodeWithText(line, substring = true).assertExists()
    }
}
