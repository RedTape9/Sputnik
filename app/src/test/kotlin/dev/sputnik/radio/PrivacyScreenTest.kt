package dev.sputnik.radio

import android.content.Context
import android.content.pm.PackageManager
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
class PrivacyScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station("1", "Radio One", "DE", "de", listOf(Stream("https://one.example/live", "MP3", 128)))
    private val commands = mutableListOf<Command>()

    private fun model() = RadioModel(
        StationCatalog { listOf(station) }, LocalFavorites(context), listOf(station), Dispatchers.Unconfined,
        queries = LocalRecents(context), popular = { listOf(station) }, cache = LocalCatalog(context), country = "DE",
    )

    private fun open(model: RadioModel) {
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, commands::add) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("privacy").performScrollTo().performClick()
    }

    @Test fun appAsksOnlyForWhatPlaybackAlarmsAndTranscriptsNeed() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        val allowed = setOf(
            "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.WAKE_LOCK",
            "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            // The alarm: set again after a restart, ring on time, show its buttons, also above the lock screen.
            "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.POST_NOTIFICATIONS", "android.permission.USE_FULL_SCREEN_INTENT",
            // Transcripts: goes on writing a saved episode down while the listener uses other apps; granted without a question.
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
        )
        assertEquals(emptySet<String>(), requested.filterNot { it in allowed || it.startsWith(context.packageName) }.toSet())
    }

    @Test fun networkContactsAreNamedOpenly() {
        open(model())
        compose.onNodeWithText("Radio Browser", substring = true).assertExists()
        compose.onNodeWithText("no account", substring = true, ignoreCase = true).assertExists()
    }

    @Test fun searchesStationListCopyAndHistoriesAreClearedSeparately() {
        val model = model()
        model.setQuery("one")
        model.findOnline()
        model.setQuery("")
        assertTrue(LocalCatalog(context).load().isNotEmpty())
        open(model)
        compose.onNodeWithTag("clearSearches").performScrollTo().performClick()
        assertTrue(LocalRecents(context).load().isEmpty())
        assertTrue(LocalCatalog(context).load().isNotEmpty())
        compose.onNodeWithTag("clearCatalog").performScrollTo().performClick()
        assertTrue(LocalCatalog(context).load().isEmpty())
        compose.onNodeWithTag("clearListening").performScrollTo().performClick()
        compose.onNodeWithTag("clearSongs").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.ClearStations, Command.ClearTracks), commands) }
    }

    @Test fun favoritesAreOnlyDeletedAfterAnExplicitConfirmation() {
        val model = model()
        model.toggleFavorite(station)
        open(model)
        compose.onNodeWithTag("clearFavorites").performScrollTo().performClick()
        assertEquals(1, LocalFavorites(context).load().size)
        compose.onNodeWithTag("confirmClearFavorites").performClick()
        assertTrue(LocalFavorites(context).load().isEmpty())
        assertTrue(model.state.value.saved.isEmpty())
    }
}
