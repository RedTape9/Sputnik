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
class CatalogScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val mp3 = Stream("https://example.org/a", "MP3", 128)
    private val flac = Stream("https://example.org/b", "FLAC", null)
    private val zulu = Station("1", "Zulu Radio", "DE", "de", listOf(mp3), tags = listOf("jazz"), popularity = 5)
    private val alpha = Station("2", "Alpha FM", "GB", "en", listOf(flac), popularity = 90)
    private val bare = Station("3", "Mid Wave", "", "", listOf(mp3.copy(kbps = 320)))

    private fun model(seed: List<Station> = listOf(zulu, alpha, bare)) = RadioModel(
        StationCatalog { seed }, LocalFavorites(context), seed, Dispatchers.Unconfined, LocalRecents(context),
    )

    private fun show(model: RadioModel) = compose.setContent {
        RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {})
    }

    /** The list starts below the recommendations, so a row is scrolled into view before it is used. */
    private fun row(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.onNodeWithTag("stations").performScrollToNode(matcher)
        return compose.onNode(matcher)
    }

    @Test fun severalCodecsAndACountryCombineInOneFilter() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").performClick()
        compose.onNodeWithTag("codec-MP3").performScrollTo().performClick()
        compose.onNodeWithTag("codec-FLAC").performScrollTo().performClick()
        compose.onNodeWithTag("country-GB").performScrollTo().performClick()
        compose.onNodeWithTag("apply").performClick()
        compose.runOnIdle {
            assertEquals(Filters(codecs = setOf("MP3", "FLAC"), countries = setOf("GB")), model.state.value.filters)
            assertEquals(listOf("2"), model.state.value.visible.map { it.id })
        }
    }

    @Test fun filterGroupsWithoutProviderDataAreHidden() {
        show(model(listOf(bare)))
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").performClick()
        compose.onNodeWithTag("codec-MP3").assertExists()
        compose.onNodeWithText("Country").assertDoesNotExist()
        compose.onNodeWithText("Genre").assertDoesNotExist()
    }

    @Test fun anActiveConditionIsShownAndRemovedWithOneTap() {
        val model = model()
        model.setFilters(Filters(minimum = 192, countries = setOf("DE")))
        show(model)
        compose.onNodeWithText("≥ 192").performClick()
        compose.runOnIdle { assertEquals(Filters(countries = setOf("DE")), model.state.value.filters) }
        row(hasText("Zulu Radio")).assertIsDisplayed()
    }

    @Test fun sortingByNameAndPopularityReordersTheList() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("sort").performClick()
        compose.onNodeWithText("Name").performClick()
        compose.runOnIdle { assertEquals(listOf("2", "3", "1"), model.state.value.visible.map { it.id }) }
        compose.onNodeWithTag("sort").performClick()
        compose.onNodeWithText("Popularity").performClick()
        compose.runOnIdle { assertEquals(listOf("2", "1", "3"), model.state.value.visible.map { it.id }) }
    }

    @Test fun starSavesAStationAndShowsThatItIsSaved() {
        val model = model()
        show(model)
        row(hasContentDescription("Save Zulu Radio")).performClick()
        row(hasContentDescription("Remove Zulu Radio from favorites")).assertIsDisplayed()
        assertEquals(listOf("1"), LocalFavorites(context).load().map { it.id })
        row(hasContentDescription("Remove Zulu Radio from favorites")).performClick()
        row(hasContentDescription("Save Zulu Radio")).assertIsDisplayed()
    }

    @Test fun stationWithSeveralStreamsIsSummarizedInOneShortLine() {
        val streams = listOf(mp3, Stream("https://example.org/c", "AAC+", 64), mp3.copy(url = "https://example.org/d", kbps = 192), Stream("https://example.org/e", "", null))
        val model = model(listOf(zulu.copy(streams = streams)))
        model.setView(ViewOptions(streamDetails = true))
        show(model)
        row(hasText("MP3 / AAC+ · up to 192 kbit/s", substring = true)).assertIsDisplayed()
    }

    @Test fun recentQueriesSurviveARestartAndCanBeReusedOrCleared() {
        val first = model()
        first.setQuery("zulu")
        first.findOnline()
        val next = model()
        show(next)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("recent-zulu").performClick()
        compose.runOnIdle { assertEquals("zulu", next.state.value.filters.query) }
        compose.onNodeWithContentDescription("Clear").performClick()
        compose.onNodeWithTag("clearRecents").performClick()
        compose.onNodeWithTag("recent-zulu").assertDoesNotExist()
        assertTrue(model().state.value.recents.items.isEmpty())
    }
}
