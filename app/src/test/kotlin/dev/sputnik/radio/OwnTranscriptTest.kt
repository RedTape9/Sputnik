package dev.sputnik.radio

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class OwnTranscriptTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val show = Podcast("7", "Радио-Т", feed = "https://feeds.example/rt")
    private val episode = Episode("e1", "Радио-Т 1043", "https://cdn.example/1.mp3", durationMs = 100_000)

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined; TranscriptDesk.work.value = emptyList() }
    @After fun restore() { podcastLoading = Dispatchers.IO; TranscriptDesk.work.value = emptyList() }

    // --- the work itself

    private val shelf by lazy { TranscriptShelf(File(folder.root, "texts")) }
    private val reports = mutableListOf<Pair<TranscriptStep, Float?>>()
    private val readFrom = mutableListOf<Long>()
    private var stopAfter = Int.MAX_VALUE
    private var fetched = 0

    /** Says one sentence for every stretch it hears. */
    private inner class Pretended : LoadedSpeech {
        var closed = false
        var heard = 0
        override fun words(sound: FloatArray): List<TranscriptLine> { heard++; return listOf(TranscriptLine(0, "Слово.")) }
        override fun close() { closed = true }
    }
    private val speech = Pretended()

    private val minute = object : EpisodeSound {
        override fun read(address: String, fromMs: Long, going: () -> Boolean, length: (Long) -> Unit, hear: (FloatArray) -> Unit) {
            readFrom += fromMs
            length(60_000)
            var at = fromMs
            while (at < 60_000 && going()) { hear(FloatArray(SPEECH_RATE)); at += 1_000 }
        }
    }

    private fun models(there: Boolean) = ModelStore(File(folder.root, "speech")) { _, _ -> fetched++; throw IOException("no server") }.also { store ->
        if (there) GIGA_MODEL.files.forEach { file -> store.file(GIGA_MODEL, file).let { it.parentFile?.mkdirs(); RandomAccessFile(it, "rw").use { f -> f.setLength(file.bytes) } } }
    }

    private fun job(there: Boolean = true, network: TranscriptProblem? = null, space: Long = Long.MAX_VALUE, sound: EpisodeSound = minute, load: (Spoken) -> LoadedSpeech = { speech }) =
        TranscriptJob(shelf, models(there), sound, { network }, { space }, load, { step, share -> reports += step to share }, { speech.heard < stopAfter })
            .run(show, episode, "file:///e.mp3", Spoken.RU)

    @Test fun anEpisodeIsWrittenDownToItsEnd() {
        assertNull(job())
        val made = shelf.read(show, episode)
        assertEquals(true, made?.complete)
        assertEquals(60_000L, made?.doneMs)
        assertEquals(TranscriptStep.WRITING to 1f, reports.last())
        assertTrue(speech.closed)
        assertEquals(0, fetched)
    }

    @Test fun stoppedWorkIsKeptAndGoesOnThere() {
        stopAfter = 1
        assertNull(job())
        val half = shelf.read(show, episode)
        assertEquals(false, half?.complete)
        stopAfter = Int.MAX_VALUE
        assertNull(job())
        assertEquals(listOf(0L, half?.doneMs), readFrom)
        assertEquals(true, shelf.read(show, episode)?.complete)
        // Asked once more, there is nothing left to do.
        assertNull(job())
        assertEquals(2, readFrom.size)
    }

    @Test fun whatStandsInTheWayIsNamed() {
        assertEquals(TranscriptProblem.WIFI_ONLY, job(there = false, network = TranscriptProblem.WIFI_ONLY))
        assertEquals(TranscriptProblem.SPACE, job(there = false, space = 1_000))
        assertEquals(0, fetched)
        assertEquals(TranscriptProblem.NETWORK, job(there = false))
        // With the model on the phone neither a connection nor space for it is needed.
        assertNull(job(network = TranscriptProblem.NETWORK, space = 0))
    }

    @Test fun unreadableSoundAndTooLittleMemoryAreToldApart() {
        val broken = object : EpisodeSound {
            override fun read(address: String, fromMs: Long, going: () -> Boolean, length: (Long) -> Unit, hear: (FloatArray) -> Unit) = throw IOException("broken")
        }
        assertEquals(TranscriptProblem.SOUND, job(sound = broken))
        assertTrue(speech.closed)
        assertEquals(TranscriptProblem.MEMORY, job(load = { throw ai.onnxruntime.OrtException("no memory") }))
    }

    @Test fun onlyPhonesThatCanDoItAreOfferedIt() {
        assertEquals(emptySet<Spoken>(), spokenFor(false, 8_000_000_000))
        assertEquals(emptySet<Spoken>(), spokenFor(true, 2_000_000_000))
        assertEquals(setOf(Spoken.RU, Spoken.EN), spokenFor(true, 3_700_000_000))
        assertEquals(Spoken.entries.toSet(), spokenFor(true, 7_500_000_000))
    }

    @Test fun allChannelsBecomeOneWhateverTheFormat() {
        val shorts = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder()).apply { listOf(16384, 0, 8192, 8192, -16384, -16384).forEach { putShort(it.toShort()) }; flip() }
        assertArrayEquals(floatArrayOf(0.25f, 0.25f, -0.5f), PcmShape(44_100, 2, false).mono(shorts), 1e-6f)
        assertArrayEquals(floatArrayOf(-0.5f), PcmShape(44_100, 2, false).mono(shorts, 2), 1e-6f)
        assertEquals(0, PcmShape(44_100, 2, false).mono(shorts, 9).size)
        val floats = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).apply { putFloat(0.5f); putFloat(-1f); flip() }
        assertArrayEquals(floatArrayOf(0.5f, -1f), PcmShape(48_000, 1, true).mono(floats), 1e-6f)
    }

    @Test fun theServiceEndsWhenThereIsNothingToDo() {
        val service = Robolectric.buildService(TranscriptService::class.java, Intent()).create().startCommand(0, 1)
        assertTrue(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        val stop = Robolectric.buildService(TranscriptService::class.java, Intent().setAction(TranscriptService.STOP)).create().startCommand(0, 1)
        assertTrue(org.robolectric.Shadows.shadowOf(stop.get()).isStoppedBySelf)
        stop.destroy()
    }

    // --- the screen

    private class Pretending(override val languages: Set<Spoken> = Spoken.entries.toSet()) : OwnTranscripts {
        override val work = MutableStateFlow(emptyList<TranscriptWork>())
        var made: OwnTranscript? = null
        val asked = mutableListOf<String>()
        var models = 250_000_000L
        override fun offered(podcast: Podcast, episode: Episode) = true
        override fun read(podcast: Podcast, episode: Episode) = made
        override fun remove(podcast: Podcast, episode: Episode) { asked += "remove ${episode.id}"; made = null }
        override fun missing(spoken: Spoken) = modelFor(spoken).let { if (it == GIGA_MODEL) 0 else it.bytes }
        override fun start(podcast: Podcast, episode: Episode, spoken: Spoken) { asked += "start ${episode.id} $spoken" }
        var here = true
        override fun ready(podcast: Podcast, episode: Episode) = here
        override fun fetchAndStart(podcast: Podcast, episode: Episode, spoken: Spoken) { asked += "fetch ${episode.id} $spoken" }
        override fun cancelLater(podcast: Podcast, episode: Episode) { asked += "cancel ${episode.id}" }
        override fun stop() { asked += "stop" }
        override fun modelBytes() = models
        override fun forgetModels() { asked += "forget"; models = 0 }
    }

    private val own = Pretending()
    private val commands = mutableListOf<Command>()
    private var closed = false
    private fun page(on: Episode = episode, with: OwnTranscripts = own) =
        compose.setContent { SputnikTheme(false) { OwnTranscriptPage(EpisodeOnAir(show, on, 12_000, 100_000, 1f), with, commands::add) { closed = true } } }

    @Test fun theOfferGuessesTheLanguageAndNamesTheDownload() {
        page()
        compose.onNodeWithTag("spoken-RU").assertIsSelected()
        compose.onNodeWithTag("transcriptFetch").assertTextContains("already", substring = true)
        compose.onNodeWithTag("spoken-DE").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("transcriptFetch").assertTextContains("490 MB", substring = true)
        compose.onNodeWithTag("startTranscript").performClick()
        assertEquals(listOf("start e1 DE"), own.asked)
    }

    @Test fun anEpisodeThatIsNotOnThePhoneIsFetchedFirst() {
        own.here = false
        page()
        compose.onNodeWithTag("episodeFirst").assertExists()
        compose.onNodeWithTag("startTranscript").assertTextEquals("Download and write").performClick()
        own.work.value = listOf(TranscriptWork(transcriptKey(show, episode), TranscriptStep.EPISODE))
        compose.onNodeWithTag("transcriptProgress").assertTextEquals("The episode is being downloaded")
        compose.onNodeWithTag("stopTranscript").performClick()
        assertEquals(listOf("fetch e1 RU", "cancel e1"), own.asked)
    }

    /** A phone on which [states] are seen one after the other. */
    private class Arriving(private val accepts: Boolean, vararg states: Saved) : EpisodeFiles by NoEpisodeFiles {
        private val coming = states.toMutableList()
        override fun save(podcast: Podcast, episode: Episode) = accepts
        override fun state(podcast: Podcast, episode: Episode) = if (coming.size > 1) coming.removeAt(0) else coming.first()
    }
    private fun later() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))

    @Test fun theWritingBeginsWhenTheEpisodeIsHereAndTheAppInSight() {
        var tries = 0
        EpisodeThenText.wait(Started(show, episode), Arriving(true, Saved.LOADING, Saved.YES)) { ++tries == 2 }
        assertEquals(TranscriptStep.EPISODE, TranscriptDesk.work.value.single().step)
        assertEquals(0, tries)
        later()
        assertEquals("out of sight, so it waits on", TranscriptStep.EPISODE, TranscriptDesk.work.value.single().step)
        later()
        assertEquals(2, tries)
        assertTrue(TranscriptDesk.work.value.isEmpty())
    }

    @Test fun anEpisodeThatDoesNotArriveIsReportedAndWaitingCanBeEnded() {
        EpisodeThenText.wait(Started(show, episode), Arriving(false, Saved.NO)) { true }
        assertEquals(TranscriptProblem.EPISODE, TranscriptDesk.work.value.single().problem)
        TranscriptDesk.work.value = emptyList()
        EpisodeThenText.wait(Started(show, episode), Arriving(true, Saved.LOADING)) { true }
        EpisodeThenText.forget(transcriptKey(show, episode))
        later()
        assertTrue(TranscriptDesk.work.value.isEmpty())
    }

    @Test fun languagesThePhoneCannotManageAreNotOffered() {
        page(with = Pretending(GIGA_MODEL.languages))
        compose.onNodeWithTag("spoken-DE").assertDoesNotExist()
        compose.onNodeWithTag("spoken-RU").assertExists()
    }

    @Test fun progressIsShownAndTheTextCanBeReadMeanwhile() {
        own.made = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Привет."), TranscriptLine(10_000, "Дальше."))), 48_000, false, Spoken.RU)
        own.work.value = listOf(TranscriptWork(transcriptKey(show, episode), TranscriptStep.WRITING, 0.48f))
        page()
        compose.onNodeWithTag("transcriptProgress").assertTextContains("48 %", substring = true)
        compose.onNodeWithTag("stopTranscript").performClick()
        assertEquals(listOf("stop"), own.asked)
        compose.onNodeWithTag("readSoFar").performScrollTo().performClick()
        compose.onNodeWithTag("line-1").assertIsSelected().performClick()
        assertEquals(Command.Seek(10_000), commands.last())
        compose.onNodeWithText("not finished", substring = true).assertExists()
    }

    @Test fun aFailureSaysWhyAndCanBeTriedAgain() {
        own.work.value = listOf(TranscriptWork(transcriptKey(show, episode), TranscriptStep.FAILED, problem = TranscriptProblem.WIFI_ONLY))
        page()
        compose.onNodeWithTag("transcriptProblem").assertTextContains("Wi-Fi only", substring = true)
        compose.onNodeWithTag("startTranscript").performClick()
        assertEquals(listOf("start e1 RU"), own.asked)
    }

    @Test fun aFinishedTextOpensAtOnce() {
        own.made = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Привет."))), 100_000, true, Spoken.RU)
        page()
        compose.onNodeWithTag("line-0").assertTextContains("Привет.")
        compose.onNodeWithText("Your phone wrote this text", substring = true).assertExists()
        compose.onNodeWithTag("transcriptClose").performClick()
        assertTrue(closed)
    }

    private val finished = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Привет."), TranscriptLine(30_000, "Дальше."))), 100_000, true, Spoken.RU)
    private fun clipboard() = context.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    @Test fun theWholeTextOrOnePassageCanBeCopied() {
        own.made = finished
        page()
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptCopy").performClick()
        assertEquals("Привет.\n\nДальше.", clipboard())
        compose.onNodeWithText("Text copied.").assertExists()
        compose.onNodeWithTag("line-1").performTouchInput { longClick() }
        assertEquals("Дальше.", clipboard())
        assertTrue("copying does not jump", commands.isEmpty())
    }

    @Test fun theTextIsDeletedOnlyAfterAQuestion() {
        own.made = finished
        page()
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptDelete").performClick()
        assertTrue(own.asked.isEmpty())
        compose.onNodeWithTag("confirmTranscriptDelete").performClick()
        assertEquals(listOf("remove e1"), own.asked)
        assertTrue(closed)
    }

    @Test fun whileThePhoneIsWritingTheTextCannotBeDeleted() {
        own.made = finished.copy(complete = false)
        own.work.value = listOf(TranscriptWork(transcriptKey(show, episode), TranscriptStep.WRITING, 0.5f))
        page()
        compose.onNodeWithTag("readSoFar").performScrollTo().performClick()
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptCopy").assertExists()
        compose.onNodeWithTag("transcriptDelete").assertDoesNotExist()
    }

    @Test fun theTextIsSavedWhereTheListenerChooses() {
        own.made = finished
        val target = File(folder.root, "out.txt")
        var name: String? = null
        val registry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {
                name = (input as NewFile).name
                dispatchResult(requestCode, android.net.Uri.fromFile(target))
            }
        }
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        org.robolectric.Shadows.shadowOf(context.contentResolver).registerOutputStream(android.net.Uri.fromFile(target), target.outputStream())
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
                androidx.compose.runtime.CompositionLocalProvider(LocalNotices provides androidx.compose.runtime.remember { Notices() }) { SputnikTheme(false) { OwnTranscriptPage(EpisodeOnAir(show, episode, 0, 100_000, 1f), own, commands::add) {} } }
            }
        }
        compose.onNodeWithTag("transcriptSave").performClick()
        compose.waitForIdle()
        assertEquals("Радио-Т - Радио-Т 1043.txt", name)
        assertEquals("Радио-Т\nРадио-Т 1043\n\n[0:00] Привет.\n\n[0:30] Дальше.\n", target.readText())
        compose.onNodeWithText("File saved.").assertExists()
    }

    @Test fun aDeletedTextIsGoneFromTheShelf() {
        shelf.write(show, episode, finished)
        assertTrue(shelf.has(show, episode))
        shelf.remove(show, episode)
        assertFalse(shelf.has(show, episode))
    }

    @Test fun aTapInTheTextOfAnotherEpisodeStartsThatEpisodeFirst() {
        own.made = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Привет."), TranscriptLine(30_000, "Дальше."))), 100_000, true, Spoken.RU)
        val files = object : EpisodeFiles by NoEpisodeFiles {
            override fun kept() = listOf(Started(show, episode))
            override fun state(podcast: Podcast, episode: Episode) = Saved.YES
        }
        compose.setContent { SputnikTheme(false) { PodcastScreen(PodcastRoute.Downloads, NoPodcasts, Playback(), commands::add, {}, {}, files, own) {} } }
        compose.onNodeWithTag("keptTranscript-0").performClick()
        compose.onNodeWithTag("line-1").performClick()
        assertEquals(listOf(Command.PlayEpisode(show, episode), Command.Seek(30_000)), commands)
    }

    @Test fun theModelsCanBeDeletedAgain() {
        compose.setContent { SputnikTheme(false) { PodcastSettingsDialog(AppFolderOnly(), RememberedNews(), own, { { } }, { { } }) {} } }
        compose.onNodeWithTag("speechModels").performScrollTo().assertTextContains("250 MB", substring = true)
        compose.onNodeWithTag("forgetModels").performScrollTo().performClick()
        assertTrue("asked first", own.asked.isEmpty())
        compose.onNodeWithTag("confirmForgetModels").performClick()
        assertEquals(listOf("forget"), own.asked)
        compose.onNodeWithTag("speechModels").assertDoesNotExist()
    }

    @Test fun picturesForReview() {
        RuntimeEnvironment.setQualifiers("+de")
        page(Episode("e2", "Wie wird die Welt?", "a"))
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/own-transcript-offer-de.png")
        own.work.value = listOf(TranscriptWork("7|e2", TranscriptStep.WRITING, 0.42f))
        own.made = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Hallo."))), 754_000, false, Spoken.DE)
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/own-transcript-busy-de.png")
        own.made = finished
        own.work.value = emptyList()
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/own-transcript-text-de.png")
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/own-transcript-menu-de.png")
    }
}
