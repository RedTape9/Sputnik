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
class LinkHealthScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, checked: Long?) =
        Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)), checkedAt = checked)
    private val fresh = station("a", 1_000)
    private val unchecked = station("b", null)
    private val failing = station("c", 2_000)

    private fun model() = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), listOf(fresh, unchecked, failing), Dispatchers.Unconfined,
        shelves = LocalShelves(context),
    )

    @Test fun theFilterKeepsCheckedStationsAndDropsTheOneThatFailedHere() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(troubled = setOf("c")), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").performClick()
        compose.onNodeWithTag("checkedOnly").performScrollTo().performClick()
        compose.onNodeWithTag("apply").performClick()
        compose.runOnIdle { assertEquals(listOf(fresh), model.state.value.visible) }
    }

    @Test fun aStationThatFailedHereStaysInTheListWithAMark() {
        val model = model()
        compose.setContent { RadioScreen(model, Playback(troubled = setOf("c")), { _, _ -> }, {}, {}, {}) }
        compose.runOnIdle { assertEquals(3, model.state.value.visible.size) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Radio c"))
        compose.onNodeWithText("Could not be played here last time").assertExists()
        model.showCard(failing)
        compose.onNodeWithTag("cardTroubled").assertExists()
    }

    @Test fun aBackupBringsCollectionsAndPinsBack() {
        val model = model()
        model.toggleFavorite(fresh)
        model.toggleFavorite(failing)
        model.createFolder("Morning")
        model.toggleInFolder(1, "a")
        model.pin("c")
        val file = model.backup(null, Profiles())
        model.clearFavorites()
        assertEquals(Shelves(listOf(Folder(1, "Morning"))), model.state.value.shelves)
        model.restore(file, replace = true, history = ListeningHistory(), profiles = Profiles())
        assertEquals(Shelves(listOf(Folder(1, "Morning", listOf("a"))), listOf("c")), LocalShelves(context).load())
        assertEquals(listOf(fresh, failing), model.state.value.saved)
    }
}
