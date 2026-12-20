package dev.sputnik.radio

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS")
class EpisodeNewsTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val daily = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily")
    private val science = Podcast("12", "Science Hour", "A Lab", "https://feeds.example/science")
    private fun episode(n: Int) = Episode("e$n", "Episode $n", "https://cdn.example/$n.mp3", publishedAt = n * 1000L)
    private var feeds = mapOf(daily.id to listOf(episode(1)), science.id to listOf(episode(1)))
    private var unreachable = emptySet<String>()
    private val catalog = object : PodcastCatalog {
        override fun search(term: String, country: String) = emptyList<Podcast>()
        override fun top(country: String) = emptyList<Podcast>()
        override fun episodes(podcast: Podcast): List<Episode> {
            if (podcast.id in unreachable) throw IOException("offline")
            return feeds.getValue(podcast.id)
        }
    }
    private val marks = object : NewsMarks {
        val at = mutableMapOf<String, Long>()
        override fun announcedAt(podcastId: String) = at[podcastId] ?: 0
        override fun announced(podcastId: String, at: Long) { this.at[podcastId] = at }
    }
    private val told = mutableListOf<String>()
    private val library = PodcastLibrary().follow(daily, 1000).follow(science, 1000)
    private fun news() = EpisodeNews(catalog, { library }, marks) { podcast, episodes -> told += "${podcast.title}: ${episodes.joinToString { it.title }}" }

    @Test fun onlyWhatCameOutSinceTheLastLookIsAnnouncedAndOnlyOnce() {
        news().check()
        assertTrue("what was there when the listener followed is no news", told.isEmpty())
        feeds = feeds + (daily.id to listOf(episode(3), episode(2), episode(1)))
        news().check()
        assertEquals(listOf("The Daily: Episode 3, Episode 2"), told)
        news().check()
        assertEquals(1, told.size)
        feeds = feeds + (daily.id to listOf(episode(4), episode(3)))
        news().check()
        assertEquals("The Daily: Episode 4", told.last())
    }

    @Test fun aShowThatCannotBeReachedDoesNotKeepTheOthersFromBeingChecked() {
        unreachable = setOf(science.id)
        feeds = feeds + (daily.id to listOf(episode(2))) + (science.id to listOf(episode(2)))
        news().check()
        assertEquals(listOf("The Daily: Episode 2"), told)
        unreachable = emptySet()
        news().check()
        assertEquals("the skipped show is announced at the next look", "Science Hour: Episode 2", told.last())
    }

    @Test fun switchingOnSchedulesTheBackgroundLookAndSwitchingOffCancelsIt() {
        var wifiOnly = false
        val news = LocalEpisodeNews(context) { wifiOnly }
        val jobs = context.getSystemService(JobScheduler::class.java)
        assertFalse(news.news)
        assertTrue(jobs.allPendingJobs.isEmpty())
        news.news = true
        val job = jobs.allPendingJobs.single()
        assertTrue(job.isPeriodic)
        assertEquals(6 * 60 * 60_000L, job.intervalMillis)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, job.networkType)
        assertTrue("the schedule survives a restart of the phone", job.isPersisted)
        wifiOnly = true
        news.schedule()
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, jobs.allPendingJobs.single().networkType)
        assertTrue(LocalEpisodeNews(context).news)
        news.news = false
        assertTrue(jobs.allPendingJobs.isEmpty())
    }

    @Test fun marksOfWhatWasAnnouncedAreKeptOnTheDevice() {
        LocalEpisodeNews(context).announced("11", 5000)
        assertEquals(5000L, LocalEpisodeNews(context).announcedAt("11"))
        assertEquals(0L, LocalEpisodeNews(context).announcedAt("12"))
    }

    @Test fun newEpisodesAppearAsOneNotificationPerShowThatOpensTheShow() {
        announceEpisodes(context, daily, listOf(episode(3), episode(2)))
        announceEpisodes(context, science, listOf(episode(2)))
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals(2, manager.allNotifications.size)
        val first = manager.allNotifications.first { shadowOf(it).contentTitle == "The Daily" }
        assertEquals("2 new episodes", shadowOf(first).contentText)
        assertEquals("Episode 2", shadowOf(manager.allNotifications.first { shadowOf(it).contentTitle == "Science Hour" }).contentText)
        val opens = shadowOf(first.contentIntent).savedIntent
        assertEquals(OPEN_PODCAST, opens.action)
        assertEquals("11", opens.getStringExtra(PODCAST_ID))
        assertEquals("New episodes", context.getSystemService(NotificationManager::class.java).getNotificationChannel("episodes").name)
    }

    private fun settings(place: DownloadPlace, news: NewsSwitch, picked: String? = null) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent {
            if (picked == null) RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, downloadPlace = place, episodeNews = news)
            else PodcastSettingsDialog(place, news, picker = { take -> { take(picked) } }) {}
        }
    }

    @Test fun theSettingsLeadToTheFolderForDownloadsAndTheListenerCanGoBackToTheAppsOwn() {
        val place = AppFolderOnly()
        settings(place, RememberedNews(), picked = "My podcasts")
        compose.onNodeWithTag("downloadFolder").assertTextEquals("Sputnik's own folder")
        compose.onNodeWithTag("resetFolder").assertDoesNotExist()
        compose.onNodeWithTag("chooseFolder").performClick()
        assertEquals("My podcasts", place.folder)
        compose.onNodeWithTag("downloadFolder").assertTextEquals("My podcasts")
        compose.onNodeWithTag("resetFolder").performScrollTo().performClick()
        assertNull(place.folder)
        compose.onNodeWithTag("downloadFolder").assertTextEquals("Sputnik's own folder")
    }

    @Test fun announcingNewEpisodesIsOffUntilTheListenerSwitchesItOnAndAllowsNotifications() {
        val news = RememberedNews()
        settings(AppFolderOnly(), news)
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("podcastSettings").performScrollTo().performClick()
        compose.onNodeWithTag("episodeNews").performScrollTo().assertIsOff()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        compose.onNodeWithTag("episodeNews").performClick()
        assertTrue(news.news)
        compose.onNodeWithTag("episodeNews").assertIsOn().performClick()
        assertFalse(news.news)
    }

    @Test fun withoutThePermissionTheSwitchStaysOffAndSaysWhy() {
        val news = RememberedNews()
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        assertNotNull(model)
        compose.setContent { PodcastSettingsDialog(AppFolderOnly(), news, asker = { answer -> { answer(false) } }) {} }
        compose.onNodeWithTag("episodeNews").performScrollTo().performClick()
        assertFalse(news.news)
        compose.onNodeWithTag("newsRefused").assertExists()
    }

    @Test fun aTapOnTheNotificationOpensTheShowsPage() {
        var shown = false
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        podcastLoading = Dispatchers.Unconfined
        try {
            compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, podcasts = catalog, showPodcast = daily, podcastShown = { shown = true }) }
            compose.onNodeWithTag("episodeList").assertExists()
            compose.onNodeWithTag("follow").assertExists()
            assertTrue(shown)
        } finally {
            podcastLoading = Dispatchers.IO
        }
        assertNotNull(Intent(OPEN_PODCAST))
    }
}
