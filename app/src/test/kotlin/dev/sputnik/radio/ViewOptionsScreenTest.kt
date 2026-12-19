package dev.sputnik.radio

import android.content.Context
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
class ViewOptionsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val a = station("a")
    private val b = station("b")
    private val c = station("c")

    private fun model() = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), listOf(a, b, c), Dispatchers.Unconfined,
        appearance = LocalAppearance(context),
    )

    @Test fun everyChoiceIsSetFromTheSettingsAndSurvivesARestart() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("viewOptions").performScrollTo().performClick()
        for (tag in listOf("view-grid", "view-compact", "view-details", "view-picks", "view-black", "view-calm", "view-wallpaper"))
            compose.onNodeWithTag(tag).performScrollTo().performClick()
        val all = ViewOptions(grid = true, compact = true, streamDetails = true, picksFirst = true, black = true, calm = true, wallpaper = true)
        compose.runOnIdle { assertEquals(all, model.state.value.view) }
        assertEquals(all, model().state.value.view)
    }

    @Test fun tilesPlaySaveAndOpenTheCardLikeRows() {
        val model = model()
        model.setView(ViewOptions(grid = true))
        var played: Station? = null
        compose.setContent { RadioScreen(model, Playback(), { station, _ -> played = station }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("tile-a"))
        val first = compose.onNodeWithTag("tile-a").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("tile-b").fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top, 0.5f)
        assertTrue(first.right <= second.left)
        compose.onNodeWithTag("tile-b").performClick()
        compose.runOnIdle { assertEquals(b, played) }
        compose.onNodeWithContentDescription("Save Radio a").performClick()
        compose.runOnIdle { assertEquals(listOf(a), model.state.value.saved) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("tile-c"))
        compose.onNodeWithTag("tile-c").performTouchInput { longClick() }
        compose.onNodeWithTag("cardName").assertExists()
    }

    @Test fun favoritesStayAListWithTheirToolsEvenWhenTilesAreChosen() {
        val model = model()
        model.toggleFavorite(a)
        model.setView(ViewOptions(grid = true))
        model.showFavorites(true)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-a"))
        compose.onNodeWithTag("tile-a").assertDoesNotExist()
    }

    @Test fun rowsSayWhatAStationPlaysAndShowTheStreamFactsOnlyOnRequest() {
        val jazz = a.copy(tags = listOf("jazz", "bebop", "swing"))
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz, b), Dispatchers.Unconfined, appearance = LocalAppearance(context))
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio a"))
        compose.onNodeWithText("DE  ·  jazz, bebop").assertExists()
        compose.onAllNodesWithText("128 kbit/s", substring = true).assertCountEquals(0)
        compose.runOnIdle { model.setView(ViewOptions(streamDetails = true)) }
        compose.onNodeWithText("DE  ·  jazz, bebop  ·  MP3 · 128 kbit/s · ≈ 57.6 MB/h").assertExists()
    }

    @Test fun rowsOfAnOlderInstallationAlsoStartWithoutTheStreamFacts() {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putBoolean("stream-details", true).commit()
        assertFalse(LocalAppearance(context).view.streamDetails)
    }
}
