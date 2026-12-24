package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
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
class SavedSearchScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, tag: String, kbps: Int) =
        Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", kbps)), tags = listOf(tag))
    private val jazzHigh = station("a", "jazz", 192)
    private val jazzLow = station("b", "jazz", 64)
    private val rock = station("c", "rock", 192)
    private val asked = mutableListOf<String>()

    private fun model() = RadioModel(
        StationCatalog { asked += it; listOf(jazzHigh, jazzLow, rock) }, LocalFavorites(context), listOf(jazzHigh, jazzLow, rock),
        Dispatchers.Unconfined, searches = LocalSearches(context),
    )

    @Test fun conditionsAreSavedUnderANameAndOpenedAgainWithOneTap() {
        val model = model()
        val wanted = Filters(tags = setOf("jazz"), minimum = 192)
        model.setFilters(wanted)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("saveSearch").performClick()
        compose.onNodeWithTag("stationName").assertTextContains("jazz · ≥ 192")
        compose.onNodeWithTag("stationName").performTextClearance()
        compose.onNodeWithTag("stationName").performTextInput("Good jazz")
        compose.onNodeWithTag("confirmRename").performClick()
        assertEquals(listOf(SavedSearch("Good jazz", wanted)), LocalSearches(context).load().items)
        compose.runOnIdle { model.setFilters(Filters()) }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("search-Good jazz").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            assertEquals(wanted, model.state.value.filters)
            assertEquals(listOf(jazzHigh), model.state.value.visible)
        }
    }

    @Test fun aSavedQueryIsAlsoAskedFromTheDirectoryAndCanBeForgotten() {
        val model = model()
        model.setQuery("radio")
        model.setFilters(model.state.value.filters.copy(tags = setOf("rock")))
        model.saveSearch("Rock radio")
        model.setQuery("")
        model.setFilters(Filters())
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("search-Rock radio").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            assertEquals(listOf("radio"), asked)
            assertEquals(listOf(rock), model.state.value.visible)
        }
        compose.runOnIdle { model.setQuery(""); model.setFilters(Filters()) }
        compose.onNodeWithTag("removeSearch-Rock radio", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(LocalSearches(context).load().items.isEmpty())
    }

    @Test fun withoutConditionsThereIsNothingToSave() {
        compose.setContent { RadioScreen(model(), Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("saveSearch").assertDoesNotExist()
    }
}
