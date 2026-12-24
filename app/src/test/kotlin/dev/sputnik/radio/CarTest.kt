package dev.sputnik.radio

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import java.io.FileNotFoundException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

    @Test fun onlyAndroidAutoAndTheSystemMayConnect() {
        assertTrue(mayConnect("com.google.android.projection.gearhead", verified = true, trusted = false, own = "me"))
        assertFalse(mayConnect("com.google.android.projection.gearhead", verified = false, trusted = false, own = "me"))
        assertTrue(mayConnect("com.android.systemui", verified = true, trusted = true, own = "me"))
        assertFalse(mayConnect("com.curious.app", verified = true, trusted = false, own = "me"))
        assertTrue(mayConnect("me", verified = true, trusted = false, own = "me"))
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
