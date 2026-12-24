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
class EpisodePlayerTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station("a", "One", "DE", "de", listOf(Stream("asset:///live.mp3", "MP3", 128)))
    private val show = Podcast("p1", "The Show", "Someone", "https://show.example/feed.xml", "https://show.example/art.jpg")
    private val episode = Episode("e1", "Episode one", "asset:///one.mp3", publishedAt = 1000, durationMs = 40 * 60_000L, type = "audio/mpeg")
    private val other = episode.copy(id = "e2", title = "Episode two", audio = "asset:///two.mp3")
    private val shelf = RememberedPodcasts()
    private lateinit var player: ExoPlayer
    private lateinit var radio: RadioPlayer
    private var now = 0L

    @Before fun init() {
        player = ExoPlayer.Builder(context).build()
        radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), podcasts = shelf) { now }
        radio.connectionChanged(Connection(true))
    }

    @After fun finish() {
        radio.release()
        player.release()
    }

    @Test fun anEpisodeIsLoadedAsItselfAndLeavesNoTraceInTheRadioHistory() {
        radio.command(Command.PlayEpisode(show, episode))
        val state = radio.state.value
        assertEquals("asset:///one.mp3", player.currentMediaItem?.localConfiguration?.uri.toString())
        assertTrue(state.stationId!!.startsWith(PODCAST))
        assertEquals("Episode one", state.title)
        assertEquals(show, state.episode?.podcast)
        assertEquals(40 * 60_000L, state.episode?.durationMs)
        assertTrue(player.playWhenReady)
        assertFalse(state.canSkip)
        assertTrue(state.listened.entries.isEmpty())
    }

    @Test fun anEpisodeGoesOnALittleBeforeWhereItWasLeft() {
        shelf.library = PodcastLibrary().heard(show, episode, 600_000, null, 1)
        radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), podcasts = shelf) { now }
        radio.connectionChanged(Connection(true))
        radio.command(Command.PlayEpisode(show, episode))
        assertEquals(597_000L, player.currentPosition)
        assertEquals(597_000L, radio.state.value.episode?.positionMs)
    }

    @Test fun movingWithinAnEpisodeIsRememberedWhenItStops() {
        radio.command(Command.PlayEpisode(show, episode))
        radio.command(Command.Seek(120_000))
        radio.command(Command.Jump(30_000))
        assertEquals(150_000L, player.currentPosition)
        radio.command(Command.Jump(-600_000))
        assertEquals(0L, player.currentPosition)
        radio.command(Command.Seek(900_000))
        radio.command(Command.Stop)
        assertEquals(900_000L, shelf.library.progressOf(show, episode)?.positionMs)
        assertEquals(listOf(episode), shelf.library.unfinished.map { it.episode })
        assertNull(radio.state.value.episode)
    }

    @Test fun switchingToAnotherEpisodeKeepsThePlaceInTheFirst() {
        radio.command(Command.PlayEpisode(show, episode))
        radio.command(Command.Seek(300_000))
        radio.command(Command.PlayEpisode(show, other))
        assertEquals(300_000L, shelf.library.progressOf(show, episode)?.positionMs)
        assertEquals(0L, player.currentPosition)
        assertNull(shelf.library.progressOf(show, other))
    }

    @Test fun theChosenSpeedAppliesToEpisodesAndNeverToLiveRadio() {
        radio.command(Command.Speed(1.5f))
        radio.command(Command.PlayEpisode(show, episode))
        assertEquals(1.5f, player.playbackParameters.speed)
        assertEquals(1.5f, radio.state.value.episode?.speed)
        radio.start(listOf(station), station, null)
        assertEquals(1f, player.playbackParameters.speed)
        assertNull(radio.state.value.episode)
        assertEquals(listOf("a"), radio.state.value.listened.entries.map { it.station.id })
    }

    @Test fun aBitrateLimitDoesNotRefuseAnEpisodeButWifiOnlyStillHoldsItBack() {
        radio.command(Command.Network(Profiles(wifi = Profile(limit = 64), mobile = Profile(limit = 64))))
        radio.command(Command.PlayEpisode(show, episode))
        assertNull(radio.state.value.blocked)
        assertEquals(1, player.mediaItemCount)
        radio.command(Command.Network(Profiles(wifiOnly = true)))
        radio.connectionChanged(Connection(false))
        assertEquals(Block.WIFI_ONLY, radio.state.value.blocked)
    }

    @Test fun followingSeeingAndMarkingAreKeptAndShownAtOnce() {
        radio.command(Command.Follow(show, 1000))
        assertTrue(radio.state.value.podcasts.follows("p1"))
        assertTrue(shelf.library.follows("p1"))
        radio.command(Command.SeenEpisodes("p1", 5000))
        assertEquals(5000L, shelf.library.subscriptions.single().seenAt)
        radio.command(Command.MarkEpisode(show, episode, done = true))
        assertTrue(radio.state.value.podcasts.progressOf(show, episode)!!.done)
        radio.command(Command.Unfollow("p1"))
        assertFalse(shelf.library.follows("p1"))
    }

    @Test fun seekingMeansNothingToLiveRadio() {
        radio.start(listOf(station), station, null)
        radio.command(Command.Seek(120_000))
        radio.command(Command.Jump(30_000))
        assertEquals(0L, player.currentPosition)
        assertEquals(PodcastLibrary(), shelf.library)
    }

    @Test fun whenAnEpisodeIsOverTheNextOneInTheQueueStartsByItself() {
        radio.command(Command.Enqueue(show, other))
        radio.command(Command.Enqueue(show, other))
        assertEquals(listOf(other), radio.state.value.podcasts.queue.map { it.episode })
        radio.command(Command.PlayEpisode(show, episode))
        assertTrue("the notification's next button leads to the queue", radio.state.value.canSkip)
        radio.onPlaybackStateChanged(androidx.media3.common.Player.STATE_ENDED)
        assertEquals("asset:///two.mp3", player.currentMediaItem?.localConfiguration?.uri.toString())
        assertEquals(other, radio.state.value.episode?.episode)
        assertTrue(player.playWhenReady)
        assertTrue("an episode that has its turn leaves the queue", shelf.library.queue.isEmpty())
        radio.onPlaybackStateChanged(androidx.media3.common.Player.STATE_ENDED)
        assertEquals("with nothing waiting, nothing starts", other, radio.state.value.episode?.episode)
    }

    @Test fun theQueueCanBeSkippedThroughAndEmptiedByHand() {
        radio.command(Command.Enqueue(show, episode))
        radio.command(Command.Enqueue(show, other))
        radio.command(Command.Dequeue(show, episode))
        assertEquals(listOf(other), shelf.library.queue.map { it.episode })
        radio.command(Command.PlayEpisode(show, episode))
        radio.command(Command.Skip(-1))
        assertEquals(episode, radio.state.value.episode?.episode)
        radio.command(Command.Skip(1))
        assertEquals(other, radio.state.value.episode?.episode)
        assertFalse(radio.state.value.canSkip)
    }

    @Test fun aRestoredLibraryReplacesWhatThePlayerRemembers() {
        val restored = PodcastLibrary().follow(show, 5).enqueue(show, other)
        radio.command(Command.RestorePodcasts(restored))
        assertEquals(restored, shelf.library)
        assertEquals(restored, radio.state.value.podcasts)
    }

    @Test fun anEpisodeInAFolderTheListenerChosePlaysWithoutANetwork() {
        radio = RadioPlayer(
            player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), podcasts = shelf,
            savedCopy = { _, _ -> "content://com.android.externalstorage.documents/tree/primary%3APodcasts/document/primary%3APodcasts%2Fone.mp3" },
        ) { now }
        radio.connectionChanged(null)
        radio.command(Command.PlayEpisode(show, episode))
        assertTrue(player.currentMediaItem?.localConfiguration?.uri.toString().startsWith("content://"))
        assertNull(radio.state.value.blocked)
    }

    @Test fun closingTheSoundToCaptionsTakesEffectAtOnceAndIsRemembered() {
        val applied = mutableListOf<Boolean>()
        fun started() = RadioPlayer(
            player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), podcasts = shelf, applyCaptions = applied::add,
        ) { now }
        val first = started()
        assertTrue(first.state.value.captions)
        first.command(Command.Captions(false))
        assertFalse(first.state.value.captions)
        assertFalse(started().state.value.captions)
        assertEquals(listOf(true, false, false), applied)
    }

    @Test fun onlyTheClosedSoundIsKeptFromAndroidsCaptions() {
        assertEquals(androidx.media3.common.C.ALLOW_CAPTURE_BY_NONE, soundFor(captions = false).allowedCapturePolicy)
        assertEquals(androidx.media3.common.C.ALLOW_CAPTURE_BY_ALL, soundFor(captions = true).allowedCapturePolicy)
        assertEquals(androidx.media3.common.C.USAGE_MEDIA, soundFor(captions = false).usage)
    }
}
