package dev.sputnik.radio

import android.content.Context
import android.net.Uri
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerRecoveryTest {
    private class Counting(player: Player) : ForwardingPlayer(player) {
        var prepared = 0
        override fun prepare() {
            prepared++
            super.prepare()
        }
    }

    private val wifi = Connection(true)
    private val high = Stream("asset:///high.mp3", "MP3", 320)
    private val low = Stream("asset:///low.mp3", "MP3", 96)
    private val first = Station("a", "One", "DE", "de", listOf(low, high))
    private val second = first.copy(id = "b", name = "Two")
    private val queue = listOf(first, second)
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var exo: ExoPlayer
    private lateinit var player: Counting
    private lateinit var radio: RadioPlayer
    private var now = 0L

    private fun error(code: Int, cause: Exception = IOException()) = PlaybackException("test", cause, code)
    private val timeout get() = error(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
    private fun status(code: Int) = error(
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), DataSpec(Uri.EMPTY), ByteArray(0)),
    )
    private val uri get() = player.currentMediaItem?.localConfiguration?.uri.toString()
    private fun title(text: String) = Metadata(IcyInfo(text.toByteArray(), text, null))

    @Before fun init() {
        exo = ExoPlayer.Builder(context).build()
        player = Counting(exo)
        radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), { 1_000_000 + now }) { now }
        radio.connectionChanged(wifi)
    }

    @After fun finish() {
        radio.release()
        exo.release()
    }

    @Test fun droppedStreamIsRetriedWithGrowingDelaysUntilItPlaysAgain() {
        radio.start(queue, first, high)
        radio.onPlayerError(timeout)
        assertEquals(Failure.TIMEOUT, radio.state.value.failure)
        assertEquals(1, radio.state.value.retry)
        now = 999
        radio.tick()
        assertEquals(1, player.prepared)
        now = 1_000
        radio.tick()
        assertEquals(2, player.prepared)
        radio.onPlayerError(timeout)
        assertEquals(2, radio.state.value.retry)
        now = 2_999
        radio.tick()
        assertEquals(2, player.prepared)
        now = 3_000
        radio.tick()
        assertEquals(3, player.prepared)
        radio.onIsPlayingChanged(true)
        radio.tick()
        assertNull(radio.state.value.failure)
        assertNull(radio.state.value.retry)
        assertEquals("a", radio.state.value.stationId)
    }

    @Test fun refusedServerFallsBackToAMirrorOfTheSameStationOnly() {
        radio.start(queue, first, null)
        assertEquals(high.url, uri)
        radio.onPlayerError(status(503))
        assertEquals(low.url, uri)
        assertEquals("a", player.currentMediaItem?.mediaId)
        radio.onPlayerError(status(503))
        assertEquals(Failure.REFUSED, radio.state.value.failure)
        assertEquals(1, radio.state.value.retry)
        now = 600_000
        radio.tick()
        assertEquals("a", radio.state.value.stationId)
    }

    @Test fun manualStreamChoiceIsNotReplacedByAMirror() {
        radio.start(queue, first, high)
        radio.onPlayerError(status(503))
        assertEquals(high.url, uri)
        assertEquals(1, radio.state.value.retry)
    }

    @Test fun stoppingCancelsThePendingRetryEvenWhenTheNetworkReturns() {
        radio.start(queue, first, high)
        radio.onPlayerError(timeout)
        radio.command(Command.Stop)
        val prepared = player.prepared
        radio.connectionChanged(null)
        radio.connectionChanged(wifi)
        now = 600_000
        radio.tick()
        assertEquals(prepared, player.prepared)
        assertNull(radio.state.value.station)
        assertNull(radio.state.value.failure)
    }

    @Test fun aStationThatGaveUpIsMarkedOnThisDeviceUntilItPlaysAgain() {
        radio.start(queue, first, high)
        radio.onPlayerError(status(451))
        assertEquals(setOf(first.id), radio.state.value.troubled)
        assertEquals(setOf(first.id), ListeningPreferences(context).troubled)
        radio.command(Command.Toggle)
        radio.onIsPlayingChanged(true)
        radio.tick()
        assertTrue(radio.state.value.troubled.isEmpty())
        assertTrue(ListeningPreferences(context).troubled.isEmpty())
    }

    @Test fun certificateAndRegionErrorsAreExplainedAndNeverRetried() {
        radio.start(queue, first, high)
        radio.onPlayerError(error(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, SSLHandshakeException("bad")))
        assertEquals(Failure.CERTIFICATE, radio.state.value.failure)
        assertNull(radio.state.value.retry)
        radio.command(Command.Toggle)
        assertNull(radio.state.value.failure)
        radio.onPlayerError(status(451))
        assertEquals(Failure.REGION, radio.state.value.failure)
        val prepared = player.prepared
        now = 600_000
        radio.tick()
        assertEquals(prepared, player.prepared)
    }

    @Test fun formatErrorsAndLostNetworkAreToldApart() {
        assertEquals(Failure.UNSUPPORTED, classify(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED).toSignal(true)))
        assertEquals(Failure.UNSUPPORTED, classify(error(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED).toSignal(true)))
        assertEquals(Failure.OFFLINE, classify(timeout.toSignal(false)))
        assertEquals(Failure.REFUSED, classify(status(403).toSignal(true)))
        assertEquals(Failure.UNKNOWN, classify(error(PlaybackException.ERROR_CODE_UNSPECIFIED).toSignal(true)))
    }

    @Test fun cyrillicTitleIsShownOnceInHistoryAndDisappearsOnAnUntaggedStation() {
        radio.start(queue, first, null)
        radio.onMetadata(title("Кино - Группа крови"))
        radio.onMetadata(title("Кино - Группа крови"))
        assertEquals(Track("Кино", "Группа крови"), radio.state.value.track)
        radio.command(Command.Skip(1))
        assertNull(radio.state.value.track)
        radio.onMetadata(title(""))
        assertNull(radio.state.value.track)
        val played = radio.state.value.history.entries.single()
        assertEquals(Played(Track("Кино", "Группа крови"), "a", "One", 1_000_000), played)
    }

    @Test fun savedSongsAndHistorySurviveARestartAndCanBeCleared() {
        radio.start(queue, first, null)
        val song = Track("Miles Davis", "So What")
        radio.onMetadata(title("Miles Davis - So What"))
        radio.command(Command.SaveSong(song))
        assertTrue(radio.state.value.songs.contains(song))
        val restarted = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context)) { now }
        assertEquals(listOf(song), restarted.state.value.songs.items)
        assertEquals(1, restarted.state.value.history.entries.size)
        restarted.command(Command.SaveSong(song))
        restarted.command(Command.ClearTracks)
        assertTrue(LocalTracks(context).songs.items.isEmpty())
        assertTrue(LocalTracks(context).history.entries.isEmpty())
        restarted.release()
    }
}
