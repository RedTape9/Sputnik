package dev.sputnik.radio

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RadioPlayerTest {
    private val wifi = Connection(true)
    private val mobile = Connection(false)
    private val high = Stream("asset:///high.mp3", "MP3", 320)
    private val low = Stream("asset:///low.mp3", "MP3", 96)
    private val first = Station("a", "One", "DE", "de", listOf(low, high))
    private val second = first.copy(id = "b", name = "Two")
    private val queue = listOf(first, second)
    private val settings = Profiles(mobile = Profile(limit = 128))
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var player: ExoPlayer
    private lateinit var radio: RadioPlayer
    private var now = 0L

    @Before fun init() {
        player = ExoPlayer.Builder(context).build()
        radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context)) { now }
        radio.connectionChanged(wifi)
    }

    @After fun finish() {
        radio.release()
        player.release()
    }

    @Test fun wifiToMobileChangesStreamAndHonorsPause() {
        radio.command(Command.Network(settings))
        radio.start(queue, first, null)
        assertEquals(high.url, player.currentMediaItem?.localConfiguration?.uri.toString())
        radio.connectionChanged(mobile)
        assertEquals(low.url, player.currentMediaItem?.localConfiguration?.uri.toString())
        assertTrue(player.playWhenReady)
        radio.command(Command.Toggle)
        radio.connectionChanged(wifi)
        assertFalse(player.playWhenReady)
    }

    @Test fun wifiOnlyStopsLoadingAndManualStopPreventsResume() {
        radio.command(Command.Network(settings.copy(wifiOnly = true)))
        radio.start(queue, first, null)
        radio.connectionChanged(mobile)
        assertEquals(Block.WIFI_ONLY, radio.state.value.blocked)
        assertEquals(0, player.mediaItemCount)
        radio.command(Command.Stop)
        radio.connectionChanged(wifi)
        assertNull(radio.state.value.station)
        assertFalse(player.playWhenReady)
    }

    @Test fun stationNavigationRestoresManualChoiceButNeverBypassesCaps() {
        radio.command(Command.Network(settings))
        radio.start(queue, first, high)
        radio.command(Command.Skip(1))
        assertEquals("b", player.currentMediaItem?.mediaId)
        radio.connectionChanged(mobile)
        radio.command(Command.Skip(-1))
        assertEquals(Block.MANUAL, radio.state.value.blocked)
        assertFalse(player.playWhenReady)
        radio.command(Command.Choose(null))
        assertEquals(low.url, player.currentMediaItem?.localConfiguration?.uri.toString())
        assertTrue(player.playWhenReady)
    }

    @Test fun savedProfilesAndManualSelectionSurviveRestart() {
        val profiles = Profiles(Profile(Mode.BEST, 256), Profile(Mode.ECONOMY, 96), true, true)
        radio.command(Command.Network(profiles))
        radio.start(queue, first, low)
        val restored = ListeningPreferences(context)
        assertEquals(profiles, restored.profiles)
        assertEquals(low.url, restored.pin(first.id))
    }

    @Test fun sleepContinuesAcrossStationsAndExpiresEvenAfterDelayedTick() {
        radio.start(queue, first, null)
        radio.command(Command.Sleep(60_000))
        now = 52_500
        radio.tick()
        assertEquals(.5f, player.volume, .001f)
        radio.command(Command.Skip(1))
        now = 63_000
        radio.tick()
        assertNull(radio.state.value.station)
        assertNull(radio.state.value.remainingMs)
        assertEquals(0, player.mediaItemCount)
        assertEquals(1f, player.volume, .001f)
    }

    @Test fun extensionAndCancellationRestoreVolumeBeforeExpiration() {
        radio.start(queue, first, null)
        radio.command(Command.Sleep(60_000))
        now = 58_000
        radio.tick()
        radio.command(Command.Extend)
        assertEquals(602_000L, radio.state.value.remainingMs)
        assertEquals(1f, player.volume, .001f)
        radio.command(Command.CancelSleep)
        now = 700_000
        radio.tick()
        assertNotNull(radio.state.value.station)
        assertNull(radio.state.value.remainingMs)
    }
}
