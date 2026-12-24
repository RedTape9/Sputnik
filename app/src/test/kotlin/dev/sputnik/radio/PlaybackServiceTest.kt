package dev.sputnik.radio

import android.content.Intent
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackServiceTest {
    @Test fun serviceOwnsOneSessionAndReleasesItOnShutdown() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        val service = controller.get()
        try {
            assertEquals(1, service.sessions.size)
            val player = service.sessions.single().player
            val station = Station("1", "Space", "DE", "de", listOf(Stream("https://example.org/hq", "MP3", 320)))
            LocalFavorites(service).save(listOf(station))
            (service.onBind(Intent(LOCAL_PLAYBACK)) as PlaybackBinder).radio.connectionChanged(Connection(wifi = true))
            player.setMediaItem(station.mediaItem(Stream("https://stranger.example/live", "AAC", 96)))
            assertEquals("addresses from outside are not played", 0, player.mediaItemCount)
            player.setMediaItem(androidx.media3.common.MediaItem.Builder().setMediaId("station|favorites|1").build())
            assertEquals("https://example.org/hq", player.currentMediaItem?.localConfiguration?.uri.toString())
        } finally {
            controller.destroy()
        }
        assertTrue(service.sessions.isEmpty())
    }

    @Test fun timerIsOwnedByTheServiceAndWorksWithoutAnActivity() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val binder = service.get().onBind(Intent(LOCAL_PLAYBACK))
            assertTrue(binder is PlaybackBinder)
            val radio = (binder as PlaybackBinder).radio
            val station = Station("1", "FM", "", "", listOf(Stream("asset:///test.mp3", "MP3", 128)))
            radio.connectionChanged(null)
            radio.start(listOf(station), station, null)
            radio.command(Command.Sleep(2_000))
            assertNotNull(radio.state.value.remainingMs)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            assertNull(radio.state.value.station)
            assertNull(radio.state.value.remainingMs)
        } finally {
            service.destroy()
        }
    }

    @Test fun sessionButtonsChangeStationInsideQueueAndStopCancelsTimer() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val radio = (service.get().onBind(Intent(LOCAL_PLAYBACK)) as PlaybackBinder).radio
            val player = service.get().sessions.single().player
            val station = Station("1", "FM", "", "", listOf(Stream("asset:///test.mp3", "MP3", 128)))
            val other = station.copy(id = "2", name = "Other")
            radio.connectionChanged(Connection(wifi = true))
            radio.start(listOf(station, other), station, null)
            radio.command(Command.Sleep(300_000))
            assertTrue(player.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT))
            player.seekToNext()
            assertEquals("2", player.currentMediaItem?.mediaId)
            player.seekToPrevious()
            assertEquals("1", player.currentMediaItem?.mediaId)
            player.stop()
            assertNull(radio.state.value.station)
            assertNull(radio.state.value.remainingMs)
        } finally {
            service.destroy()
        }
    }
}
