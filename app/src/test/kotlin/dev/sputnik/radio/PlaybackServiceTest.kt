package dev.sputnik.radio

import androidx.media3.common.util.UnstableApi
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
            val station = Station("1", "Space", "DE", "de", emptyList())
            player.setMediaItem(station.mediaItem(Stream("https://example.org/mobile", "AAC", 96)))
            player.setMediaItem(station.mediaItem(Stream("https://example.org/hq", "MP3", 320)))
            assertEquals(1, player.mediaItemCount)
            assertEquals("https://example.org/hq", player.currentMediaItem?.localConfiguration?.uri.toString())
        } finally {
            controller.destroy()
        }
        assertTrue(service.sessions.isEmpty())
    }
}
