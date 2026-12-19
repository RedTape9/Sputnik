package dev.sputnik.radio

import android.app.Notification
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.exoplayer.ExoPlayer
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
class RecognizeTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://a.example/live.mp3", "MP3", 128)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(stream))
    private val silent = Playback(stationId = "a", title = "Jazz One", station = jazz, stream = stream, active = true)

    private class Fake(override val available: Boolean = true, override var automatic: Boolean = false) : Recognizer {
        var starts = 0
        var allowed = 0
        override fun start(): Boolean { starts++; return automatic }
        override fun allow() { allowed++ }
    }

    private fun show(playback: Playback, recognizer: Recognizer) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, recognizer = recognizer) }
        compose.onNodeWithTag("expandPlayer").performClick()
    }

    @Test fun theButtonAppearsOnlyWhileTheStationNamesNoSong() {
        show(silent.copy(track = Track("Miles Davis", "So What")), Fake())
        compose.onNodeWithTag("recognize").assertDoesNotExist()
    }

    @Test fun withoutTheRecognitionAppThereIsNoButton() {
        show(silent, Fake(available = false))
        compose.onNodeWithTag("recognize").assertDoesNotExist()
    }

    @Test fun theFirstTapExplainsTheAccessAndLeadsToTheSystemSetting() {
        val recognizer = Fake()
        show(silent, recognizer)
        compose.onNodeWithTag("recognize").performScrollTo().performClick()
        compose.onNodeWithText("only at notifications from Shazam", substring = true).assertExists()
        assertEquals(0, recognizer.starts)
        compose.onNodeWithTag("recognizeAllow").performClick()
        assertEquals(1, recognizer.allowed)
    }

    @Test fun whoDeclinesGetsShazamOpenedAndIsNotAskedAgain() {
        val recognizer = Fake()
        show(silent, recognizer)
        compose.onNodeWithTag("recognize").performScrollTo().performClick()
        compose.onNodeWithTag("recognizeWithout").performClick()
        assertEquals(1, recognizer.starts)
        compose.onNodeWithTag("recognizeHint").assertTextContains("Shazam was opened", substring = true)
        compose.onNodeWithTag("recognize").performScrollTo().performClick()
        assertEquals(2, recognizer.starts)
        compose.onNodeWithTag("recognizeAllowLater").performScrollTo().performClick()
        assertEquals(1, recognizer.allowed)
    }

    @Test fun withAccessOneTapStartsListeningInTheBackground() {
        val recognizer = Fake(automatic = true)
        show(silent, recognizer)
        compose.onNodeWithTag("recognize").performScrollTo().performClick()
        assertEquals(1, recognizer.starts)
        compose.onNodeWithTag("recognizeHint").assertTextContains("Shazam is listening", substring = true)
        compose.onNodeWithTag("recognizeAllowLater").assertDoesNotExist()
    }

    private fun radio(player: ExoPlayer, clock: () -> Long) =
        RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), { 1_000 + clock() }) { clock() }

    @Test fun aRecognizedSongIsShownKeptInTheHistoryAndFadesAfterAFewMinutes() {
        val player = ExoPlayer.Builder(context).build()
        var now = 0L
        val radio = radio(player) { now }
        radio.connectionChanged(Connection(true))
        radio.command(Command.Recognized(Track("Nobody", "Ignored")))
        assertNull(radio.state.value.track)
        radio.start(listOf(jazz), jazz, null)
        radio.command(Command.Recognized(Track("Miles Davis", "So What")))
        assertEquals(Track("Miles Davis", "So What"), radio.state.value.track)
        assertEquals(listOf(Track("Miles Davis", "So What")), radio.state.value.history.entries.map { it.track })
        now = 3 * 60_000L
        radio.tick()
        assertNotNull(radio.state.value.track)
        now = 4 * 60_000L
        radio.tick()
        assertNull(radio.state.value.track)
        assertEquals(1, LocalTracks(context).history.entries.size)
        radio.release()
        player.release()
    }

    @Test fun onlyAShazamResultShortlyAfterAskingBecomesTheTitle() {
        val commands = mutableListOf<Command>()
        PlaybackLink.commands = { commands += it }
        try {
            val listener = org.robolectric.Robolectric.setupService(ShazamListener::class.java)
            fun post(pkg: String, title: String, text: String, ongoing: Boolean = false) {
                val notification = Notification.Builder(context, "x").setContentTitle(title).setContentText(text).setOngoing(ongoing).build()
                listener.onNotificationPosted(android.service.notification.StatusBarNotification(pkg, pkg, 1, null, 0, 0, 0, notification, android.os.Process.myUserHandle(), 0))
            }
            post(SHAZAM, "So What", "Miles Davis")
            assertTrue("nothing was asked for", commands.isEmpty())
            ShazamListener.expectUntil = android.os.SystemClock.elapsedRealtime() + 60_000
            post("com.other.app", "Secret", "Message")
            post(SHAZAM, "Tap to Shazam", "Identify music", ongoing = true)
            post(SHAZAM, "Not a status", "But ongoing", ongoing = true)
            assertTrue(commands.isEmpty())
            post(SHAZAM, "So What", "Miles Davis")
            post(SHAZAM, "Second", "Result")
            assertEquals(listOf<Command>(Command.Recognized(Track("Miles Davis", "So What"))), commands)
        } finally {
            PlaybackLink.commands = null
            ShazamListener.expectUntil = 0
        }
    }

    @Test fun whetherShazamIsInstalledDecidesIfRecognitionIsOffered() {
        val recognizer = ShazamRecognizer(context)
        assertFalse(recognizer.available)
        assertFalse(recognizer.automatic)
        val shazam = android.content.pm.PackageInfo().apply { packageName = SHAZAM }
        org.robolectric.Shadows.shadowOf(context.packageManager).installPackage(shazam)
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(SHAZAM)
        org.robolectric.Shadows.shadowOf(context.packageManager).addActivityIfNotPresent(android.content.ComponentName(SHAZAM, "$SHAZAM.Main"))
        org.robolectric.Shadows.shadowOf(context.packageManager).addIntentFilterForActivity(
            android.content.ComponentName(SHAZAM, "$SHAZAM.Main"),
            android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply { addCategory(android.content.Intent.CATEGORY_LAUNCHER) },
        )
        assertNotNull(launcher)
        assertTrue(recognizer.available)
    }
}
