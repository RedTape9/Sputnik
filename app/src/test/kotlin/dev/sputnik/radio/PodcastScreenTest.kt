package dev.sputnik.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS")
class PodcastScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station("a", "Radio a", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)), tags = listOf("pop"), popularity = 9)
    private val daily = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily", "")
    private val science = Podcast("12", "Science Hour", "A Lab", "https://feeds.example/science", "")
    private fun episode(n: Int) = Episode("e$n", "Episode $n", "https://cdn.example/$n.mp3", publishedAt = n * 86_400_000L, durationMs = 40 * 60_000L, summary = "About thing $n")
    private val episodes = listOf(episode(3), episode(2), episode(1))
    private val commands = mutableListOf<Command>()
    private var offline = false
    private val asked = mutableListOf<String>()
    private val catalog = object : PodcastCatalog {
        override fun search(term: String, country: String): List<Podcast> { asked += "search:$term:$country"; if (offline) throw IOException("offline"); return listOf(science) }
        override fun top(country: String): List<Podcast> { asked += "top:$country"; if (offline) throw IOException("offline"); return listOf(daily, science) }
        override fun episodes(podcast: Podcast): List<Episode> { asked += "episodes:${podcast.id}"; if (offline) throw IOException("offline"); return episodes }
    }

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined }
    @After fun restore() { podcastLoading = Dispatchers.IO }

    private fun show(playback: Playback = Playback()) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(station), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, commands::add, podcasts = catalog) }
    }

    private fun openPodcasts() {
        compose.onNodeWithTag("startPodcasts").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen"))
        compose.onNodeWithTag("podcastsOpen").performClick()
    }

    @Test fun podcastsTakeThePlaceOfTheStationSuggestionsAndAskNobodyUntilOpened() {
        show()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsInvite"))
        compose.onAllNodesWithText("Podcasts").assertCountEquals(2) // the pill in the menu and the heading of the block
        compose.onNodeWithText("Recommended").assertDoesNotExist()
        compose.onNodeWithTag("pick-a").assertDoesNotExist()
        assertTrue(asked.isEmpty())
    }

    @Test fun theChartOfTheListenersCountryLeadsToAShowAndItsEpisodes() {
        show()
        openPodcasts()
        compose.waitForIdle()
        assertEquals(listOf("top:US"), asked.distinct())
        compose.onNodeWithTag("podcastList").performScrollToNode(hasText("Popular right now"))
        compose.onNodeWithText("Popular right now").assertExists()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasText("Catalog: Apple Podcasts"))
        compose.onNodeWithText("Catalog: Apple Podcasts").assertExists()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").assertTextContains("The Daily").performClick()
        compose.onAllNodesWithText("A Paper").onLast().assertExists()
        compose.onNodeWithTag("episode-0").assertTextContains("Episode 3")
        compose.onNodeWithText("About thing 3").assertDoesNotExist()
        compose.onNodeWithTag("episode-0").performClick()
        compose.onNodeWithTag("episodeAbout-0", useUnmergedTree = true).assertTextEquals("About thing 3")
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("playEpisode-1"))
        compose.onNodeWithTag("playEpisode-1").performClick()
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("follow"))
        compose.onNodeWithTag("follow").assertTextContains("Follow").performClick()
        assertEquals(listOf(Command.PlayEpisode(daily, episode(2)), Command.Follow(daily, 3 * 86_400_000L)), commands)
        compose.onNodeWithTag("podcastBack").performClick()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-12"))
        compose.onNodeWithTag("show-12").assertExists()
        compose.onNodeWithTag("podcastBack").performClick()
        compose.onNodeWithTag("show-12").assertDoesNotExist()
    }

    @Test fun theMenuOfAnyEpisodeLeadsToItsTextEvenBeforeItIsDownloaded() {
        val own = object : OwnTranscripts by NoOwnTranscripts {
            override val languages = setOf(Spoken.EN)
            override fun offered(podcast: Podcast, episode: Episode) = true
            override fun ready(podcast: Podcast, episode: Episode) = false
        }
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(station), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, commands::add, podcasts = catalog, ownTranscripts = own) }
        openPodcasts()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").performClick()
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("episodeMore-0"))
        compose.onNodeWithTag("episodeMore-0").performClick()
        compose.onNodeWithTag("writeEpisode-0").performClick()
        compose.onNodeWithTag("startTranscript").assertTextEquals("Download and write")
    }

    @Test fun aSearchReplacesTheChartAndClearingItBringsTheChartBack() {
        show()
        openPodcasts()
        compose.onNodeWithTag("podcastQuery").performTextInput("science")
        compose.onNodeWithTag("podcastSearch").performClick()
        compose.waitForIdle()
        assertEquals("search:science:US", asked.last())
        compose.onNodeWithTag("show-11").assertDoesNotExist()
        compose.onNodeWithTag("show-12").assertExists()
        compose.onNodeWithTag("podcastQuery").performTextClearance()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").assertExists()
    }

    @Test fun withoutAConnectionTheCatalogSaysSoAndCanBeAskedAgain() {
        offline = true
        show()
        compose.onNodeWithTag("startPodcasts").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("chartRetry"))
        compose.onNodeWithText("The podcast catalog cannot be reached.").assertExists()
        offline = false
        compose.onNodeWithTag("chartRetry").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("stage-0"))
        compose.onNodeWithTag("stage-0").assertExists()
    }

    @Test fun aBegunEpisodeAndTheFollowedShowsWaitOnTheStartScreen() {
        val library = PodcastLibrary().follow(daily, 2 * 86_400_000L).heard(daily, episode(2), 10 * 60_000L, 40 * 60_000L, 5)
        show(Playback(podcasts = library))
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("continueEpisode"))
        compose.onNodeWithTag("continueEpisode").assertTextContains("Episode 2").assertTextContains("30:00 left").performClick()
        assertEquals(listOf<Command>(Command.PlayEpisode(daily, episode(2))), commands)
        compose.onNodeWithTag("podcastsInvite").assertDoesNotExist()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("followed-11"))
        compose.onNodeWithTag("followed-11").performClick()
        compose.onNodeWithTag("newEpisodes").assertTextEquals("New: 1")
        compose.onNodeWithTag("follow").assertTextContains("Following")
        assertEquals(Command.SeenEpisodes("11", 3 * 86_400_000L), commands.last())
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("episodeMore-1"))
        compose.onNodeWithTag("episodeMore-1").performClick()
        compose.onNodeWithTag("markEpisode-1").performClick()
        assertEquals(Command.MarkEpisode(daily, episode(2), done = true), commands.last())
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("follow"))
        compose.onNodeWithTag("follow").performClick()
        assertEquals(Command.Unfollow("11"), commands.last())
    }

    @Test fun anEpisodeInThePlayerCanBeMovedThroughAndSpedUpAndIsNoStation() {
        val carried = episode(2).asStation(daily)
        val on = Playback(
            stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true,
            episode = EpisodeOnAir(daily, episode(2), positionMs = 10 * 60_000L, durationMs = 40 * 60_000L, speed = 1f),
        )
        show(on)
        compose.onNodeWithText("10:00 / 40:00", substring = true).assertExists()
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerStation").assertTextEquals("The Daily")
        compose.onNodeWithTag("playerEpisode").assertTextEquals("Episode 2")
        compose.onNodeWithTag("episodeAt").assertTextEquals("10:00")
        compose.onNodeWithText("−30:00").assertExists()
        compose.onNodeWithTag("playerFavorite").assertDoesNotExist()
        compose.onNodeWithTag("quality").assertDoesNotExist()
        compose.onNodeWithTag("aboutStation").assertDoesNotExist()
        compose.onNodeWithTag("previous").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back 15 seconds").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Forward 30 seconds").performClick()
        compose.onNodeWithTag("episodeSpeed").performScrollTo().assertTextContains("Speed 1×").performClick()
        assertEquals(listOf(Command.Jump(-15_000), Command.Jump(30_000), Command.Speed(1.2f)), commands)
    }

    @Test fun radioKeepsItsOwnPlayerWithoutAnythingOfAnEpisode() {
        show(Playback(stationId = "a", title = "Radio a", station = station, stream = station.streams.first(), active = true, canSkip = true))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("episodeSeek").assertDoesNotExist()
        compose.onNodeWithTag("jumpBack").assertDoesNotExist()
        compose.onNodeWithTag("previous").assertExists()
        compose.onNodeWithTag("playerFavorite").assertExists()
    }

    private fun sharedText(): String? {
        val chooser = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity ?: return null
        assertEquals(android.content.Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)
        return send?.getStringExtra(android.content.Intent.EXTRA_TEXT)
    }

    @Test fun aShowCanBeSharedFromItsPage() {
        show()
        openPodcasts()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").performClick()
        compose.onNodeWithTag("sharePodcast").assertContentDescriptionEquals("Share").performClick()
        assertEquals("The Daily\nhttps://podcasts.apple.com/podcast/id11", sharedText())
    }

    @Test fun theEpisodeInThePlayerCanBeShared() {
        val heard = episode(2).copy(link = "https://daily.example/2")
        val carried = heard.asStation(daily)
        show(Playback(stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true, episode = EpisodeOnAir(daily, heard, 0, null, 1f)))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("shareEpisode").performScrollTo().performClick()
        assertEquals("Episode 2 — The Daily\nhttps://daily.example/2", sharedText())
        compose.onNodeWithTag("shareStation").assertDoesNotExist()
    }

    @Test fun anEpisodeCanBeLinedUpFromItsMenuAndTakenOutAgain() {
        show()
        openPodcasts()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").performClick()
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("episodeMore-1"))
        compose.onNodeWithTag("episodeMore-1").performClick()
        compose.onNodeWithTag("queueEpisode-1").assertTextContains("Play next in line").performClick()
        assertEquals(Command.Enqueue(daily, episode(2)), commands.last())
    }

    @Test fun anEpisodeThatWaitsSaysSoAndCanBeTakenOutOfTheQueue() {
        show(Playback(podcasts = PodcastLibrary().enqueue(daily, episode(2))))
        openPodcasts()
        compose.onNodeWithTag("podcastList").performScrollToNode(hasTestTag("show-11"))
        compose.onNodeWithTag("show-11").performClick()
        compose.onNodeWithTag("episodeList").performScrollToNode(hasTestTag("episodeMore-1"))
        compose.onNodeWithTag("episode-1").assertTextContains("In the queue", substring = true)
        compose.onNodeWithTag("episodeMore-1").performClick()
        compose.onNodeWithTag("queueEpisode-1").assertTextContains("Take out of the queue").performClick()
        assertEquals(Command.Dequeue(daily, episode(2)), commands.last())
    }

    @Test fun thePlayerShowsWhatIsUpNextAndLetsItBePlayedOrRemoved() {
        val heard = episode(2)
        val carried = heard.asStation(daily)
        val waiting = PodcastLibrary().enqueue(daily, episode(1))
        show(Playback(stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true, episode = EpisodeOnAir(daily, heard, 0, null, 1f), podcasts = waiting))
        compose.onNodeWithTag("expandPlayer").performClick()
        compose.onNodeWithTag("queued-0").performScrollTo().assertTextContains("Episode 1")
        compose.onNodeWithTag("unqueue-0").performScrollTo().performClick()
        assertEquals(Command.Dequeue(daily, episode(1)), commands.last())
        compose.onNodeWithTag("queued-0").performScrollTo().performClick()
        assertEquals(Command.PlayEpisode(daily, episode(1)), commands.last())
    }
}
