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
import org.robolectric.annotation.GraphicsMode

/** Real text measuring is needed here: the question is whether long Russian labels fit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val id = "9617a958-0601-11e8-ae97-52543be04c81"
    private val rocks = Station(id, "Radio ROCKS", "UA", "uk", listOf(Stream("https://a.example/high", "MP3", 320)))

    @Test fun theShareButtonMovesToItsOwnRowInsteadOfBreakingItsLabelIntoLetters() {
        LocalFavorites(context).save(listOf(rocks))
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(rocks), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        model.showCard(rocks)
        compose.onNodeWithText("Убрать из избранного").assertExists()
        val save = compose.onNodeWithTag("cardSave").performScrollTo().fetchSemanticsNode().boundsInRoot
        val share = compose.onNodeWithTag("cardShare").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertEquals("both labels take one line", save.height, share.height, 1f)
        assertTrue("share $share", share.width > share.height * 1.5f)
        assertTrue("save $save, share $share", share.top >= save.bottom || share.left >= save.right)
    }
}
