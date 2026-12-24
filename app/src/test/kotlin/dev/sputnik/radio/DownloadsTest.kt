package dev.sputnik.radio

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class DownloadsTest {
    @get:Rule val compose = createComposeRule()

    private val daily = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily", "")
    private val science = Podcast("12", "Science Hour", "A Lab", "https://feeds.example/science", "")
    private fun episode(n: Int) = Episode("e$n", "Episode $n", "https://cdn.example/$n.mp3", publishedAt = n * 86_400_000L, durationMs = 40 * 60_000L)

    /** Keeps downloads in memory; everything fetched is here at once unless [fate] says otherwise. */
    private class Memory : EpisodeFiles {
        val there = linkedMapOf<Started, Saved>()
        var fate = Saved.YES
        val refuse = mutableSetOf<String>()
        override fun state(podcast: Podcast, episode: Episode) = there[Started(podcast, episode)] ?: Saved.NO
        override fun save(podcast: Podcast, episode: Episode): Boolean {
            if (episode.id in refuse) return false
            there[Started(podcast, episode)] = fate
            return true
        }
        override fun remove(podcast: Podcast, episode: Episode) { there.remove(Started(podcast, episode)) }
        override fun local(podcast: Podcast, episode: Episode): String? = null
        override fun kept() = there.keys.toList()
        override fun bytes(podcast: Podcast, episode: Episode) = if (state(podcast, episode) == Saved.YES) 30_000_000L else 0
    }

    private val files = Memory()
    private var episodes = (12 downTo 1).map(::episode)
    private var offline = false
    private val catalog = object : PodcastCatalog {
        override fun search(term: String, country: String) = emptyList<Podcast>()
        override fun top(country: String) = listOf(daily, science)
        override fun episodes(podcast: Podcast) = if (offline) throw IOException("offline") else episodes
    }
    private val commands = mutableListOf<Command>()
    private var route by mutableStateOf<PodcastRoute>(PodcastRoute.Browse)
    private var closed = false
    private val notices = Notices()

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined }
    @After fun restore() { podcastLoading = Dispatchers.IO }

    private fun open(at: PodcastRoute) {
        route = at
        compose.setContent { SputnikTheme(false) {
            CompositionLocalProvider(LocalNotices provides notices) { PodcastScreen(route, catalog, Playback(), commands::add, { route = it }, {}, files) { closed = true } }
        } }
        compose.waitForIdle()
    }

    private fun keep(podcast: Podcast, vararg numbers: Int) = numbers.forEach { files.save(podcast, episode(it)) }

    @Test fun oneEpisodeIsDeletedOnlyAfterAQuestion() {
        keep(daily, 12)
        open(PodcastRoute.Show(daily))
        compose.onNodeWithTag("download-0").performClick()
        compose.onNodeWithText("Delete 1 episode from your phone?").assertExists()
        compose.onNodeWithText("Frees 30 MB.").assertExists()
        compose.onNodeWithTag("keepEpisodes").performClick()
        assertEquals(1, files.there.size)
        compose.onNodeWithTag("download-0").performClick()
        compose.onNodeWithTag("confirmDeleteEpisodes").performClick()
        assertTrue(files.there.isEmpty())
    }

    @Test fun aLongPressBeginsPickingAndSeveralEpisodesAreFetchedTogether() {
        files.refuse += "e10"
        open(PodcastRoute.Show(daily))
        compose.onNodeWithTag("episode-0").performTouchInput { longClick() }
        compose.onNodeWithTag("podcastTitle").assertTextEquals("1 selected")
        compose.onNodeWithTag("episode-1").performClick()
        compose.onNodeWithTag("episode-2").performClick()
        compose.onNodeWithTag("episode-0").assertIsOn()
        compose.onNodeWithTag("deletePicked").assertIsNotEnabled()
        compose.onNodeWithTag("fetchPicked").performClick()
        assertEquals(listOf("e12", "e11"), files.there.keys.map { it.episode.id })
        compose.onNodeWithText("2 downloads started. 1 episode cannot be downloaded.").assertExists()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("The Daily")
        assertTrue("picking plays nothing", commands.none { it is Command.PlayEpisode })
    }

    @Test fun whatIsHereAlreadyIsNotFetchedAgainAndOnlyThatIsDeleted() {
        keep(daily, 12)
        open(PodcastRoute.Show(daily))
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("episode-0").performClick()
        compose.onNodeWithTag("episode-1").performClick()
        compose.onNodeWithTag("episode-0").assertTextContains("Downloaded", substring = true)
        compose.onNodeWithContentDescription("Download selected: 1").assertExists()
        compose.onNodeWithContentDescription("Delete selected: 1").performClick()
        compose.onNodeWithTag("confirmDeleteEpisodes").performClick()
        assertTrue(files.there.isEmpty())
    }

    @Test fun manyDownloadsAtOnceAreAskedAbout() {
        open(PodcastRoute.Show(daily))
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        compose.onNodeWithTag("fetchPicked").performClick()
        compose.onNodeWithText("Download 12 episodes?").assertExists()
        assertTrue(files.there.isEmpty())
        compose.onNodeWithTag("confirmFetchEpisodes").performClick()
        assertEquals(12, files.there.size)
    }

    @Test fun allDownloadsAreListedShowByShowWithTheirSize() {
        keep(science, 3)
        keep(daily, 5, 7)
        open(PodcastRoute.Browse)
        compose.onNodeWithTag("downloadsOpen").assertTextContains("3 episodes, 90 MB").performClick()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("Downloaded")
        compose.onNodeWithTag("downloadsTotal").assertTextEquals("3 episodes, 90 MB")
        compose.onNodeWithTag("group-12").assertTextContains("1 episode, 30 MB")
        compose.onNodeWithTag("kept-1").assertTextContains("Episode 7").performClick()
        assertEquals(Command.PlayEpisode(daily, episode(7)), commands.last())
        // The heading leads to the show, and back leads here again.
        compose.onNodeWithTag("group-11").assertTextContains("2 episodes, 60 MB").performClick()
        compose.onNodeWithTag("episodeList").assertExists()
        compose.onNodeWithTag("podcastBack").performClick()
        compose.onNodeWithTag("downloadsList").assertExists()
        compose.onNodeWithTag("podcastBack").performClick()
        assertEquals(PodcastRoute.Browse, route)
    }

    @Test fun aWholeShowIsPickedByItsHeadingAndDeletedAfterTheQuestion() {
        keep(science, 3)
        keep(daily, 5, 7)
        open(PodcastRoute.Downloads)
        compose.onNodeWithTag("kept-1").performTouchInput { longClick() }
        compose.onNodeWithTag("group-11").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("2 selected")
        compose.onNodeWithTag("deletePicked").performClick()
        compose.onNodeWithText("Delete 2 episodes from your phone?").assertExists()
        compose.onNodeWithText("Frees 60 MB.").assertExists()
        assertEquals(3, files.there.size)
        compose.onNodeWithTag("confirmDeleteEpisodes").performClick()
        assertEquals(listOf("12"), files.there.keys.map { it.podcast.id })
        compose.onNodeWithTag("group-11").assertDoesNotExist()
        compose.onNodeWithTag("podcastTitle").assertTextEquals("Downloaded")
    }

    @Test fun aMessageDoesNotCoverTheButtonsWhilePicking() {
        keep(daily, 5)
        open(PodcastRoute.Downloads)
        notices.show(Notice("Removed from the device."))
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        val message = compose.onNodeWithText("Removed from the device.").fetchSemanticsNode().boundsInRoot
        assertTrue(message.bottom <= compose.onNodeWithTag("deletePicked").fetchSemanticsNode().boundsInRoot.top)
    }

    @Test fun backEndsPickingBeforeItLeavesThePage() {
        keep(daily, 5)
        open(PodcastRoute.Downloads)
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("podcastBack").performClick()
        assertEquals(PodcastRoute.Downloads, route)
        compose.onNodeWithTag("kept-0").performClick()
        assertEquals(listOf<Command>(Command.PlayEpisode(daily, episode(5))), commands)
    }

    @Test fun runningAndFailedDownloadsSaySoAndFailedOnesCanBeTriedAgain() {
        files.fate = Saved.FAILED
        keep(daily, 5)
        open(PodcastRoute.Downloads)
        compose.onNodeWithTag("kept-0").assertTextContains("Download failed", substring = true)
        files.fate = Saved.LOADING
        compose.onNodeWithTag("pickEpisodes").performClick()
        compose.onNodeWithTag("pickAll").performClick()
        compose.onNodeWithTag("fetchPicked").performClick()
        compose.onNodeWithTag("kept-0").assertTextContains("Downloading", substring = true)
        // Stopping a download loses nothing and asks nothing.
        compose.onNodeWithTag("keptState-0").performClick()
        assertTrue(files.there.isEmpty())
    }

    @Test fun withoutDownloadsThePageSaysHowToGetSome() {
        open(PodcastRoute.Browse)
        compose.onNodeWithTag("downloadsOpen").assertTextContains("No episodes yet").performClick()
        compose.onNodeWithText("Nothing downloaded yet", substring = true).assertExists()
        compose.onNodeWithTag("pickEpisodes").assertDoesNotExist()
    }

    @Test fun withoutAConnectionTheSavedEpisodesOfAShowCanStillBePicked() {
        keep(daily, 5)
        offline = true
        open(PodcastRoute.Show(daily))
        compose.onNodeWithTag("kept-0").performTouchInput { longClick() }
        compose.onNodeWithTag("deletePicked").assertIsEnabled()
    }

    @Test fun picturesForReview() {
        RuntimeEnvironment.setQualifiers("+de")
        keep(science, 3)
        keep(daily, 5, 7)
        open(PodcastRoute.Downloads)
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/downloads-de.png")
        compose.onNodeWithTag("kept-1").performTouchInput { longClick() }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/downloads-pick-de.png")
        compose.onNodeWithTag("deletePicked").performClick()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/downloads-ask-de.png")
        compose.onNodeWithTag("keepEpisodes").performClick()
        compose.runOnIdle { route = PodcastRoute.Show(daily) }
        compose.onNodeWithTag("episode-1").performTouchInput { longClick() }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/show-pick-de.png")
    }
}
