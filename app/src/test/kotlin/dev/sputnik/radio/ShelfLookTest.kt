package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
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
    private val commands = mutableListOf<Command>()
    private fun show(n: Int) = Podcast("$n", "Show $n", "Author $n", "https://feeds.example/$n", about = "Words about show $n.")
    private val chart = (1..20).map(::show)
    private fun episode(id: String, at: Long) = Episode(id, "Episode $id", "https://cdn.example/$id.mp3", at, 1_260_000)

    private inner class Shows : PodcastCatalog {
        override fun search(term: String, country: String) = if (term == "jazz") chart.take(6) else emptyList()
        override fun top(country: String) = chart
        override fun episodes(podcast: Podcast) = listOf(episode("old", 1), episode("new", 2))
    }

    private object Pages : StationPages {
        override var asking = true
        val asked = mutableListOf<String>()
        override fun known(station: Station): StationPage? = null
        override fun page(station: Station) = StationPage("Hits around the clock.").also { asked += station.id }
    }

    private class Latest(newest: Newest) : NewestEpisodes {
        override val state = MutableStateFlow(newest)
        override fun refresh(library: PodcastLibrary, wifi: Boolean) = Unit
    }

    @Before fun atOnce() { podcastLoading = Dispatchers.Unconfined; hourOfDay = { 9 }; Pages.asked.clear() }
    @After fun back() { podcastLoading = Dispatchers.IO; hourOfDay = { java.time.LocalTime.now().hour } }

    private fun model() = RadioModel(
        StationCatalog { query -> searched += query; listOf(jazz) }, LocalFavorites(context), listOf(hits, jazz), Dispatchers.Unconfined,
        appearance = LocalAppearance(context),
    )

    private fun show(model: RadioModel, playback: Playback = Playback(), newest: Newest = Newest()) = compose.setContent {
        RadioScreen(model, playback, { station, _ -> played = station }, {}, {}, {}, commands::add, podcasts = Shows(), pages = Pages, newestEpisodes = Latest(newest))
    }

    private fun reach(tag: String) = compose.onNodeWithTag("stations").performScrollToNode(hasTestTag(tag))

    @Test fun placesAreBelowAndWhatToSeeOfThemIsAbove() {
        val model = model()
        show(model)
        compose.onNodeWithText("Good morning").assertExists()
        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val places = listOf("placeStart", "placeSearch", "placeLibrary").map(::bounds)
        assertTrue(places.zipWithNext().all { (left, right) -> left.right <= right.left && left.top == right.top })
        compose.onNodeWithTag("placeStart").assertIsSelected()
        compose.onNodeWithTag("startAll").assertIsSelected()
        compose.onNodeWithTag("query").assertDoesNotExist()
        compose.onNodeWithTag("placeSearch").performClick().assertIsSelected()
        compose.onNodeWithTag("startAll").assertDoesNotExist()
        compose.onNodeWithTag("placeLibrary").performClick().assertIsSelected()
        assertTrue(model.state.value.favoritesOnly)
        compose.onNodeWithTag("query").assertDoesNotExist()
        compose.onNodeWithTag("libraryDownloads").performClick()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("Downloaded")
        // Back leads to where the page was opened from.
        compose.onNodeWithTag("podcastBack").performClick()
        compose.onNodeWithTag("podcastTitle").assertDoesNotExist()
        compose.onNodeWithTag("placeLibrary").assertIsSelected()
    }

    @Test fun settingsTellHowThingsAreAndAreLeftTheWayTheyWereEntered() {
        show(model())
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("evenSoundRow").assertIsOn().performClick()
        assertEquals(Command.EvenSound(false), commands.last())
        compose.onNodeWithTag("soundNews").assertTextContains("Off")
        compose.onNodeWithTag("network").assertTextContains("Wi-Fi: ", substring = true)
        compose.onNodeWithTag("siteInfo").performScrollTo().assertIsOn().performClick().assertIsOff()
        assertFalse(Pages.asking)
        Pages.asking = true
        compose.onNodeWithTag("settingsBack").performClick()
        compose.onNodeWithTag("startAll").assertExists()
    }

    @Test fun theHelpForTheCarSaysWhenAndroidAutoIsMissing() {
        show(model())
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("car").performScrollTo().performClick()
        compose.onNodeWithTag("carMissing").assertExists()
        compose.onNodeWithTag("carSettings").assertDoesNotExist()
        compose.onNodeWithTag("carClose").performClick()
        compose.onNodeWithTag("carMissing").assertDoesNotExist()
    }

    @Test fun leavingTheSearchClearsIt() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("query").performTextInput("jazz")
        compose.onNodeWithTag("placeLibrary").performClick()
        assertEquals("favorites are never filtered without a word", "", model.state.value.filters.query)
        compose.onNodeWithTag("placeStart").performClick()
        compose.onNodeWithTag("query").assertDoesNotExist()
    }

    @Test fun favoritesStandAtTheTopAndPlayWithOneTap() {
        val model = model()
        model.toggleFavorite(jazz)
        show(model)
        compose.onNodeWithTag("shelf-jazz").performClick()
        assertEquals(jazz, played)
        compose.onNodeWithTag("shelf-hits").assertDoesNotExist()
    }

    @Test fun aNewListenerFindsPopularStationsAndAnInvitation() {
        show(model())
        compose.onNodeWithTag("shelf-hits").assertExists()
        reach("podcastsInvite")
        compose.onNodeWithTag("podcastsInvite").performClick()
        compose.onNodeWithTag("startPodcasts").assertIsSelected()
    }

    @Test fun radioShowsWhatStationsSayAboutThemselves() {
        show(model())
        compose.onNodeWithTag("startRadio").performClick()
        compose.onNodeWithTag("stageStation-0").assertExists()
        compose.onAllNodesWithText("Hits around the clock.").onFirst().assertExists()
        compose.onNodeWithTag("stagePlay-0").performClick()
        assertEquals(hits, played)
        compose.onNodeWithTag("stageStation-0").performClick()
        compose.onNodeWithTag("cardAbout").assertTextEquals("Hits around the clock.")
    }

    @Test fun nobodysWebsiteIsAskedBeforeTheRadioPageIsOpened() {
        show(model())
        compose.waitForIdle()
        assertTrue(Pages.asked.isEmpty())
    }

    @Test fun podcastsShowTheirWordsAndPlayTheirLatestEpisode() {
        show(model())
        compose.onNodeWithTag("startPodcasts").performClick()
        compose.onNodeWithTag("stage-0").assertTextContains("Words about show 1.")
        compose.onNodeWithTag("stageListen-0").performClick()
        assertEquals(Command.PlayEpisode(chart[0], episode("new", 2)), commands.last())
        reach("best-6")
        compose.onNodeWithTag("best-6").assertExists()
        reach("mixAgain")
        compose.onNodeWithTag("mixAgain").assertExists()
        compose.onNodeWithTag("podcastsOpen").assertExists()
    }

    @Test fun followedShowsTellHowManyEpisodesAreNew() {
        val library = PodcastLibrary().follow(show(1), 1).follow(show(2), 5)
        val newest = Newest().with(show(1), listOf(episode("old", 1), episode("new", 2)), 1).with(show(2), listOf(episode("x", 5)), 1)
        show(model(), Playback(podcasts = library), newest)
        reach("followed-1")
        compose.onNodeWithTag("fresh-1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("fresh-2", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("allFollowed").performClick()
        compose.onNodeWithTag("libraryPodcasts").assertIsSelected()
        compose.onNodeWithTag("following-2").assertExists()
        compose.onNodeWithTag("showsEpisodes").performClick()
        compose.onNodeWithTag("latest-0").performClick()
        assertEquals(Command.PlayEpisode(show(2), episode("x", 5)), commands.last())
        compose.onNodeWithTag("showsCovers").performClick()
        compose.onNodeWithTag("following-1").performClick()
        compose.onNodeWithTag("showTitle").assertTextEquals("Show 1")
    }

    @Test fun oneSearchFindsStationsAndPodcasts() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("query").performTextInput("jazz")
        compose.onNodeWithTag("query").performImeAction()
        assertEquals(listOf("jazz"), searched)
        compose.onNodeWithTag("resultsPodcasts").assertTextEquals("Podcasts 6")
        reach("morePodcasts")
        compose.onNodeWithTag("result-1").assertExists()
        compose.onNodeWithTag("result-5").assertDoesNotExist()
        compose.onNodeWithTag("morePodcasts").performClick()
        reach("result-5")
        compose.onNodeWithTag("result-5").performClick()
        compose.onNodeWithTag("showTitle").assertTextEquals("Show 5")
    }

    @Test fun aKindOfProgrammeSearchesTheDirectoriesForIt() {
        val model = model()
        show(model)
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("genre-news").performClick()
        assertEquals(listOf("news"), searched)
        assertTrue(model.state.value.online)
        compose.onNodeWithTag("genre-news").assertDoesNotExist()
        compose.onNodeWithTag("query").performTextClearance()
        compose.onNodeWithTag("browsePodcasts").performScrollTo().performClick()
        compose.onNodeWithTag("startPodcasts").assertIsSelected()
    }

    @Test fun aFavoriteIsRemovedFromItsOwnMenu() {
        val model = model()
        model.toggleFavorite(jazz)
        show(model)
        compose.onNodeWithTag("placeLibrary").performClick()
        compose.onNodeWithTag("more-jazz").performClick()
        compose.onNodeWithTag("removeFavorite").performClick()
        assertTrue(model.state.value.saved.isEmpty())
        compose.onNodeWithTag("libraryHeard").assertExists()
    }
}
