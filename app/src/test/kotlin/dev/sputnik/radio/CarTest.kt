package dev.sputnik.radio

import android.app.Application
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.test.core.app.ApplicationProvider
import java.io.FileNotFoundException
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@androidx.media3.common.util.UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)), logo = "https://$id.example/logo.png", tags = listOf("rock"))
    private val a = station("a")
    private val b = station("b")
    private val c = station("c")
    private val show = Podcast("7", "Moon Show", "Lab", "https://feeds.example/m")
    private fun episode(n: Int) = Episode("e$n", "Part $n", "https://cdn.example/$n.mp3")
    private var favorites = listOf(a, b)
    private val library = CarLibrary(
        CarNames("Sputnik", "Favorites", "Recent", "Podcasts", "Downloads"), { favorites }, { listOf(c, a) },
        { PodcastLibrary().follow(show, 0).heard(show, episode(2), 60_000, 600_000, 5) }, { listOf(Started(show, episode(1))) },
        { listOf(episode(3), episode(2)) }, { address -> Uri.parse("content://x/$address") },
    )

    private fun titles(id: String) = library.children(id)?.map { it.mediaMetadata.title.toString() }

    @Test fun theCarShowsFourShelves() {
        assertEquals(listOf("Favorites", "Recent", "Podcasts", "Downloads"), titles(CarLibrary.ROOT))
        assertEquals(listOf("Radio a", "Radio b"), titles("favorites"))
        assertEquals(listOf("Radio c", "Radio a"), titles("recent"))
        assertEquals("a begun episode first, then the shows", listOf("Part 2", "Moon Show"), titles("podcasts"))
        assertEquals(listOf("Part 1"), titles("downloads"))
        assertEquals(listOf("Part 3", "Part 2"), titles("show|7"))
        assertNull(library.children("nonsense"))
        assertTrue(library.children(CarLibrary.ROOT)!!.all { it.mediaMetadata.isBrowsable == true })
        favorites = emptyList()
        assertTrue("never an empty first page", titles("favorites")!!.isNotEmpty())
    }

    @Test fun aChoiceKeepsTheListItCameFrom() {
        val id = library.children("recent")!![1].mediaId
        assertEquals(CarLibrary.Chosen(a, listOf(c, a), "recent"), library.chosen(id))
        assertNull(library.chosen("station|favorites|gone"))
        val part = library.children("show|7")!![0].mediaId
        assertEquals(Started(show, episode(3)), library.entry(part))
        assertEquals("Part 3", library.item(part)?.mediaMetadata?.title)
        assertNull(library.entry("episode|x|y"))
    }

    @Test fun spokenWordsFindStationsAndShows() {
        assertEquals("Radio b", library.find("play radio b please").first().mediaMetadata.title)
        assertEquals(listOf("Part 1", "Part 2"), library.find("moon").map { it.mediaMetadata.title })
        assertEquals("the last station when nothing was said", "Radio c", library.find("").single().mediaMetadata.title)
        assertTrue(library.find("venus").isEmpty())
        assertTrue("a station without a name is not meant by everything", named("moon", listOf(a.copy(name = ""))).isEmpty())
    }

    @Test fun androidAutoReachesEverythingAndStrangersOnlyTheTransport() {
        val auto = "com.google.android.projection.gearhead"
        assertEquals(Reach.EVERYTHING, reachOf(auto, listOf(auto), trusted = false, own = "me"))
        assertEquals("a name alone proves nothing", Reach.TRANSPORT, reachOf(auto, listOf("com.curious.app"), trusted = false, own = "me"))
        assertEquals(Reach.EVERYTHING, reachOf("com.android.systemui", emptyList(), trusted = true, own = "me"))
        assertEquals(Reach.EVERYTHING, reachOf("me", listOf("me"), trusted = false, own = "me"))
        assertEquals(Reach.TRANSPORT, reachOf("com.curious.app", listOf("com.curious.app"), trusted = false, own = "me"))
    }

    @Test fun theButtonsOfTheCarWorkEvenWhenAndroidDoesNotCallItTrusted() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val session = service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo("x", 1, 1, 1, 1, false, Bundle.EMPTY, false)) as MediaLibrarySession
            fun allowed(packages: List<String>) = CarSession("me", library, { it.run() }, { packages }).onConnect(
                session, MediaSession.ControllerInfo.createTestOnlyControllerInfo("com.google.android.projection.gearhead", 1, 10_099, 0, 0, false, Bundle.EMPTY, false),
            )
            val car = allowed(listOf("com.google.android.projection.gearhead"))
            assertTrue(car.isAccepted)
            for (command in listOf(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SET_MEDIA_ITEM)) assertTrue("$command", car.availablePlayerCommands.contains(command))
            assertTrue(car.availableSessionCommands.contains(SessionCommand(CarButton.STAR.action, Bundle.EMPTY)))
            val stranger = allowed(listOf("com.curious.app"))
            assertTrue(stranger.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
            assertFalse(stranger.availablePlayerCommands.contains(Player.COMMAND_SET_MEDIA_ITEM))
            assertTrue("nothing to browse for strangers", stranger.availableSessionCommands.commands.isEmpty())
        } finally {
            service.destroy()
        }
    }

    @Test fun theCarShowsTheSongAndWhoPlaysIt() {
        val loaded = MediaMetadata.Builder().setTitle("Radio a").build()
        val state = Playback(station = a)
        assertEquals("Radio a", state.shownAs(loaded).title)
        val song = state.copy(track = Track("Miles Davis", "So What")).shownAs(loaded)
        assertEquals(listOf("So What", "Miles Davis", "Radio a"), listOf(song.title, song.artist, song.albumTitle))
        assertEquals("without an artist the station stands there", "Radio a", state.copy(track = Track(null, "News")).shownAs(loaded).artist)
        val part = state.copy(episode = EpisodeOnAir(show, episode(1), 0, null, 1f)).shownAs(loaded)
        assertEquals(listOf("Part 1", "Moon Show"), listOf(part.title, part.artist))
    }

    @Test fun aNewSongIsPassedOnOnce() {
        val player = ExoPlayer.Builder(context).build()
        val radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context)) { 0 }
        val controls = StationControls(player, radio)
        val told = mutableListOf<CharSequence?>()
        controls.addListener(object : Player.Listener { override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { told += mediaMetadata.title } })
        radio.connectionChanged(Connection(wifi = true))
        radio.start(listOf(a), a, null)
        controls.tellSong()
        radio.command(Command.Recognized(Track("Miles Davis", "So What")))
        repeat(3) { controls.tellSong() }
        assertEquals(1, told.count { it == "So What" })
        assertEquals("So What", controls.mediaMetadata.title)
        radio.release(); player.release()
    }

    @Test fun theStarInTheCarKeepsTheStation() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val radio = (service.get().onBind(Intent(LOCAL_PLAYBACK)) as PlaybackBinder).radio
            radio.connectionChanged(Connection(wifi = true))
            radio.start(listOf(a), a, null)
            val session = service.get().sessions.single()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(CommandButton.ICON_STAR_UNFILLED, session.mediaButtonPreferences.single().icon)
            LocalFavorites(context).save(listOf(a))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(CommandButton.ICON_STAR_FILLED, session.mediaButtonPreferences.single().icon)
        } finally {
            service.destroy()
        }
        assertEquals(2, carButtons(Playback(station = a, episode = EpisodeOnAir(show, episode(1), 0, null, 1f)), false) { "$it" }.size)
    }

    @Test fun whatTheCarChoosesIsPlayedByTheRadioItself() {
        val player = ExoPlayer.Builder(context).build()
        val radio = RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context)) { 0 }
        val opened = mutableListOf<String>()
        StationControls(player, radio, opened::add).apply {
            setMediaItems(listOf(MediaItem.Builder().setMediaId("one").build(), MediaItem.Builder().setMediaId("two").build()), 1, 0)
            setMediaItem(MediaItem.Builder().setMediaId("three").build(), true)
        }
        assertEquals(listOf("two", "three"), opened)
        assertEquals("nothing is put into the player behind the radio's back", 0, player.mediaItemCount)
        radio.release(); player.release()
    }

    @Test fun onlyListedPicturesAreHandedOut() {
        val pictures = Robolectric.buildContentProvider(CarPictures::class.java).create(context.packageName + ".pictures").get()
        assertThrows(FileNotFoundException::class.java) { pictures.openFile(Uri.parse("content://${context.packageName}.pictures/https%3A%2F%2Fevil.example"), "r") }
        assertNull(CarPictures.of(context, "http://plain.example/logo.png"))
        assertNull(CarPictures.of(context, ""))
        assertEquals("${context.packageName}.pictures", CarPictures.of(context, "https://a.example/logo.png")?.authority)
    }

    @Test fun theCarFindsTheAppAndTheServiceOffersItsLibrary() {
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        assertEquals(R.xml.automotive_app_desc, info.metaData.getInt("com.google.android.gms.car.application"))
        val found = context.packageManager.queryIntentServices(android.content.Intent("android.media.browse.MediaBrowserService").setPackage(context.packageName), 0)
        assertEquals("dev.sputnik.radio.PlaybackService", found.single().serviceInfo.name)
    }
}
