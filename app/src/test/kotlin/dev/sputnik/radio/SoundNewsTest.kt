package dev.sputnik.radio

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class SoundNewsTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val rock = station("rock")
    private val news = station("news")
    private lateinit var player: ExoPlayer
    private lateinit var radio: RadioPlayer
    private val zone = TimeZone.getDefault()
    private var clock = 10 * 3_600_000L - 60_000
    private val heard = mutableListOf<String>()

    private fun start() = RadioPlayer(
        player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), wallClock = { clock }, nextStation = heard::add,
    ) { clock }.also { it.connectionChanged(Connection(true)) }

    @Before fun init() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        player = ExoPlayer.Builder(context).build()
        radio = start()
        radio.command(Command.News(NewsWish(true, news, 5)))
        radio.start(listOf(rock), rock, null)
    }

    @After fun finish() { radio.release(); player.release(); TimeZone.setDefault(zone) }

    private fun at(minute: Int, second: Int = 0) { clock = 10 * 3_600_000L + minute * 60_000L + second * 1000L; radio.tick() }

    @Test fun onTheHourTheNewsComeOnAndTheStationReturns() {
        radio.tick()
        assertEquals("rock", radio.state.value.stationId)
        at(0, 2)
        assertEquals("news", radio.state.value.stationId)
        assertEquals("rock", radio.state.value.newsHome?.id)
        assertEquals(298_000L, radio.state.value.newsLeftMs)
        at(4, 59)
        assertEquals("news", radio.state.value.stationId)
        at(5)
        assertEquals("rock", radio.state.value.stationId)
        assertNull(radio.state.value.newsHome)
        assertTrue(player.playWhenReady)
        assertEquals("the sound step hears each change", listOf("rock", "news", "rock"), heard)
    }

    @Test fun theListenerCanGoBackEarlyStayOrMakeItLonger() {
        at(0)
        radio.command(Command.NewsLonger)
        at(6)
        assertEquals("news", radio.state.value.stationId)
        radio.command(Command.Skip(1))
        assertEquals("rock", radio.state.value.stationId)
        clock += 3_600_000L - 6 * 60_000
        radio.tick()
        radio.command(Command.NewsStay)
        clock += 20 * 60_000
        radio.tick()
        assertEquals("news", radio.state.value.stationId)
    }

    @Test fun ownChoicesAndAPausedRadioAreLeftAlone() {
        radio.command(Command.Toggle)
        at(0)
        assertEquals("rock", radio.state.value.stationId)
        radio.command(Command.Toggle)
        at(0, 5)
        assertEquals("news", radio.state.value.stationId)
        val other = station("other")
        radio.start(listOf(other), other, null)
        at(30)
        assertEquals("a station chosen meanwhile stays", "other", radio.state.value.stationId)
    }

    @Test fun thewishSurvivesARestart() {
        radio.command(Command.EvenSound(false))
        radio.release()
        radio = start()
        assertEquals(NewsWish(true, news, 5), radio.state.value.news)
        assertFalse(radio.state.value.evenSound)
    }

    private class Memory : LevelMemory {
        val levels = mutableMapOf<String, Double>()
        override fun get(key: String) = levels[key]
        override fun set(key: String, loudness: Double) { levels[key] = loudness }
    }

    private fun tone(strength: Double, seconds: Int) = ByteBuffer.allocateDirect(48_000 * 4 * seconds).order(ByteOrder.nativeOrder()).apply {
        for (i in 0 until 48_000 * seconds) repeat(2) { putShort((strength * 32767 * sin(2 * PI * 440 * i / 48_000)).toInt().toShort()) }
        flip()
    }

    private fun LevelProcessor.peak(input: ByteBuffer): Int {
        queueInput(input)
        val out = output.asShortBuffer()
        return (out.limit() / 2 until out.limit()).maxOf { abs(out.get(it).toInt()) }
    }

    @Test fun theSoundStepEvensOutStationsAndRemembersThem() {
        val memory = Memory()
        val step = LevelProcessor(memory)
        step.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        step.expect("loud")
        step.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(step.isActive)
        assertTrue(step.peak(tone(0.9, 12)) < 9_000)
        step.expect("other")
        step.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(-1.6, memory.levels["loud"]!!, 1.0)
        step.expect("loud")
        step.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue("right from the start", step.peak(tone(0.9, 1)) < 9_000)
        step.on = false
        assertTrue(step.peak(tone(0.9, 1)) > 29_000)
        val whole = LevelProcessor(memory)
        whole.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertFalse(whole.isActive)
    }

    private var playback by mutableStateOf(Playback())

    @Test fun theSettingsAreFoundAndTheNewsCardLeadsBack() {
        val commands = mutableListOf<Command>()
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), kotlinx.coroutines.Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, commands::add) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("soundNews").performClick()
        compose.onNodeWithTag("evenSound").assertIsOn().performClick()
        assertEquals(Command.EvenSound(false), commands.last())
        compose.onNodeWithTag("hourNews").performScrollTo().assertIsOff().performClick()
        assertEquals("dlf", (commands.last() as Command.News).wish.station?.id)
        playback = Playback(news = NewsWish(true, news, 5))
        compose.onNodeWithTag("newsMinutes-10").performScrollTo().performClick()
        assertEquals(10, (commands.last() as Command.News).wish.minutes)
        compose.onNodeWithTag("news-news").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("soundClose").performClick()
        playback = Playback(stationId = "news", title = "Radio news", station = news, stream = news.streams.first(), active = true, newsHome = rock, newsLeftMs = 95_000)
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithText("News. Back to Radio rock in 1:35").performScrollTo().assertExists()
        compose.onNodeWithTag("newsBack").performScrollTo().performClick()
        assertEquals(Command.NewsOver, commands.last())
    }
}
