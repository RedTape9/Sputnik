package dev.sputnik.radio

import android.app.Application
import android.provider.Settings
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp")
class TranscriptScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val show = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily")
    private val written = Episode("e1", "Episode 1", "https://cdn.example/1.mp3", transcripts = listOf(TranscriptSource("https://cdn.example/1.vtt", "text/vtt")))
    private val timed = Transcript((0 until 60).map { TranscriptLine(it * 10_000L, if (it % 20 == 5) "Now the moon, part $it" else "Sentence $it", if (it < 30) "Anna" else "Ben") })
    private val commands = mutableListOf<Command>()
    private var answer: () -> Transcript = { timed }
    private val catalog = object : PodcastCatalog {
        override fun search(term: String, country: String) = emptyList<Podcast>()
        override fun top(country: String) = emptyList<Podcast>()
        override fun episodes(podcast: Podcast) = emptyList<Episode>()
        override fun transcript(episode: Episode) = answer()
    }
    private var playback by mutableStateOf(Playback())

    @Before fun answersArriveAtOnce() { podcastLoading = Dispatchers.Unconfined }
    @After fun restore() { podcastLoading = Dispatchers.IO }

    private fun at(positionMs: Long, episode: Episode = written, device: String? = null): Playback {
        val carried = episode.asStation(show)
        return Playback(
            stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true,
            episode = EpisodeOnAir(show, episode, positionMs, 600_000, 1f), castDevice = device,
        )
    }

    private fun open(start: Playback) {
        playback = start
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, commands::add, podcasts = catalog) }
        compose.onNodeWithTag("expandPlayer").performClick()
    }

    private fun read(start: Playback = at(0)) {
        open(start)
        compose.onNodeWithTag("transcript").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test fun anEpisodeWithoutATextOffersNone() {
        open(at(0, written.copy(transcripts = emptyList())))
        compose.onNodeWithTag("transcript").assertDoesNotExist()
        compose.onNodeWithTag("captions").assertExists()
    }

    @Test fun aTextOfTheShowCanBeCopiedButNotDeleted() {
        read()
        compose.onNodeWithTag("transcriptMore").performClick()
        compose.onNodeWithTag("transcriptSave").assertExists()
        compose.onNodeWithTag("transcriptDelete").assertDoesNotExist()
        compose.onNodeWithTag("transcriptCopy").performClick()
        val text = context.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString()
        assertTrue(text.startsWith("Anna: Sentence 0\n\nSentence 1"))
    }

    @Test fun theTextFollowsTheVoice() {
        read(at(12_000))
        compose.onNodeWithTag("line-1").assertIsSelected().assertTextContains("Sentence 1")
        compose.onNodeWithTag("line-0").assertTextContains("0:00  Anna")
        playback = at(405_000)
        compose.waitForIdle()
        compose.onNodeWithTag("line-40").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("line-1").assertDoesNotExist()
    }

    @Test fun aTapOnAPassagePlaysFromThere() {
        read()
        compose.onNodeWithTag("line-3").performClick()
        assertEquals(Command.Seek(30_000), commands.last())
    }

    @Test fun scrollingByHandStopsTheFollowingUntilItIsAskedFor() {
        read(at(0))
        compose.onNodeWithTag("transcriptFollow").assertDoesNotExist()
        compose.onNodeWithTag("transcriptLines").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithTag("transcriptFollow").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("line-0").assertIsDisplayed()
        compose.onNodeWithTag("transcriptFollow").assertDoesNotExist()
    }

    @Test fun aWordIsFoundAndTheMatchesCanBeSteppedThrough() {
        read()
        compose.onNodeWithTag("transcriptQuery").performTextInput("MOON")
        compose.onNodeWithTag("transcriptHits", useUnmergedTree = true).assertTextEquals("1/3")
        compose.onNodeWithTag("line-5").assertIsDisplayed()
        compose.onNodeWithTag("transcriptNext").performClick()
        compose.onNodeWithTag("line-25").assertIsDisplayed()
        compose.onNodeWithTag("transcriptPrevious").performClick()
        compose.onNodeWithTag("transcriptPrevious").performClick()
        compose.onNodeWithTag("line-45").assertIsDisplayed()
        compose.onNodeWithTag("transcriptQuery").performTextClearance()
        compose.onNodeWithTag("transcriptQuery").performTextInput("xyz")
        compose.onNodeWithTag("transcriptHits", useUnmergedTree = true).assertTextEquals("0")
    }

    @Test fun aTextWithoutTimesIsReadableButDoesNotPretendToFollow() {
        answer = { parsePlainTranscript("First paragraph.\nSecond paragraph.") }
        read()
        compose.onNodeWithTag("line-1").assertTextContains("Second paragraph.").assertIsNotSelected().assertHasNoClickAction()
        compose.onNodeWithText("It has no times", substring = true).assertExists()
        compose.onNodeWithTag("transcriptFollow").assertDoesNotExist()
    }

    @Test fun aTextThatCannotBeLoadedCanBeTriedAgain() {
        answer = { throw IOException("offline") }
        read()
        compose.onNodeWithText("cannot be loaded right now", substring = true).assertExists()
        answer = { timed }
        compose.onNodeWithTag("transcriptRetry").performClick()
        compose.onNodeWithTag("line-0").assertExists()
    }

    @Test fun captionsAreExplainedAndAndroidsPageOpens() {
        open(at(0))
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("captions").performScrollTo().performClick()
        compose.onNodeWithText("no sound is sent anywhere", substring = true).assertExists()
        compose.onNodeWithTag("openCaptions").performClick()
        assertEquals(LIVE_CAPTION, shadowOf(context).nextStartedActivity.action)
        compose.onNodeWithTag("openCaptions").assertDoesNotExist()
    }

    @Test fun aPhoneWithoutThatPageShowsItsAccessibilitySettings() {
        shadowOf(context).checkActivities(true)
        shadowOf(context.packageManager).addResolveInfoForIntent(
            android.content.Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "com.android.settings"; name = "A" } },
        )
        context.openCaptions()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(context).nextStartedActivity.action)
    }

    @Test fun whatACastDevicePlaysThePhoneCannotCaption() {
        open(at(0, device = "Living room"))
        compose.onNodeWithTag("captions").assertDoesNotExist()
    }

    @Test fun captionsCanBeSwitchedOffForSputnikAndTheButtonSaysSo() {
        open(at(0))
        compose.onNodeWithTag("playerMore").performScrollTo().performClick()
        compose.onNodeWithTag("captions").performScrollTo().assertTextEquals("Captions").performClick()
        compose.onNodeWithTag("captionsSwitch").assertIsOn().performClick()
        assertEquals(Command.Captions(false), commands.last())
        playback = playback.copy(captions = false)
        compose.onNodeWithTag("captionsSwitch").assertIsOff()
        compose.onNodeWithTag("captionsBlocked").assertExists()
        compose.onNodeWithTag("openCaptions").assertDoesNotExist()
        compose.onNodeWithTag("captionsClose").performClick()
    }
}
