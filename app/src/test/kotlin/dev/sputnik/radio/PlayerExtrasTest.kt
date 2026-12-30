package dev.sputnik.radio

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class PlayerExtrasTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://one.example/live", "MP3", 128)
    private val one = Station("1", "Radio One", "DE", "de", listOf(stream))
    private val mine = Station("custom:https://my.example/live", "Old name", "", "", listOf(Stream("https://my.example/live", "MP3", 128)))
    private val playing = Playback(stationId = "1", title = "Radio One", station = one, stream = stream, active = true, track = Track("Miles Davis", "So What"))

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one), Dispatchers.Unconfined)

    @Test fun playingStationIsSavedAndRemovedWithTheStarInThePlayer() {
        val model = model()
        compose.setContent { RadioScreen(model, playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerFavorite").performScrollTo().performClick()
        assertEquals(listOf(one), LocalFavorites(context).load())
        compose.onNodeWithTag("playerFavorite").performScrollTo().performClick()
        assertTrue(LocalFavorites(context).load().isEmpty())
    }

    @Test fun aLongStationNameTravelsAcrossItsLineInsteadOfBeingCutShort() {
        val long = one.copy(name = "Radio One with a very long name that does not fit on a single line of a phone screen at all")
        compose.setContent { RadioScreen(model(), playing.copy(station = long), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("playerStation").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layout)
        assertEquals(androidx.compose.ui.text.style.TextOverflow.Clip, layout.first().layoutInput.overflow)
        assertEquals(1, layout.first().lineCount)
        assertFalse(layout.first().isLineEllipsized(0))
    }

    @Test fun currentSongIsSharedAsText() {
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("shareSong").performScrollTo().performClick()
        val send = shadowOf(context as Application).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("Miles Davis — So What", send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun aSongIsLookedUpInTheMusicAppsThatAreInstalled() {
        val packages = shadowOf(context.packageManager)
        packages.installPackage(android.content.pm.PackageInfo().apply { packageName = "com.spotify.music" })
        packages.installPackage(android.content.pm.PackageInfo().apply { packageName = "com.google.android.youtube" })
        compose.setContent { RadioScreen(model(), playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("openIn-Deezer").assertDoesNotExist()
        compose.onNodeWithText("YouTube", substring = true).assertExists()
        compose.onNodeWithTag("openIn-Spotify").performScrollTo().performClick()
        val opened = shadowOf(context as Application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("com.spotify.music", opened.`package`)
        assertEquals("https://open.spotify.com/search/Miles%20Davis%20So%20What", opened.dataString)
    }

    @Test fun inThePlayerTheStationIsASmallLineTheSongALargeOneAndNetworkProfilesAreGone() {
        var cardFor: Station? = null
        val model = model()
        compose.setContent { RadioScreen(model, playing, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
        fun fontSize(tag: String): Float {
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layout)
            return layout.first().layoutInput.style.fontSize.value
        }
        assertTrue("station ${fontSize("playerStation")}, song ${fontSize("playerSong")}", fontSize("playerStation") < fontSize("playerSong"))
        compose.onNodeWithTag("playerSong").assertTextEquals("So What")
        compose.onNodeWithTag("playerArtist").assertTextEquals("Miles Davis")
        val song = compose.onNodeWithTag("playerSong").fetchSemanticsNode().boundsInRoot
        val heart = compose.onNodeWithTag("saveSong").fetchSemanticsNode().boundsInRoot
        assertTrue(song.right <= heart.left + 1f)
        compose.onNodeWithText("Network profiles").assertDoesNotExist()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("aboutStation").performScrollTo().performClick()
        compose.runOnIdle { cardFor = model.state.value.card }
        assertEquals(one, cardFor)
        compose.onNodeWithTag("cardName").assertExists()
    }

    @Test fun ownStationIsRenamedFromTheFavorites() {
        LocalFavorites(context).save(listOf(mine, one))
        val model = model()
        model.showFavorites(true)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-1"))
        compose.onNodeWithTag("more-1").performClick()
        compose.onNodeWithTag("renameStation").assertDoesNotExist()
        compose.onNodeWithTag("pin").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-${mine.id}"))
        compose.onNodeWithTag("more-${mine.id}").performClick()
        compose.onNodeWithTag("renameStation").performClick()
        compose.onNodeWithTag("stationName").performTextClearance()
        compose.onNodeWithTag("stationName").performTextInput("Kitchen radio")
        compose.onNodeWithTag("confirmRename").performClick()
        assertEquals(listOf("Kitchen radio", "Radio One"), LocalFavorites(context).load().map { it.name })
    }

    @Test fun anyBitrateBoundCanBeTypedIntoTheFilter() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").performClick()
        compose.onNodeWithTag("min-custom").performTextInput("112")
        compose.onNodeWithTag("max-custom").performTextInput("224")
        compose.onNodeWithTag("apply").performClick()
        compose.runOnIdle { assertEquals(Filters(minimum = 112, maximum = 224), model.state.value.filters) }
    }
}
