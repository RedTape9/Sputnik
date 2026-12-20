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
class TransferTest {
    @get:Rule val compose = createComposeRule()

    private class FakeFiles(var incoming: String = "") : FileAccess {
        val saved = mutableMapOf<String, String>()
        override fun open(onText: (String) -> Unit) = onText(incoming)
        override fun save(name: String, text: String) {
            saved[name] = text
        }
    }

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val one = Station("1", "Radio One", "DE", "de", listOf(Stream("https://one.example/live", "MP3", 128)))
    private val files = FakeFiles()
    private val commands = mutableListOf<Command>()
    private val heard = ListeningHistory().record(one, 4)

    private fun model() = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(one), Dispatchers.Unconfined)

    private val show = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily")
    private val followed = PodcastLibrary().follow(show, 5).heard(show, Episode("e1", "One", "https://cdn.example/1.mp3"), 60_000, 600_000, 9)

    private fun open(model: RadioModel, podcasts: PodcastLibrary = PodcastLibrary()) {
        compose.setContent { RadioScreen(model, Playback(listened = heard, podcasts = podcasts), { _, _ -> }, {}, {}, {}, commands::add, files) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("transfer").performScrollTo().performClick()
    }

    @Test fun stationListIsPreviewedBeforeItsNewStationsAreSaved() {
        files.incoming = "#EXTM3U\n#EXTINF:-1,Jazz Lounge\nhttps://jazz.example/live\n#EXTINF:-1,Plain\nhttp://plain.example/live\nhttps://one.example/live"
        val model = model()
        model.toggleFavorite(one)
        open(model)
        compose.onNodeWithTag("importList").performClick()
        compose.onNodeWithText("Jazz Lounge").assertExists()
        compose.onNodeWithText("1 new", substring = true).assertExists()
        assertEquals(1, LocalFavorites(context).load().size)
        compose.onNodeWithTag("confirmImport").performClick()
        assertEquals(listOf("Radio One", "Jazz Lounge"), LocalFavorites(context).load().map { it.name })
    }

    @Test fun aFileThatIsNoStationListChangesNothing() {
        files.incoming = "<html>nothing</html>"
        open(model())
        compose.onNodeWithTag("importList").performClick()
        compose.onNodeWithText("not a station list", substring = true).assertExists()
        assertTrue(LocalFavorites(context).load().isEmpty())
    }

    @Test fun favoritesAreExportedAsAStationList() {
        val model = model()
        model.toggleFavorite(one)
        open(model)
        compose.onNodeWithTag("exportList").performClick()
        assertEquals("#EXTM3U\n#EXTINF:-1,Radio One\nhttps://one.example/live\n", files.saved["sputnik-favorites.m3u"])
    }

    @Test fun backupBringsFavoritesSettingsAndHistoryBackAfterEverythingWasDeleted() {
        val model = model()
        model.toggleFavorite(one)
        model.setDark(true)
        open(model)
        compose.onNodeWithTag("backupHistory").performScrollTo().performClick()
        compose.onNodeWithTag("createBackup").performScrollTo().performClick()
        val backup = files.saved.getValue("sputnik-backup.json")
        model.clearFavorites()
        files.incoming = backup
        compose.onNodeWithTag("restoreBackup").performScrollTo().performClick()
        compose.onNodeWithTag("restoreMerge").performClick()
        assertEquals(listOf(one), LocalFavorites(context).load())
        compose.runOnIdle {
            assertTrue(commands.contains(Command.RestoreStations(heard)))
            assertTrue(commands.any { it is Command.Network })
        }
    }

    @Test fun damagedBackupIsRefusedAndNothingIsLost() {
        val model = model()
        model.toggleFavorite(one)
        files.incoming = "{broken"
        open(model)
        compose.onNodeWithTag("restoreBackup").performScrollTo().performClick()
        compose.onNodeWithText("not a Sputnik backup", substring = true).assertExists()
        assertEquals(listOf(one), LocalFavorites(context).load())
        assertTrue(commands.isEmpty())
    }

    @Test fun theBackupAlsoCarriesFollowedShowsAndWhatWasHeard() {
        open(model(), followed)
        compose.onNodeWithText("your podcasts with what you have heard", substring = true).assertExists()
        compose.onNodeWithTag("createBackup").performScrollTo().performClick()
        val backup = files.saved.getValue("sputnik-backup.json")
        assertEquals(followed, BackupStorage.decode(backup)?.podcasts)
        files.incoming = backup
        compose.onNodeWithTag("restoreBackup").performScrollTo().performClick()
        compose.onNodeWithTag("restoreReplace").performClick()
        compose.runOnIdle { assertTrue(commands.contains(Command.RestorePodcasts(followed))) }
    }
}
