package dev.sputnik.radio

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Saving a text while the system's own page, which asks for the place, covers the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class TextExportTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val show = Podcast("7", "Show", feed = "https://feeds.example/rt")
    private val episode = Episode("e1", "One", "https://cdn.example/1.mp3", durationMs = 100_000, transcripts = listOf(TranscriptSource("https://cdn.example/1.vtt", "text/vtt")))
    private val carried = Station("podcast:7", "Show", "", "", listOf(Stream("https://cdn.example/1.mp3", "", 0)))
    private val playing = Playback(stationId = carried.id, title = "One", station = carried, stream = carried.streams.first(), active = true, episode = EpisodeOnAir(show, episode, 0, 100_000, 1f))
    private var playback by mutableStateOf(playing)

    private val catalog = object : PodcastCatalog by NoPodcasts {
        override fun transcript(episode: Episode) = Transcript(listOf(TranscriptLine(0, "Hello.")))
    }

    /** The page that asks for the place: it stays open until the test answers. */
    private var asked: Int? = null
    private val registry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { asked = requestCode }
    }
    private val place = Uri.parse("content://files.example/document/1")
    private val file = ByteArrayOutputStream()

    @Before fun atOnce() {
        podcastLoading = Dispatchers.Unconfined
        shadowOf(context.contentResolver).registerOutputStream(place, file)
    }
    @After fun back() { podcastLoading = Dispatchers.IO }

    private fun saveTheTranscript() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, podcasts = catalog)
            }
        }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("transcript").performScrollTo().performClick()
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptSave").performClick()
        compose.waitForIdle()
        assertNotNull("the place is asked for", asked)
    }

    @Test fun theTextArrivesAlthoughThePlayerIsConnectedAnewOnTheWayBack() {
        saveTheTranscript()
        // Back from the page: Android hands over the place while the app is still reaching for its player.
        compose.runOnUiThread {
            registry.dispatchResult(asked!!, place)
            playback = Playback(connected = false)
        }
        compose.waitForIdle()
        assertEquals("Show\nOne\n\n[0:00] Hello.\n", file.toString())
    }

    @Test fun theTextArrivesAlthoughThePlayerWasClosedMeanwhile() {
        saveTheTranscript()
        playback = Playback()
        compose.waitForIdle()
        compose.runOnUiThread { registry.dispatchResult(asked!!, place) }
        compose.waitForIdle()
        assertEquals("Show\nOne\n\n[0:00] Hello.\n", file.toString())
        compose.onAllNodesWithText("File saved.").onFirst().assertExists()
    }

    @Test fun aFileThatCannotBeWrittenIsNotCalledSaved() {
        saveTheTranscript()
        compose.runOnUiThread { registry.dispatchResult(asked!!, Uri.parse("content://nobody.example/1")) }
        compose.waitForIdle()
        compose.onAllNodesWithText("The file could not be saved.").onFirst().assertExists()
    }

    @Test fun aStorageAppThatCannotEmptyFilesGetsTheTextToo() {
        val modes = mutableListOf<String>()
        writeText("text") { mode -> modes += mode; if (mode == "wt") throw IllegalArgumentException("mode") else file }
        assertEquals(listOf("wt", "w"), modes)
        assertEquals("text", file.toString())
        assertThrows(IOException::class.java) { writeText("text") { null } }
    }

    @Test fun theTextOutlivesTheAppAndIsHandedOutOnce() {
        val waiting = File(folder.root, "outgoing.txt")
        OutgoingText(waiting).apply { hold("long text"); keep() }
        val afterANewStart = OutgoingText(waiting)
        assertEquals("long text", afterANewStart.take())
        assertNull(afterANewStart.take())
        assertFalse(waiting.exists())
    }

    @Test fun whatPlaysStaysOnDisplayWhileThePlayerIsLookedFor() {
        var found by mutableStateOf<Playback?>(null)
        var shown: Playback? = null
        compose.setContent { shown = stillKnown(found) }
        compose.runOnIdle { assertEquals(Playback(connected = false), shown); found = playing }
        compose.runOnIdle { assertEquals(playing, shown); found = null }
        compose.runOnIdle { assertEquals(playing.copy(connected = false), shown); found = Playback() }
        compose.runOnIdle { assertEquals(Playback(), shown) }
    }
}
