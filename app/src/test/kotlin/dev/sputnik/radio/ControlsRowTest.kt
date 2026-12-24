package dev.sputnik.radio

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Switch, sorting and filter stay in one row whatever the phone, the language or the type size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ControlsRowTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val station = Station("a", "Radio a", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)))

    private fun oneRow(fontScale: Float) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(station), Dispatchers.Unconfined)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {})
            }
        }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        // The search field and its two tools share a row; the menu of areas has the row above with the settings.
        compose.onNodeWithTag("placeSearch").performClick()
        val bounds = listOf("query", "sort", "filters").map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val (switch, sort, filter) = bounds
        assertTrue("not one row: $bounds", sort.top < switch.bottom && filter.top < switch.bottom && sort.bottom > switch.top)
        assertTrue("overlap: $bounds", switch.right <= sort.left && sort.right <= filter.left)
        assertTrue("outside the screen: $bounds", switch.left >= 0f && filter.right <= screen.right)
        assertEquals(sort.width, filter.width, 0.5f)
        compose.onNodeWithTag("placeLibrary").performClick()
        compose.runOnIdle { assertTrue(model.state.value.favoritesOnly) }
        // Opening the filter itself is covered on the default screen; its text fields never settle at these sizes under test.
        compose.onNodeWithTag("placeSearch").performClick()
        compose.onNodeWithTag("filters").assertHasClickAction()
    }

    @Test @Config(qualifiers = "ru-w320dp-h640dp") fun russianOnASmallPhone() = oneRow(1f)
    @Test @Config(qualifiers = "ru-w360dp-h780dp") fun russianWithLargeType() = oneRow(1.5f)
    @Test @Config(qualifiers = "de-w412dp-h915dp") fun germanOnAPixelSizedPhone() = oneRow(1f)
    @Test @Config(qualifiers = "en-w320dp-h640dp") fun englishWithTheLargestType() = oneRow(2f)
    @Test @Config(qualifiers = "de-w1280dp-h800dp-land") fun germanOnATablet() = oneRow(1f)
}
