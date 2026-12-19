package dev.sputnik.radio

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class StationCardTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val id = "9617a958-0601-11e8-ae97-52543be04c81"
    private val jazz = Station(
        id, "Jazz One", "DE", "de,en", listOf(Stream("https://a.example/high", "MP3", 192), Stream("https://a.example/low", "AAC", 64)),
        tags = listOf("jazz", "bebop"), place = "Bavaria", checkedAt = 1_766_000_000_000, homepage = "https://jazz.example/",
    )
    private val plain = Station("b", "Plain", "", "", listOf(Stream("https://b.example/live", "", null)))

    private fun model(lookup: StationLookup = StationLookup { null }, vararg home: Station) = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), home.toList(), Dispatchers.Unconfined, lookup = lookup,
    )

    @Test fun theCardShowsWhatIsKnownAndLeavesOutWhatIsNot() {
        val model = model(home = arrayOf(jazz, plain))
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        model.showCard(jazz)
        compose.onNodeWithTag("cardName").assertTextEquals("Jazz One")
        for (text in listOf("Country: DE, Bavaria", "Broadcast language: de, en", "Genre: jazz, bebop", "https://jazz.example/"))
            compose.onNodeWithText(text).assertExists()
        compose.onNodeWithText("Last checked", substring = true).assertExists()
        compose.onAllNodesWithTag("cardStream").assertCountEquals(2)
        model.showCard(plain)
        compose.onNodeWithText("Country", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Last checked", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("cardWebsite").assertDoesNotExist()
    }

    @Test fun theCardOfTheStationOnTheAirOffersNoSecondButtonToStartIt() {
        val model = model(home = arrayOf(jazz, plain))
        val playing = Playback(stationId = jazz.id, title = jazz.name, station = jazz, stream = jazz.streams.first(), active = true)
        compose.setContent { RadioScreen(model, playing, { _, _ -> }, {}, {}, {}) }
        model.showCard(jazz)
        compose.onNodeWithTag("cardPlay").assertDoesNotExist()
        compose.onNodeWithTag("cardClose").performClick()
        compose.runOnIdle { assertNull(model.state.value.card) }
        model.showCard(plain)
        compose.onNodeWithTag("cardPlay").assertExists()
    }

    @Test fun theCardSavesSharesAndPlays() {
        val model = model(home = arrayOf(jazz))
        var played: Station? = null
        compose.setContent { RadioScreen(model, Playback(), { station, _ -> played = station }, {}, {}, {}) }
        model.showCard(jazz.copy(streams = jazz.streams.take(1)))
        compose.onNodeWithTag("cardSave").performScrollTo().performClick()
        assertEquals(listOf(jazz), LocalFavorites(context).load())
        compose.onNodeWithTag("cardShare").performScrollTo().performClick()
        val sent = shadowOf(context as Application).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertTrue(sent.getStringExtra(Intent.EXTRA_TEXT)!!.endsWith("/history/$id"))
        compose.onNodeWithTag("cardPlay").performClick()
        compose.runOnIdle {
            assertEquals(id, played?.id)
            assertNull(model.state.value.card)
        }
    }

    @Test fun aLongPressOnAStationOpensItsCard() {
        val model = model(home = arrayOf(jazz))
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("stations").performScrollToNode(hasText("Jazz One"))
        compose.onNodeWithText("Jazz One").performTouchInput { longClick() }
        compose.onNodeWithTag("cardName").assertExists()
    }

    @Test fun aSharedLinkOpensTheCardFromTheDirectory() {
        val asked = mutableListOf<String>()
        val model = model(StationLookup { asked += it; jazz })
        model.openShared("Listen to this\nhttps://www.radio-browser.info/history/$id")
        assertEquals(jazz, model.state.value.card)
        assertEquals(listOf(id), asked)
    }

    @Test fun aKnownStationOpensWithoutAskingTheDirectory() {
        val model = model(StationLookup { error("not needed") }, jazz)
        model.openShared("https://www.radio-browser.info/history/$id")
        assertEquals(jazz, model.state.value.card)
    }

    @Test fun aForeignLinkAnUnknownStationAndAnOutageAreReportedInsteadOfOpeningAnything() {
        val unknown = model(StationLookup { null })
        unknown.openShared("https://www.radio-browser.info/history/$id")
        assertTrue(unknown.state.value.sharedMissing)
        val failing = model(StationLookup { throw java.io.IOException("offline") })
        failing.openShared("https://www.radio-browser.info/history/$id")
        assertTrue(failing.state.value.sharedMissing)
        val foreign = model(StationLookup { error("must not be asked") })
        foreign.openShared("https://example.org/anything")
        assertTrue(foreign.state.value.sharedMissing)
        assertNull(foreign.state.value.card)
        foreign.closeCard()
        assertFalse(foreign.state.value.sharedMissing)
    }
}
