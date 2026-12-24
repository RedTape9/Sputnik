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
class FoldersTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val a = station("a")
    private val b = station("b")
    private val c = station("c")

    private fun model(): RadioModel {
        LocalFavorites(context).save(listOf(a, b, c))
        return RadioModel(
            StationCatalog { emptyList() }, LocalFavorites(context), listOf(a, b, c), Dispatchers.Unconfined,
            shelves = LocalShelves(context),
        ).also { it.showFavorites(true) }
    }

    private fun show(model: RadioModel) = compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }

    @Test fun aCollectionIsCreatedFilledChosenAndSurvivesARestart() {
        val model = model()
        show(model)
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("newFolder"))
        compose.onNodeWithTag("newFolder").performScrollTo().performClick()
        compose.onNodeWithTag("stationName").performTextInput("Morning")
        compose.onNodeWithTag("confirmRename").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-b"))
        compose.onNodeWithTag("more-b").performClick()
        compose.onNodeWithTag("chooseFolders").performClick()
        compose.onNodeWithTag("inFolder-1").performClick()
        compose.onNodeWithTag("foldersDone").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("folder-1"))
        compose.onNodeWithTag("folder-1").performClick()
        compose.runOnIdle { assertEquals(listOf(b), model.state.value.visible) }
        assertEquals(Shelves(listOf(Folder(1, "Morning", listOf("b")))), LocalShelves(context).load())
    }

    @Test fun deletingACollectionKeepsTheStationAmongTheFavoritesAndInOtherCollections() {
        val model = model()
        model.createFolder("One")
        model.createFolder("Two")
        model.toggleInFolder(1, "a")
        model.toggleInFolder(2, "a")
        model.showFolder(1)
        show(model)
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("folderTools"))
        compose.onNodeWithTag("folderTools").assertTextContains("Edit “One”").performClick()
        compose.onNodeWithTag("deleteFolder").performClick()
        compose.runOnIdle {
            assertNull(model.state.value.folder)
            assertEquals(listOf(a, b, c), model.state.value.visible)
            assertEquals(listOf(Folder(2, "Two", listOf("a"))), model.state.value.shelves.folders)
        }
        assertEquals(listOf(a, b, c), LocalFavorites(context).load())
    }

    @Test fun pinnedStationsStayOnTopAndOthersCanBeMoved() {
        val model = model()
        show(model)
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-c"))
        compose.onNodeWithTag("more-c").performClick()
        compose.onNodeWithTag("pin").performClick()
        compose.runOnIdle { assertEquals(listOf(c, a, b), model.state.value.visible) }
        compose.onNodeWithContentDescription("Pinned").assertExists()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("more-a"))
        compose.onNodeWithTag("more-a").performClick()
        compose.onNodeWithTag("moveDown").performClick()
        compose.runOnIdle { assertEquals(listOf(c, b, a), model.state.value.visible) }
        assertEquals(listOf(b, a, c), LocalFavorites(context).load())
    }

    @Test fun removingAFavoriteAlsoRemovesItFromCollectionsAndPins() {
        val model = model()
        model.createFolder("One")
        model.toggleInFolder(1, "a")
        model.pin("a")
        model.toggleFavorite(a)
        assertEquals(Shelves(listOf(Folder(1, "One"))), LocalShelves(context).load())
    }

    @Test fun theDirectoryListOffersNoCollectionTools() {
        val model = model()
        model.showFavorites(false)
        show(model)
        compose.onNodeWithTag("newFolder").assertDoesNotExist()
        compose.onNodeWithTag("more-a").assertDoesNotExist()
    }
}
