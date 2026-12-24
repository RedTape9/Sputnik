package dev.sputnik.radio

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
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
class WarningTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val hamburg = District("02000", "Hamburg")
    private val storm = OfficialWarning("dwd.storm", mapOf("de" to "Sturm", "en" to "Storm"), Severity.SEVERE, "DWD")
    private val breeze = OfficialWarning("dwd.breeze", mapOf("de" to "Wind", "en" to "Wind"), Severity.MINOR, "DWD")
    private val smoke = OfficialWarning("mow.smoke", mapOf("de" to "Rauch", "en" to "Smoke"), Severity.MINOR, "MOWAS")
    private var answer: () -> List<OfficialWarning> = { listOf(storm, breeze) }
    private val asked = mutableListOf<String>()
    private val told = mutableListOf<String>()
    private var now = 1_000_000L
    private val source = object : WarningSource {
        override fun current(district: District): List<OfficialWarning> { asked += district.name; return answer() }
        override fun text(id: String, language: String) = WarningText("Storm", "Stay inside ($language).", "Close windows.", "Weather service")
    }
    private val notes = RememberedWarnings()
    private fun watch() = WarningWatch(source, notes, { told += it.id }, Dispatchers.Unconfined) { now }

    @Before fun answersArriveAtOnce() { warningLoading = Dispatchers.Unconfined }
    @After fun restore() { warningLoading = Dispatchers.IO; WarningWatch.forget(); warningSource = { FederalWarnings() } }

    @Test fun withoutADistrictNobodyIsAsked() {
        repeat(3) { watch().due(); now += 3_600_000 }
        assertTrue(asked.isEmpty())
    }

    @Test fun theChosenDistrictIsAskedAtOnceAndThenEveryFiveMinutes() {
        val watch = watch()
        watch.choose(hamburg)
        assertEquals(listOf("Hamburg"), asked)
        assertEquals(listOf(storm, breeze), watch.state.value.warnings)
        now += 299_000; watch.due()
        assertEquals(1, asked.size)
        now += 1_000; watch.due()
        assertEquals(2, asked.size)
    }

    @Test fun aClockSetBackDoesNotSilenceTheWarnings() {
        val watch = watch()
        watch.choose(hamburg)
        now -= 3_600_000; watch.due()
        assertEquals(2, asked.size)
    }

    @Test fun aPressingWarningIsAnnouncedOnceEvenAfterARestart() {
        watch().choose(hamburg)
        assertEquals("the mild one is only listed", listOf("dwd.storm"), told)
        answer = { listOf(storm, smoke) }
        watch().due()
        assertEquals(listOf("dwd.storm", "mow.smoke"), told)
        now += 300_000; answer = { emptyList() }; watch().due()
        now += 300_000; answer = { listOf(storm) }; watch().due()
        assertEquals("a warning that comes back is news again", 3, told.size)
    }

    @Test fun silenceOfThePortalKeepsTheWarningsAndSaysThatTheyMayBeOld() {
        val watch = watch()
        watch.choose(hamburg)
        val at = now
        now += 300_000; answer = { throw IOException("offline") }; watch.due()
        assertTrue(watch.state.value.failed)
        assertEquals(at, watch.state.value.checkedAt)
        assertEquals(2, watch.state.value.warnings.size)
        now += 60_000; answer = { emptyList() }; watch.due()
        assertFalse("after a failure it asks again sooner", watch.state.value.failed)
        assertTrue(watch.state.value.warnings.isEmpty())
    }

    @Test fun switchingOffForgetsEverythingAndAsksNoMore() {
        val watch = watch()
        watch.choose(hamburg)
        watch.choose(null)
        now += 3_600_000; watch.due()
        assertEquals(1, asked.size)
        assertEquals(WarningState(), watch.state.value)
        assertNull(notes.district)
    }

    @Test fun theDistrictIsKeptOnTheDevice() {
        LocalWarnings(context).apply { district = hamburg; announced = setOf("a") }
        assertEquals(hamburg, LocalWarnings(context).district)
        assertEquals(setOf("a"), LocalWarnings(context).announced)
        LocalWarnings(context).district = null
        assertNull(LocalWarnings(context).district)
    }

    @Test fun theNotificationNamesTheWarningAndOpensTheList() {
        announceWarning(context, storm)
        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = shadowOf(manager).allNotifications.single()
        assertEquals("Official warning", shadowOf(shown).contentTitle)
        assertEquals("Storm", shadowOf(shown).contentText)
        assertEquals(OPEN_WARNINGS, shadowOf(shown.contentIntent).savedIntent.action)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel("warnings").importance)
    }

    private var state by mutableStateOf(WarningState())
    private var chosen: District? = hamburg
    private fun show(start: WarningState, tapped: Boolean = false) {
        state = start
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), emptyList(), Dispatchers.Unconfined)
        compose.setContent {
            RadioScreen(
                model, Playback(), { _, _ -> }, {}, {}, {}, warnings = state, chooseDistrict = { chosen = it; state = WarningState(it) },
                warningText = source::text, showWarnings = tapped,
            )
        }
    }

    @Test fun theDistrictIsFoundByNameAndChosen() {
        show(WarningState())
        compose.onNodeWithTag("warningBanner").assertDoesNotExist()
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("officialWarnings").performScrollTo().performClick()
        compose.onNodeWithText("Your location is not used", substring = true).assertExists()
        compose.onNodeWithTag("districtQuery").performTextInput("hamb")
        compose.onNodeWithTag("district-02000").assertTextEquals("Hamburg").performClick()
        assertEquals(hamburg, chosen)
        compose.onNodeWithTag("warningDistrict").assertTextEquals("Hamburg")
        compose.onNodeWithTag("warningStanding").assertTextContains("Asking", substring = true)
        compose.onNodeWithTag("warningsRefused").assertDoesNotExist()
        compose.onNodeWithTag("warningsOff").performClick()
        assertNull(chosen)
        compose.onNodeWithTag("warnings").assertDoesNotExist()
    }

    @Test fun theBannerNamesTheGravestWarningAndLeadsToItsText() {
        show(WarningState(hamburg, listOf(storm, breeze), now))
        compose.onNodeWithTag("warningBanner").assertTextContains("Storm").assertTextContains("Hamburg, 1 more warning").performClick()
        compose.onNodeWithText("Stay inside (en).").assertDoesNotExist()
        compose.onNodeWithTag("warnings").performScrollToNode(hasTestTag("warning-dwd.storm"))
        compose.onNodeWithTag("warning-dwd.storm").performClick()
        compose.onNodeWithText("Stay inside (en).").assertExists()
        compose.onNodeWithText("Close windows.").assertExists()
        compose.onNodeWithTag("warnings").performScrollToNode(hasText("does not replace the NINA app", substring = true))
    }

    @Test fun aTapOnTheNotificationOpensTheList() {
        show(WarningState(hamburg, listOf(storm), now), tapped = true)
        compose.onNodeWithTag("warningDistrict").assertExists()
        assertNotNull(Intent(OPEN_WARNINGS))
    }

    @Test fun anUnreachablePortalIsNeverShownAsNoWarnings() {
        show(WarningState(hamburg, failed = true), tapped = true)
        compose.onNodeWithTag("warningStanding").assertTextContains("unknown", substring = true)
        state = WarningState(hamburg, checkedAt = now)
        compose.onNodeWithTag("warningStanding").assertTextContains("No warnings for this district", substring = true)
        state = WarningState(hamburg, checkedAt = now, failed = true)
        compose.onNodeWithTag("warningStanding").assertTextContains("may be out of date", substring = true)
    }
}
