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
class DiscoverScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, tag: String, clicks: Int?, changed: Long?) = Station(
        id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)),
        tags = listOf(tag), popularity = clicks, changedAt = changed,
    )
    private val jazz = station("a", "jazz", 50, 10)
    private val bebop = station("b", "jazz", 5, 30)
    private val rock = station("c", "rock", 90, 20)
    private val all = listOf(jazz, bebop, rock)

    private fun model() = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), all, Dispatchers.Unconfined, discovery = LocalDiscovery(context),
    )

    @Test fun suggestionsRespectFiltersAndOfferNewAndRandomStations() {
        val model = model()
        assertEquals(listOf(rock, jazz, bebop), model.state.value.othersLike)
        assertEquals(listOf(bebop, rock, jazz), model.state.value.fresh)
        assertEquals(all.toSet(), model.state.value.surprise(3).toSet())
        model.setFilters(Filters(tags = setOf("jazz")))
        assertEquals(listOf(jazz, bebop), model.state.value.othersLike)
        assertEquals(listOf(bebop, jazz), model.state.value.fresh)
        assertEquals(setOf(jazz, bebop), model.state.value.surprise(3).toSet())
    }

    @Test fun theStartScreenSwitchesBetweenTheKindsOfSuggestions() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("recommend-new"))
        compose.onNodeWithTag("recommend-new").performClick()
        compose.onNodeWithTag("shuffle").assertDoesNotExist()
        compose.onNodeWithTag("recommend-random").performScrollTo().performClick()
        compose.onNodeWithTag("shuffle").assertExists()
    }

    @Test fun aHiddenStationLeavesListAndSuggestionsButStaysAFavoriteAndCanComeBack() {
        val model = model()
        model.toggleFavorite(rock)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        model.showCard(rock)
        compose.onNodeWithTag("cardHide").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(jazz, bebop), model.state.value.visible)
            assertEquals(listOf(jazz, bebop), model.state.value.othersLike)
            assertEquals(listOf(rock), model.state.value.saved)
        }
        assertEquals(listOf(rock), LocalDiscovery(context).hidden)
        compose.runOnIdle { model.closeCard() }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("privacy").performScrollTo().performClick()
        compose.onNodeWithTag("unhide-c").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(all, model.state.value.visible) }
        assertTrue(LocalDiscovery(context).hidden.isEmpty())
    }

    @Test fun personalSuggestionsCanBeSwitchedOffAndStayOffAfterARestart() {
        val model = model()
        model.toggleFavorite(jazz)
        assertEquals(bebop, model.state.value.forYou.first())
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("privacy").performScrollTo().performClick()
        compose.onNodeWithTag("personalPicks").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(model.state.value.forYou.isEmpty())
            assertFalse(model().state.value.personal)
        }
    }

    @Test fun withoutPersonalSuggestionsThatChoiceIsNotOffered() {
        val model = model()
        model.setPersonal(false)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("recommend-others"))
        compose.onNodeWithTag("recommend-personal").assertDoesNotExist()
        compose.onNodeWithTag("recommend-new").assertExists()
    }
}
