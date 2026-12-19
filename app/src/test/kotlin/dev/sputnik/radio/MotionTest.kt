package dev.sputnik.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class MotionTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://one.example/live", "MP3", 128)
    private val one = Station("1", "Radio One", "DE", "de", listOf(stream))
    private val playing = Playback(stationId = "1", title = "Radio One", station = one, stream = stream, active = true)

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one), Dispatchers.Unconfined)

    @Test fun aSignalRingLeavesTheStationGrowsAndFadesBeforeItArrives() {
        val start = ringAt(0f, 0, 3, reach = 1.3f)
        val middle = ringAt(0.5f, 0, 3, reach = 1.3f)
        val end = ringAt(0.999f, 0, 3, reach = 1.3f)
        assertEquals(1f, start.scale, 0.001f)
        assertEquals(0f, start.alpha, 0.001f)
        assertTrue(middle.scale > start.scale && end.scale > middle.scale)
        assertTrue("it slows down on the way", middle.scale - start.scale > end.scale - middle.scale)
        assertEquals(1.3f, end.scale, 0.01f)
        assertTrue(middle.alpha > end.alpha && end.alpha < 0.01f)
    }

    @Test fun ringsLeaveEvenlySpacedAndTheCycleRepeatsWithoutAJump() {
        val phases = (0 until 3).map { ringAt(0.2f, it, 3, 1.3f).scale }
        assertEquals(3, phases.distinct().size)
        assertEquals(ringAt(0.25f, 1, 3, 1.3f), ringAt(1.25f, 1, 3, 1.3f))
        assertEquals(ringAt(0.25f + 1f / 3, 0, 3, 1.3f).scale, ringAt(0.25f, 1, 3, 1.3f).scale, 0.001f)
    }

    @Test fun onlySoundThatReallyPlaysCountsAsOnTheAir() {
        assertTrue(playing.onAir)
        assertFalse(playing.copy(buffering = true).onAir)
        assertFalse(playing.copy(active = false).onAir)
        assertFalse(playing.copy(failure = Failure.TIMEOUT).onAir)
        assertFalse(Playback().onAir)
    }

    @Test fun thePlayerOpensAndClosesAndTheBarLeavesWhenListeningStops() {
        var shown by mutableStateOf(playing)
        compose.setContent { RadioScreen(model(), shown, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerStation").assertIsDisplayed()
        compose.onNodeWithContentDescription("Minimize player").performClick()
        compose.onNodeWithTag("playerStation").assertDoesNotExist()
        compose.onNodeWithTag("expandPlayer").assertIsDisplayed()
        shown = Playback()
        compose.onNodeWithTag("expandPlayer").assertDoesNotExist()
    }

    @Test fun playTurnsIntoPauseAndANewSongReplacesTheLastOne() {
        var shown by mutableStateOf(playing.copy(track = Track("Miles Davis", "So What")))
        compose.setContent { RadioScreen(model(), shown, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.onNodeWithText("Miles Davis — So What").assertExists()
        shown = shown.copy(active = false, track = Track("Nina Simone", "Sinnerman"))
        compose.onNodeWithContentDescription("Play").assertExists()
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
        compose.onNodeWithText("Nina Simone — Sinnerman").assertExists()
        compose.onNodeWithText("Miles Davis — So What").assertDoesNotExist()
    }
}
