package dev.sputnik.radio

import android.app.Application
import android.app.job.JobScheduler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class TranscriptLibraryTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val show = Podcast("7", "Moon Show", feed = "https://feeds.example/m")
    private fun episode(n: Int) = Episode("e$n", "Episode $n", "https://cdn.example/$n.mp3", publishedAt = n * 1000L, durationMs = 100_000)
    private fun made(vararg lines: String, complete: Boolean = true) = OwnTranscript(Transcript(lines.mapIndexed { i, it -> TranscriptLine(i * 10_000L, it) }), 90_000, complete, Spoken.EN)

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined; TranscriptDesk.work.value = emptyList() }
    @After fun restore() { podcastLoading = Dispatchers.IO; TranscriptDesk.work.value = emptyList() }

    private inner class Shelf : OwnTranscripts {
        override val work = MutableStateFlow(emptyList<TranscriptWork>())
        override val languages = Spoken.entries.toSet()
        val asked = mutableListOf<String>()
        val texts = mutableListOf(
            WrittenText(Started(show, episode(1)), made("The moon rises.", "Nothing here.", "Moon again.")),
            WrittenText(Started(show, episode(2)), made("Only the sun.", complete = false)),
        )
        override fun offered(podcast: Podcast, episode: Episode) = true
        override fun read(podcast: Podcast, episode: Episode) = texts.firstOrNull { it.entry.episode.id == episode.id }?.made
        override fun remove(podcast: Podcast, episode: Episode) { texts.removeAll { it.entry.episode.id == episode.id } }
        override fun missing(spoken: Spoken) = 0L
        override fun start(podcast: Podcast, episode: Episode, spoken: Spoken) { asked += "now ${episode.id} $spoken" }
        override fun startLater(wanted: List<Pair<Started, Spoken>>) { asked += "later " + wanted.joinToString { it.first.episode.id } }
        override fun cancelLater(podcast: Podcast, episode: Episode) { asked += "cancel ${episode.id}" }
        override fun stop() = Unit
        override fun all() = texts.toList()
        override fun modelBytes() = 0L
        override fun forgetModels() = Unit
    }

    private val own = Shelf()
    private val commands = mutableListOf<Command>()
    private var route by mutableStateOf<PodcastRoute>(PodcastRoute.Browse)
    private val files = object : EpisodeFiles by NoEpisodeFiles {
        override fun kept() = listOf(Started(show, episode(1)), Started(show, episode(2)), Started(show, episode(3)))
        override fun state(podcast: Podcast, episode: Episode) = Saved.YES
        override fun bytes() = 0L
    }

    private fun open(at: PodcastRoute, playback: Playback = Playback()) {
        route = at
        compose.setContent { SputnikTheme(false) { PodcastScreen(route, NoPodcasts, playback, commands::add, { route = it }, {}, files, own) {} } }
        compose.waitForIdle()
    }

    @Test fun aWordIsFoundInAllTranscriptsAndATapPlaysThatPlace() {
        open(PodcastRoute.Browse)
        compose.onNodeWithTag("transcriptsOpen").performScrollTo().assertTextContains("2 transcripts to read and search").performClick()
        compose.onNodeWithTag("text-1").assertTextContains("Written up to 1:30")
        compose.onNodeWithTag("transcriptsQuery").performTextInput("moon")
        compose.onNodeWithTag("hit-0").assertTextContains("Episode 1").assertTextContains("2 passages")
        compose.onNodeWithTag("hit-1").assertDoesNotExist()
        compose.onNodeWithTag("passage-0-1").assertTextContains("Moon again.").performClick()
        assertEquals(listOf(Command.PlayEpisode(show, episode(1)), Command.Seek(20_000)), commands)
        compose.onNodeWithTag("transcriptsQuery").performTextReplacement("venus")
        compose.onNodeWithText("Nobody says that in your transcripts.").assertExists()
        compose.onNodeWithTag("podcastBack").performClick()
        assertEquals(PodcastRoute.Browse, route)
    }

    @Test fun aTranscriptOpensFromTheListAndIsGoneThereAfterDeleting() {
        open(PodcastRoute.Transcripts)
        compose.onNodeWithTag("text-0").performClick()
        compose.onNodeWithTag("line-0").assertTextContains("The moon rises.")
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptDelete").performClick()
        compose.onNodeWithTag("confirmTranscriptDelete").performClick()
        compose.onNodeWithTag("text-0").assertTextContains("Episode 2")
        compose.onNodeWithTag("text-1").assertDoesNotExist()
    }

    @Test fun severalEpisodesAreWrittenDownNowOrWhenCharging() {
        open(PodcastRoute.Downloads)
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        compose.onNodeWithTag("writePicked").performClick()
        compose.onNodeWithText("Create 3 transcripts?").assertExists()
        compose.onNodeWithTag("writeCharging").performClick()
        assertEquals(listOf("later e3, e2, e1"), own.asked.map { it.split(" ", limit = 2).let { (a, b) -> a + " " + b.split(", ").sortedDescending().joinToString() } })
        compose.onNodeWithTag("podcastTitle").assertTextEquals("Downloaded")
    }

    @Test fun heardEpisodesArePickedWithOneTap() {
        open(PodcastRoute.Downloads, Playback(podcasts = PodcastLibrary().mark(show, episode(2), true, 5)))
        compose.onNodeWithTag("pickHeard").performClick()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("1 selected")
        compose.onNodeWithTag("kept-1").assertIsOn()
    }

    @Test fun whatWaitsForTheChargerSaysSoAndCanBeCalledOff() {
        own.work.value = listOf(TranscriptWork(transcriptKey(show, episode(3)), TranscriptStep.PLANNED))
        open(PodcastRoute.Downloads)
        compose.onNodeWithTag("kept-0").assertTextContains("transcript when charging", substring = true)
        compose.onNodeWithTag("keptTranscript-0").performClick()
        compose.onNodeWithTag("transcriptPlanned").assertExists()
        compose.onNodeWithTag("cancelPlan").performClick()
        assertEquals(listOf("cancel e3"), own.asked)
    }

    @Test fun thePlanSurvivesARestartAndRunsOnlyWhileCharging() {
        val plan = TranscriptPlan(context)
        plan.add(listOf(Started(show, episode(1)) to Spoken.DE, Started(show, episode(2)) to Spoken.RU))
        plan.add(listOf(Started(show, episode(1)) to Spoken.EN))
        assertEquals(setOf("e1" to Spoken.EN, "e2" to Spoken.RU), TranscriptPlan(context).entries().map { it.first.episode.id to it.second }.toSet())
        assertEquals(2, TranscriptDesk.work.value.count { it.step == TranscriptStep.PLANNED })
        val job = context.getSystemService(JobScheduler::class.java).allPendingJobs.single()
        assertTrue(job.isRequireCharging && job.isPersisted)
        assertEquals("the model is not here yet, so an unmetered connection is needed", android.app.job.JobInfo.NETWORK_TYPE_UNMETERED, job.networkType)
        plan.remove(Started(show, episode(1)).key)
        plan.remove(Started(show, episode(2)).key)
        assertTrue(context.getSystemService(JobScheduler::class.java).allPendingJobs.isEmpty())
        assertTrue(TranscriptDesk.work.value.isEmpty())
    }

    @Test fun aPublishedTextIsKeptAndReadWithoutAConnectionTheNextTime() {
        val texts = LocalOwnTranscripts(context, files)
        val text = Transcript(listOf(TranscriptLine(0, "Hello.", "Anna"), TranscriptLine(5, "Yes.", "Ben")))
        assertEquals(text, texts.published(show, episode(1)) { text })
        assertEquals(text, texts.published(show, episode(1)) { throw IOException("offline") })
        assertTrue(texts.all().single().made.published)
        texts.remove(show, episode(1))
        assertThrows(IOException::class.java) { texts.published(show, episode(1)) { throw IOException("offline") } }
    }

    @Test fun textsOfEarlierVersionsAreFoundByTheirEpisodeAndRestoredOnesAreAdded() {
        val dir = File(folder.root, "texts")
        val shelf = TranscriptShelf(dir)
        shelf.write(show, episode(1), made("Old."))
        val file = dir.listFiles().orEmpty().single()
        file.writeText("""{"spoken":"EN","doneMs":90000,"complete":true,"lines":[{"at":0,"text":"Old."}]}""")
        assertTrue(shelf.all(emptyList()).isEmpty())
        assertEquals("e1", shelf.all(listOf(Started(show, episode(1)))).single().entry.episode.id)
        val texts = LocalOwnTranscripts(context, files)
        texts.put(own.texts)
        assertEquals(setOf("e1", "e2"), texts.all().map { it.entry.episode.id }.toSet())
    }

    @Test fun picturesForReview() {
        RuntimeEnvironment.setQualifiers("+de")
        open(PodcastRoute.Transcripts)
        compose.onNodeWithTag("transcriptsQuery").performTextInput("moon")
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/transcripts-de.png")
        compose.runOnIdle { route = PodcastRoute.Downloads }
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        compose.onNodeWithTag("writePicked").performClick()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/write-many-de.png")
    }
}
