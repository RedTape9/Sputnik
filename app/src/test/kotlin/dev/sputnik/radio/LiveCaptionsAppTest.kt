package dev.sputnik.radio

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveCaptionsAppTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private class Hearing(val answer: (FloatArray) -> String = { "word" }) : LoadedSpeech {
        var closed = false
        override fun words(sound: FloatArray) = listOf(TranscriptLine(0, answer(sound)))
        override fun close() { closed = true }
    }

    private fun present() = ModelStore(folder.root).also { store ->
        GIGA_MODEL.files.forEach { file -> store.file(GIGA_MODEL, file).apply { parentFile!!.mkdirs(); java.io.RandomAccessFile(this, "rw").use { it.setLength(file.bytes) } } }
    }

    private fun second() = HeardSound(FloatArray(SPEECH_RATE) { .2f }, SPEECH_RATE)

    @Test fun whatIsSaidArrivesPieceByPiece() {
        val states = mutableListOf(LiveText(LiveStep.STARTING, Spoken.RU))
        val speech = Hearing { "heard ${it.size / SPEECH_RATE}" }
        var left = 20
        LiveJob(present(), { null }, { Long.MAX_VALUE }, { speech }, { left--; second() }, { left > 0 }, { change -> states += change(states.last()) }).run(Spoken.RU)
        assertEquals(LiveStep.LISTENING, states.last().step)
        assertTrue(states.last().lines.single().text.startsWith("heard "))
        assertFalse(states.last().slow)
        assertTrue("the memory is given back", speech.closed)
    }

    @Test fun aSlowPhoneSaysSo() {
        var state = LiveText()
        var left = 80
        // Sound comes in faster than it is worked off: ten seconds with every look.
        LiveJob(present(), { null }, { Long.MAX_VALUE }, { Hearing() }, { left--; HeardSound(FloatArray(SPEECH_RATE * 10) { .2f }, SPEECH_RATE) }, { left > 0 }, { state = it(state) }).run(Spoken.EN)
        assertTrue(state.slow)
    }

    @Test fun problemsAreNamed() {
        fun problem(store: ModelStore, network: TranscriptProblem?, space: Long, load: (Spoken) -> LoadedSpeech = { Hearing() }): TranscriptProblem? {
            var state = LiveText()
            LiveJob(store, { network }, { space }, load, { null }, { true }, { state = it(state) }).run(Spoken.RU)
            assertEquals(LiveStep.FAILED, state.step)
            return state.problem
        }
        val empty = ModelStore(File(folder.root, "none")) { _, _ -> throw IOException("offline") }
        assertEquals(TranscriptProblem.WIFI_ONLY, problem(empty, TranscriptProblem.WIFI_ONLY, Long.MAX_VALUE))
        assertEquals(TranscriptProblem.SPACE, problem(empty, null, 1_000))
        assertEquals(TranscriptProblem.NETWORK, problem(empty, null, Long.MAX_VALUE))
        assertEquals(TranscriptProblem.MEMORY, problem(present(), null, Long.MAX_VALUE) { throw OutOfMemoryError() })
    }

    @Test fun theTapPassesTheSoundOnUnchanged() {
        val heard = mutableListOf<HeardSound>()
        var open = false
        val tap = SoundTap { if (open) heard::add else null }
        tap.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)); tap.flush()
        fun piece() = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()).apply { putShort(100); putShort(300); putShort(-32768); putShort(-32768); flip() }
        fun through(): List<Short> { tap.queueInput(piece()); return tap.output.let { out -> List(out.remaining() / 2) { out.getShort() } } }
        assertEquals(listOf<Short>(100, 300, -32768, -32768), through())
        assertTrue("nobody listens, nothing is copied", heard.isEmpty())
        open = true
        assertEquals(listOf<Short>(100, 300, -32768, -32768), through())
        assertEquals(44_100, heard.single().rate)
        assertArrayEquals(floatArrayOf(200 / 32768f, -1f), heard.single().sound, 1e-6f)
        tap.flush()
        assertTrue(heard.last().jump)
    }

    @Test fun nothingIsHeardUnlessSomeoneReadsAlong() {
        val live = LocalLiveCaptions(ApplicationProvider.getApplicationContext<Application>())
        assertNull(live.ear)
        live.state.value = LiveText(LiveStep.LISTENING, Spoken.RU, listOf(TranscriptLine(null, "old")))
        assertNull("the player is not open", live.ear)
        live.watched(true)
        assertNotNull(live.ear)
        live.afresh()
        assertTrue("another station, another text", live.state.value.lines.isEmpty())
        live.watched(false)
        assertNull(live.ear)
        live.stop()
        assertFalse(live.state.value.on)
    }

    private class Fake : LiveCaptions {
        override val state = MutableStateFlow(LiveText())
        override val languages = setOf(Spoken.RU, Spoken.EN)
        val looks = mutableListOf<Boolean>()
        override fun missing(spoken: Spoken) = 250_000_000L
        override fun start(spoken: Spoken) { state.value = LiveText(LiveStep.FETCHING, spoken, share = .4f) }
        override fun stop() { state.value = LiveText() }
        override fun watched(looking: Boolean) { looks += looking }
    }

    private var playback by mutableStateOf(Playback(stationId = "1", title = "News FM", active = true, station = Station("1", "News FM", "RU", "ru", listOf(Stream("https://a.example/live", "MP3", 128)))))

    @Test fun captionsTakeThePlaceOfThePictureAndCanBeEnded() {
        val live = Fake()
        compose.setContent { SputnikTheme(false) { PlayerScreen(playback, {}, {}, {}, false, {}, object : Recognizer { override val available = false; override fun start() = Unit }, live = live) {} } }
        compose.onNodeWithTag("liveCard").assertDoesNotExist()
        compose.onNodeWithTag("captions").performScrollTo().performClick()
        compose.onNodeWithTag("live-RU").assertIsSelected()
        compose.onNodeWithTag("live-DE").assertDoesNotExist()
        compose.onNodeWithTag("liveFetch").assertTextContains("250 MB", substring = true)
        compose.onNodeWithTag("liveStart").performClick()
        compose.onNodeWithTag("liveStatus").assertTextContains("40 %", substring = true)
        assertEquals(listOf(true), live.looks)
        live.state.value = LiveText(LiveStep.LISTENING, Spoken.RU, listOf(TranscriptLine(null, "Earlier."), TranscriptLine(null, "Good evening.")), slow = true)
        compose.onNodeWithTag("liveNewest").assertTextEquals("Good evening.")
        compose.onNodeWithTag("liveSlow").assertExists()
        playback = playback.copy(castDevice = "TV")
        compose.onNodeWithTag("liveCard").assertDoesNotExist()
        assertEquals("nobody reads along any more", false, live.looks.last())
        playback = playback.copy(castDevice = null)
        compose.onNodeWithTag("liveStop").performScrollTo().performClick()
        compose.onNodeWithTag("liveCard").assertDoesNotExist()
    }
}
