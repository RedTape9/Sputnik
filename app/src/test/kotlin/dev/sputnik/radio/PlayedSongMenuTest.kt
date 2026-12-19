package dev.sputnik.radio

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class PlayedSongMenuTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)))
    private val first = Track("Miles Davis", "So What")
    private val second = Track("Nina Simone", "Sinnerman")
    private val history = TrackHistory().record(first, jazz, 1_000).record(second, jazz, 2_000)
    private val commands = mutableListOf<Command>()

    private fun show(songs: Songs = Songs()) =
        compose.setContent { TracksDialog(Playback(history = history, songs = songs), { commands += it }) {} }

    @Test fun aDoubleTapOnAPlayedSongOffersCopyLikeAndShare() {
        show()
        compose.onNodeWithTag("playedCopy").assertDoesNotExist()
        compose.onNodeWithTag("played-0").performScrollTo().performTouchInput { doubleClick() }
        compose.onNodeWithTag("playedCopy").assertExists()
        compose.onNodeWithTag("shareAsText").assertExists()
        compose.onNodeWithTag("playedLike").assertTextEquals("Like").performClick()
        assertEquals(listOf<Command>(Command.SaveSong(second)), commands)
        compose.onNodeWithTag("playedCopy").assertDoesNotExist()
    }

    @Test fun theSongIsCopiedAndSharedAsArtistAndTitle() {
        show()
        compose.onNodeWithTag("played-1").performScrollTo().performTouchInput { doubleClick() }
        compose.onNodeWithTag("playedCopy").performClick()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        assertEquals("Miles Davis — So What", clipboard.primaryClip?.getItemAt(0)?.text.toString())
        compose.onNodeWithTag("played-1").performTouchInput { doubleClick() }
        compose.onNodeWithTag("shareAsText").performClick()
        val sent = shadowOf(context as Application).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("Miles Davis — So What", sent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun aLongPressOpensTheSameMenuAndALikedSongOffersToRemoveTheLike() {
        show(Songs(listOf(second)))
        compose.onNodeWithTag("played-0").performScrollTo().performTouchInput { longClick() }
        compose.onNodeWithTag("playedLike").assertTextEquals("Remove like")
    }

    @Test fun aSingleTapDoesNothing() {
        show()
        compose.onNodeWithTag("played-0").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("playedCopy").assertDoesNotExist()
    }
}
