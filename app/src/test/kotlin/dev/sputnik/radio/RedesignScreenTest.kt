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
class RedesignScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, name: String, tags: String, clicks: Int?) = Station(
        id, name, "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)),
        tags = tags.split(',').filter(String::isNotBlank), popularity = clicks,
    )
    private val hits = station("hits", "Hit Radio", "pop", 900)
    private val jazz = station("jazz", "Jazz Lounge", "jazz", 40)
    private val bebop = station("bebop", "Bebop FM", "jazz", null)
    private val all = listOf(hits, jazz, bebop)
    private var played: Station? = null

    private fun model() = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), all, Dispatchers.Unconfined,
        appearance = LocalAppearance(context),
    )

    private fun show(model: RadioModel) = compose.setContent {
        RadioScreen(model, Playback(), { station, _ -> played = station }, {}, {}, {})
    }

    @Test fun switchChangesBetweenLightAndDarkAndIsRememberedAfterARestart() {
        val model = model()
        show(model)
        assertNull(model.state.value.dark)
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithText("Switch to dark mode").performScrollTo().performClick()
        assertEquals(true, model().state.value.dark)
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithText("Switch to light mode").performScrollTo().performClick()
        assertEquals(false, model().state.value.dark)
    }

    @Test fun theMenuOfAreasSharesTheHeaderWithASingleSettingsButton() {
        show(model())
        compose.onNodeWithTag("listSwitch").assertIsDisplayed()
        compose.onNodeWithTag("addStation").assertDoesNotExist()
        compose.onNodeWithTag("network").assertDoesNotExist()
        compose.onNodeWithTag("settings").performClick()
        for (entry in listOf("Playback", "Look", "About", "Add station by address", "Network profiles", "Switch to dark mode")) {
            compose.onNodeWithText(entry).assertExists()
        }
        compose.onNodeWithText("Deutsch").assertDoesNotExist()
        compose.onNodeWithTag("language").performScrollTo().performClick()
        for (entry in listOf("Deutsch", "English", "Русский")) compose.onNodeWithText(entry).assertExists()
    }

    @Test fun everyStationKeepsOneLabelInTheListDespiteItsRecommendationTile() {
        show(model())
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Hit Radio"))
        compose.onNodeWithText("Hit Radio").assertIsDisplayed()
        compose.onNodeWithText("3 stations").assertExists()
    }
}
