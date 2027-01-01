package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Narrowing podcasts down by language and genre, all in one row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class PodcastFilterTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun show(id: String, title: String, about: String, vararg genres: Int) = Podcast(id, title, "", "https://f.example/$id", about = about, genres = genres.toSet())
    private val russian = show("1", "Голый землекоп", "О науке", 1533)
    private val english = show("2", "Star Talk", "The show about the sky and all of its stars", 1538, 1533)
    private val history = show("3", "История мира", "О прошлом", 1487)
    private val asked = mutableListOf<String>()
    private val catalog = object : PodcastCatalog by NoPodcasts {
        override fun search(term: String, country: String): List<Podcast> { asked += "search:$term:$country"; return listOf(russian, english, history) }
        override fun top(country: String): List<Podcast> { asked += "top:$country"; return listOf(english, history) }
        override fun top(country: String, genre: Genre?): List<Podcast> { asked += "top:$country:$genre"; return if (genre == Genre.PHYSICS) emptyList() else listOf(russian, english) }
    }

    @Before fun atOnce() { podcastLoading = Dispatchers.Unconfined }
    @After fun back() { podcastLoading = Dispatchers.IO }

    private fun start() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, podcasts = catalog) }
        tap("startPodcasts")
    }
    /** The start page stays underneath with a row of its own. */
    private fun here(tag: String) = compose.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag("podcastList")))
    private fun tap(tag: String) { compose.onNodeWithTag(tag).performClick(); compose.waitForIdle() }
    private fun browse() {
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen"))
        tap("podcastsOpen")
    }
    private fun language(code: String) { here("showLanguage").performClick(); compose.onNodeWithTag("language-$code").performScrollTo(); tap("language-$code") }
    private fun genre(name: String) = compose.onAllNodesWithTag("genre-$name").onLast().run { performScrollTo(); performClick(); compose.waitForIdle() }

    @Test fun aGenreOnTheStartPageOpensItsChartAndBackLeadsToAllPodcastsFirst() {
        start()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("showLanguage"))
        genre("SCIENCE")
        assertEquals("top:US:SCIENCE", asked.last())
        here("podcastStage").assertDoesNotExist()
        here("show-1").assertExists()
        genre("ASTRONOMY")
        assertEquals("top:US:ASTRONOMY", asked.last())
        tap("podcastBack")
        here("podcastStage").assertExists()
        assertEquals("what the start page knows is not asked again", 1, asked.count { it == "top:US" })
        tap("podcastBack")
        compose.onNodeWithTag("podcastList").assertDoesNotExist()
    }

    @Test fun theLanguageAsksItsCountryHidesOthersAndIsRemembered() {
        start()
        browse()
        language("ru")
        assertEquals("top:RU:null", asked.last())
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-1"))
        here("show-2").assertDoesNotExist()
        assertEquals(ShowLanguage.RU, PodcastBrowsing(context).language)
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("showLanguage"))
        compose.waitForIdle()
        language("any")
        assertNull(PodcastBrowsing(context).language)
    }

    @Test fun aSearchOffersOnlyTheGenresItFoundWithTheirNumbers() {
        start()
        browse()
        compose.onNodeWithTag("podcastQuery").performTextInput("star")
        tap("podcastSearch")
        here("genre-SCIENCE").assertTextEquals("Science 2")
        here("genre-HISTORY").assertTextEquals("History 1")
        here("genre-NEWS").assertDoesNotExist()
        genre("HISTORY")
        here("show-3").assertExists()
        here("show-1").assertDoesNotExist()
        genre("HISTORY")
        here("show-1").assertExists()
    }

    @Test fun theWayBackFromAShowKeepsTheSelectionWithoutAskingAgain() {
        start()
        browse()
        genre("SCIENCE")
        val before = asked.size
        tap("show-1")
        tap("podcastBack")
        here("genre-SCIENCE").assertIsSelected()
        here("show-1").assertExists()
        assertEquals(before, asked.size)
    }

    @Test fun anEmptySelectionLeadsBackToEverything() {
        start()
        browse()
        genre("SCIENCE")
        genre("PHYSICS")
        compose.onNodeWithText("No shows in this selection.").assertExists()
        tap("genreAll")
        here("genre-NEWS").assertExists()
    }
}
