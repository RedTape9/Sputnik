package dev.sputnik.radio

import android.app.DownloadManager
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS")
class EpisodeFilesTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val downloads get() = shadowOf(context.getSystemService(DownloadManager::class.java))
    private val show = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily")
    private val episode = Episode("e1", "Episode one", "https://cdn.example/one.mp3?token=1", publishedAt = 1000, durationMs = 40 * 60_000L)
    private val plainEpisode = episode.copy(id = "e2", title = "Plain", audio = "http://cdn.example/two.mp3")
    private var allowPlain = false
    private var limits = Profiles()
    private val folders = FakeFolders()
    private fun files() = LocalEpisodeFiles(context, plain = { allowPlain }, rules = { limits }, folders = folders, aside = { it() })

    /** A folder the listener picked, kept in memory. */
    private class FakeFolders : SharedFolders {
        val kept = mutableMapOf<String, Pair<String, Long>>()
        var writable = true
        override fun put(folder: String, file: File, name: String, type: String): String? {
            if (!writable) return null
            val address = "$folder/document/${kept.size}"
            kept[address] = "$name ($type)" to file.length()
            return address
        }
        override fun size(address: String) = kept[address]?.second
        override fun delete(address: String) { kept.remove(address) }
        override fun name(folder: String) = "My podcasts"
    }

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined }
    @After fun restore() { podcastLoading = Dispatchers.IO }

    private fun lastId() = context.getSharedPreferences("episode-files", Context.MODE_PRIVATE).all
        .filterKeys { it.startsWith("id:") }.values.maxOf { it as Long }

    /** What Android's download service does when it finishes: the file is there and the row says so. */
    private fun finish(files: LocalEpisodeFiles, status: Int = DownloadManager.STATUS_SUCCESSFUL) {
        val request = downloads.getRequest(lastId())
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            val name = shadowOf(request).destination.lastPathSegment!!
            File(context.getExternalFilesDir("podcasts"), name).apply { parentFile?.mkdirs(); writeBytes(ByteArray(2_500_000)) }
        }
        shadowOf(request).status = status
        assertNotNull(files)
    }

    @Test fun anEpisodeIsHandedToAndroidsDownloadServiceUnderTheListenersLimits() {
        limits = Profiles(wifiOnly = true, blockRoaming = true)
        val files = files()
        assertEquals(Saved.NO, files.state(show, episode))
        assertTrue(files.save(show, episode))
        assertEquals(Saved.LOADING, files.state(show, episode))
        val request = shadowOf(downloads.getRequest(lastId()))
        assertEquals("https://cdn.example/one.mp3?token=1", request.uri.toString())
        assertEquals("Episode one", request.title.toString())
        assertEquals("The Daily", request.description.toString())
        assertTrue(request.destination.toString(), request.destination.toString().endsWith(".mp3") && "/podcasts/" in request.destination.toString())
        assertFalse(request.allowedOverMetered)
        assertFalse(request.allowedOverRoaming)
        assertNull(files.local(show, episode))
        assertTrue(files.save(show, episode))
        assertEquals("asking twice starts one download", 1, downloads.requestCount)
    }

    @Test fun aFinishedDownloadIsKnownAfterARestartAndCanBeTakenOffTheDevice() {
        val files = files()
        files.save(show, episode)
        finish(files)
        assertEquals(Saved.YES, files.state(show, episode))
        val again = files()
        assertEquals(Saved.YES, again.state(show, episode))
        val address = again.local(show, episode)!!
        assertTrue(address, address.startsWith("file:///"))
        assertEquals(listOf(Started(show, episode)), again.kept())
        assertEquals(2_500_000L, again.bytes())
        again.remove(show, episode)
        assertEquals(Saved.NO, again.state(show, episode))
        assertNull(again.local(show, episode))
        assertTrue(again.kept().isEmpty())
        assertFalse(File(java.net.URI(address)).exists())
    }

    @Test fun aFailedDownloadSaysSoAndCanBeStartedAgain() {
        val files = files()
        files.save(show, episode)
        finish(files, DownloadManager.STATUS_FAILED)
        assertEquals(Saved.FAILED, files.state(show, episode))
        assertTrue(files.save(show, episode))
        assertEquals(Saved.LOADING, files.state(show, episode))
        assertEquals(1, files.kept().size)
    }

    @Test fun anUnencryptedEpisodeIsDownloadedOnlyWhenPlainStreamsAreAllowed() {
        assertFalse(files().save(show, plainEpisode))
        assertEquals(0, downloads.requestCount)
        allowPlain = true
        assertTrue(files().save(show, plainEpisode))
    }

    @Test fun aFileThatDisappearedIsNoLongerCountedAsSaved() {
        val files = files()
        files.save(show, episode)
        finish(files)
        File(java.net.URI(files.local(show, episode)!!)).delete()
        assertEquals(Saved.NO, files.state(show, episode))
        assertTrue(files.kept().isEmpty())
    }

    @Test fun aSavedEpisodePlaysFromTheDeviceEvenWithoutAnyConnection() {
        val player = ExoPlayer.Builder(context).build()
        val radio = RadioPlayer(
            player, ListeningPreferences(context), LocalTracks(context), LocalListening(context),
            savedCopy = { _, heard -> "file:///data/podcasts/one.mp3".takeIf { heard.id == "e1" } },
        ) { 0L }
        radio.command(Command.Network(Profiles(wifiOnly = true)))
        radio.connectionChanged(null)
        radio.command(Command.PlayEpisode(show, episode))
        assertNull(radio.state.value.blocked)
        assertEquals("file:///data/podcasts/one.mp3", player.currentMediaItem?.localConfiguration?.uri.toString())
        radio.command(Command.PlayEpisode(show, plainEpisode.copy(audio = "https://cdn.example/two.mp3")))
        assertEquals(Block.OFFLINE, radio.state.value.blocked)
        radio.release()
        player.release()
    }

    private val catalog = object : PodcastCatalog {
        var offline = false
        override fun search(term: String, country: String) = emptyList<Podcast>()
        override fun top(country: String): List<Podcast> = if (offline) throw IOException("offline") else listOf(show)
        override fun episodes(podcast: Podcast): List<Episode> = if (offline) throw IOException("offline") else listOf(episode, plainEpisode)
    }

    private fun open(files: EpisodeFiles, commands: MutableList<Command> = mutableListOf(), downloads: Boolean = false) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, commands::add, podcasts = catalog, episodeFiles = files) }
        if (downloads) {
            compose.onNodeWithTag("placeLibrary").performClick()
            return compose.onNodeWithTag("libraryDownloads").performClick().let {}
        }
        compose.onNodeWithTag("startPodcasts").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen"))
        compose.onNodeWithTag("podcastsOpen").performClick()
    }

    @Test fun anEpisodeIsSavedFromItsShowAndTheButtonFollowsItsFate() {
        val files = files()
        open(files)
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").performClick()
        compose.onAllNodesWithContentDescription("Download for offline listening").onFirst().assertExists()
        compose.onNodeWithTag("download-0").performClick()
        compose.onAllNodesWithText("Download started", substring = true).onFirst().assertExists()
        compose.onNodeWithContentDescription("Downloading. Tap to cancel.").assertExists()
        // On this small screen the message covers the next row for a moment.
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("download-1"))
        compose.onNodeWithTag("download-1").performClick()
        compose.onAllNodesWithText("cannot be downloaded", substring = true).onFirst().assertExists()
        assertEquals(1, downloads.requestCount)
        compose.onNodeWithTag("download-0").performClick()
        compose.onNodeWithContentDescription("Downloading. Tap to cancel.").assertDoesNotExist()
        assertEquals(Saved.NO, files.state(show, episode))
    }

    @Test fun whatIsOnTheDeviceIsListedFirstPlaysWithoutTheCatalogAndCanBeDeletedTogether() {
        val files = files()
        files.save(show, episode)
        finish(files)
        catalog.offline = true
        val commands = mutableListOf<Command>()
        open(files, commands, downloads = true)
        compose.onNodeWithTag("downloadsTotal").assertTextEquals("1 episode, 2 MB")
        compose.onNodeWithTag("kept-0").assertTextContains("Episode one").performClick()
        assertEquals(listOf<Command>(Command.PlayEpisode(show, episode)), commands)
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        compose.onNodeWithTag("deletePicked").performClick()
        compose.onNodeWithTag("confirmDeleteEpisodes").performClick()
        compose.onNodeWithTag("kept-0").assertDoesNotExist()
        assertTrue(files.kept().isEmpty())
    }

    /** The message about the download must leave the menu's button free, so nothing waits for it to go. */
    @Config(qualifiers = "en-rUS-w390dp-h844dp")
    @Test fun thePlayingEpisodeIsSavedAndDeletedFromThePlayersMenu() {
        val files = files()
        val carried = episode.asStation(show)
        val playing = Playback(carried.id, carried.name, station = carried, stream = carried.streams.first(), active = true, episode = EpisodeOnAir(show, episode, 0, 100_000, 1f))
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playing, { _, _ -> }, {}, {}, {}, podcasts = catalog, episodeFiles = files) }
        compose.onNodeWithTag("expandPlayer").performClick()
        fun menu() = compose.onNodeWithTag("playerMore").performScrollTo().performClick().let { compose.onNodeWithTag("playerDownload").performScrollTo() }
        menu().assertTextContains("Download").performClick()
        assertEquals(Saved.LOADING, files.state(show, episode))
        finish(files)
        menu().assertTextContains("Downloaded", substring = true).performClick()
        assertEquals("only after a question", Saved.YES, files.state(show, episode))
        compose.onNodeWithTag("confirmDeleteEpisodes").performClick()
        assertEquals(Saved.NO, files.state(show, episode))
    }

    private val tree = "content://com.android.externalstorage.documents/tree/primary%3APodcasts"

    @Test fun aFinishedEpisodeIsCarriedIntoTheFolderTheListenerChoseUnderAReadableName() {
        val files = files()
        assertNull(files.folderName)
        files.folder = tree
        assertEquals("My podcasts", files.folderName)
        assertEquals("another instance, such as the player's, sees the same folder", tree, LocalEpisodeFiles(context).folder)
        files.save(show, episode)
        finish(files)
        assertEquals(Saved.YES, files.state(show, episode))
        assertEquals(listOf("The Daily - Episode one.mp3 (audio/mpeg)" to 2_500_000L), folders.kept.values.toList())
        assertEquals("$tree/document/0", files.local(show, episode))
        assertEquals(2_500_000L, files.bytes())
        assertTrue("nothing is left behind in the app's own folder", context.getExternalFilesDir("podcasts")!!.listFiles().orEmpty().isEmpty())
        files.remove(show, episode)
        assertTrue(folders.kept.isEmpty())
        assertEquals(Saved.NO, files.state(show, episode))
    }

    @Test fun anEpisodeStaysInTheAppsFolderWhenTheChosenFolderCannotBeWritten() {
        val files = files()
        files.folder = tree
        folders.writable = false
        files.save(show, episode)
        finish(files)
        assertEquals(Saved.YES, files.state(show, episode))
        assertTrue(files.local(show, episode)!!.startsWith("file:"))
    }

    @Test fun anEpisodeTheListenerDeletedFromTheirFolderCountsAsNotSaved() {
        val files = files()
        files.folder = tree
        files.save(show, episode)
        finish(files)
        files.settle()
        assertEquals(Saved.YES, files.state(show, episode))
        folders.kept.clear()
        assertEquals(Saved.NO, files.state(show, episode))
        assertTrue(files.kept().isEmpty())
    }

    @Test fun changingTheFolderLeavesEarlierEpisodesWhereTheyAre() {
        val files = files()
        files.save(show, episode)
        finish(files)
        assertEquals(Saved.YES, files.state(show, episode))
        files.folder = tree
        assertTrue(files.local(show, episode)!!.startsWith("file:"))
        files.folder = null
        assertNull(files.folder)
    }
}
