package dev.sputnik.radio

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.DataSource
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class PlainStreamsTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val secure = Station("1", "Secure FM", "DE", "de", listOf(Stream("https://one.example/live", "MP3", 128)))
    private val plain = Station("2", "Plain FM", "DE", "de", listOf(Stream("http://two.example:8000/live", "MP3", 128)))
    private val both = Station(
        "3", "Both FM", "DE", "de",
        listOf(Stream("https://three.example/live", "MP3", 128), Stream("http://three.example/live", "MP3", 64)),
    )

    private fun model(policy: StreamPolicy) = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), listOf(secure, plain, both), Dispatchers.Unconfined, policy = policy,
    )

    @Test fun plainStreamsAreAllowedUntilTheListenerSwitchesThemOffAndTheChoiceIsKept() {
        assertTrue(ListeningPreferences(context).plain)
        ListeningPreferences(context).plain = false
        assertFalse(ListeningPreferences(context).plain)
    }

    @Test fun theSwitchSitsUnderSecurityInTheSettingsAndSaysWhatItDoes() {
        val policy = RememberedPolicy(plain = true)
        val model = model(policy)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithText("Security").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("security").performScrollTo().performClick()
        compose.onNodeWithTag("plainStreams").assertIsOn()
        compose.onNodeWithText("public Wi-Fi", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("plainStreams").performClick()
        compose.onNodeWithTag("plainStreams").assertIsOff()
        compose.onNodeWithTag("plainStreamsState").assertTextContains("Off", substring = true)
        assertFalse(policy.plain)
        assertFalse(model.state.value.plainStreams)
    }

    @Test fun switchingPlainStreamsOffTakesThemOutOfTheListAtOnce() {
        val model = model(RememberedPolicy(plain = true))
        assertEquals(listOf("1", "2", "3"), model.state.value.stations.map { it.id })
        model.allowPlainStreams(false)
        assertEquals(listOf("1", "3"), model.state.value.stations.map { it.id })
        assertEquals(listOf("https://three.example/live"), model.state.value.stations.last().streams.map { it.url })
    }

    @Test fun aListenerWhoKeepsPlainStreamsOffNeverSeesThemAfterARestart() {
        assertEquals(listOf("1", "3"), model(RememberedPolicy(plain = false)).state.value.stations.map { it.id })
    }

    @Test fun anImportedListKeepsItsPlainAddressesOnlyWhileTheyAreAllowed() {
        val list = "#EXTM3U\n#EXTINF:-1,Plain\nhttp://plain.example/live\n"
        assertEquals(1, model(RememberedPolicy(plain = true)).preview(list)!!.stations.size)
        assertEquals(1, model(RememberedPolicy(plain = false)).preview(list)!!.rejected)
    }

    @Test fun thePlayerRefusesAPlainAddressBeforeAnyByteTravelsWhileTheSwitchIsOff() {
        var allowed = false
        val door: DataSource.Factory = guardedHttp(NoListener) { allowed }
        val refused = runCatching { door.createDataSource().open(DataSpec(Uri.parse("http://127.0.0.1:9/live"))) }.exceptionOrNull()
        assertTrue(refused.toString(), refused is PlainStreamRefused)
        allowed = true
        val tried = runCatching { door.createDataSource().open(DataSpec(Uri.parse("http://127.0.0.1:9/live"))) }.exceptionOrNull()
        assertTrue(tried.toString(), tried is IOException && tried !is PlainStreamRefused)
    }

    @Test fun aRefusedPlainStreamIsExplainedInsteadOfBeingRetried() {
        val error = PlaybackException("refused", PlainStreamRefused(), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        assertEquals(Failure.PLAIN_OFF, classify(error.toSignal(online = true)))
    }

    @Test fun theStationCardSaysWhichStreamIsNotEncrypted() {
        val model = model(RememberedPolicy(plain = true))
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}) }
        model.showCard(both)
        compose.onAllNodesWithTag("cardStream")[0].assertTextEquals("MP3 · 128 kbit/s · ≈ 57.6 MB/h".unbroken())
        compose.onAllNodesWithTag("cardStream")[1].assertTextContains("not encrypted".unbroken(), substring = true)
    }
}

private object NoListener : TransferListener {
    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) = Unit
    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
}
