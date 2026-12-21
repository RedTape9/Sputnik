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

    @Test fun theMenuSharesItsRowWithTheSettingsAndTheSearchWithItsTools() {
        show(model())
        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("settings").top < bounds("listSwitch").bottom && bounds("listSwitch").right <= bounds("settings").left)
        assertTrue(bounds("query").top > bounds("listSwitch").bottom)
        assertTrue(bounds("sort").top < bounds("query").bottom && bounds("query").right <= bounds("sort").left)
        compose.onNodeWithText("Sputnik").assertDoesNotExist()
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
