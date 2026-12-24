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
@Config(sdk = [35], qualifiers = "en-w390dp-h844dp")
class ShelfLookTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, name: String) = Station(id, name, "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)), tags = listOf("pop"))
    private val hits = station("hits", "Hit Radio")
    private val jazz = station("jazz", "Jazz Lounge")
    private var played: Station? = null
    private val searched = mutableListOf<String>()

    private fun model() = RadioModel(
        StationCatalog { query -> searched += query; listOf(jazz) }, LocalFavorites(context), listOf(hits, jazz), Dispatchers.Unconfined,
        appearance = LocalAppearance(context),
    )

    private fun show(model: RadioModel) = compose.setContent {
        RadioScreen(model, Playback(), { station, _ -> played = station }, {}, {}, {})
    }

    @Test fun theMenuAtTheTopNamesTheAreasAndMarksTheOneThatIsOpen() {
        val model = model()
        show(model)
        compose.onNodeWithTag("showDirectory").assertTextEquals("Stations").assertIsSelected()
        compose.onNodeWithTag("showFavorites").assertTextEquals("Favorites").assertIsNotSelected().performClick()
        assertTrue(model.state.value.favoritesOnly)
        compose.onNodeWithTag("showFavorites").assertIsSelected()
        compose.onNodeWithTag("showDirectory").performClick()
        assertFalse(model.state.value.favoritesOnly)
    }

    @Test fun podcastsOpenFromTheMenu() {
        show(model())
        compose.onNodeWithTag("showPodcasts").assertTextEquals("Podcasts").performClick()
        compose.onNodeWithTag("podcastQuery").assertExists()
    }

    @Test fun theFourPlacesAreAlwaysAtTheBottomAndTheStartIsForLookingAround() {
        show(model())
        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val places = listOf("placeStart", "placeLibrary", "placeSearch", "settings").map(::bounds)
        assertTrue(places.zipWithNext().all { (left, right) -> left.right <= right.left && left.top == right.top })
        compose.onNodeWithTag("placeStart").assertIsSelected()
        compose.onNodeWithTag("query").assertDoesNotExist()
        compose.onNodeWithTag("listSwitch").assertExists()
        compose.onNodeWithTag("placeSearch").performClick().assertIsSelected()
        assertTrue(bounds("sort").top < bounds("query").bottom && bounds("query").right <= bounds("sort").left)
        compose.onNodeWithTag("genre-0").assertDoesNotExist()
        compose.onNodeWithTag("placeLibrary").performClick().assertIsSelected()
        compose.onNodeWithTag("libraryDownloads").performClick()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("Downloaded")
        // The places are in reach from the podcast pages too.
        compose.onAllNodesWithTag("placeStart").onLast().performClick()
        compose.onNodeWithTag("podcastTitle").assertDoesNotExist()
        compose.onNodeWithTag("placeStart").assertIsSelected()
    }

    @Test fun leavingTheSearchForTheStartClearsIt() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("query").performTextInput("jazz")
        compose.onNodeWithTag("placeStart").performClick()
        assertEquals("", model.state.value.filters.query)
        compose.onNodeWithTag("query").assertDoesNotExist()
    }

    @Test fun favoritesStandOnAShelfAndPlayWithOneTap() {
        val model = model()
        model.toggleFavorite(jazz)
        show(model)
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("shelf-jazz"))
        compose.onNodeWithText("Your favorites").assertExists()
        compose.onNodeWithTag("shelf-jazz").performClick()
        assertEquals(jazz, played)
        compose.onNodeWithTag("shelf-hits").assertDoesNotExist()
    }

    @Test fun withoutFavoritesThereIsNoEmptyShelf() {
        show(model())
        compose.onNodeWithText("Your favorites").assertDoesNotExist()
    }

    @Test fun aKindOfProgrammeSearchesTheDirectoriesForIt() {
        val model = model()
        show(model)
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("genre-pop"))
        compose.onNodeWithText("What would you like to hear?").assertExists()
        compose.onNodeWithTag("genre-pop").assertHasClickAction()
        compose.onNodeWithTag("genre-news").performClick()
        assertEquals(listOf("news"), searched)
        assertEquals("news", model.state.value.filters.query)
        assertTrue(model.state.value.online)
    }
}
