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
class CastTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val mp3 = Stream("https://a.example/live.mp3", "MP3", 128)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(mp3), logo = "https://a.example/logo.png")
    private val playing = Playback(stationId = "a", title = "Jazz One", station = jazz, stream = mp3, active = true)

    private fun show(playback: Playback) {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz), Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}) }
        compose.onNodeWithTag("expandPlayer").performClick()
    }

    @Test fun aReceiverIsToldTheTypeNameAndPictureOfTheStation() {
        val item = jazz.mediaItem(mp3)
        assertEquals("audio/mpeg", item.localConfiguration?.mimeType)
        assertEquals("Jazz One", item.mediaMetadata.title.toString())
        assertEquals("https://a.example/logo.png", item.mediaMetadata.artworkUri.toString())
        val hls = Stream("https://a.example/live.m3u8", "AAC", 96, hls = true)
        assertEquals("application/x-mpegURL", jazz.copy(logo = "").mediaItem(hls).localConfiguration?.mimeType)
        assertNull(jazz.copy(logo = "").mediaItem(hls).mediaMetadata.artworkUri)
    }

    @Test fun aStationIsDescribedToTheTvAsALiveBroadcastWithItsNameAndPicture() {
        val sent = RadioCastConverter().toMediaQueueItem(jazz.mediaItem(mp3)).media!!
        assertEquals(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_LIVE, sent.streamType)
        assertEquals("https://a.example/live.mp3", sent.contentUrl)
        assertEquals("audio/mpeg", sent.contentType)
        assertEquals("Jazz One", sent.metadata!!.getString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE))
        assertEquals("https://a.example/logo.png", sent.metadata!!.images.single().url.toString())
        val aac = Stream("https://a.example/live.aacp", "AAC+", 96)
        assertEquals("audio/aac", RadioCastConverter().toMediaQueueItem(jazz.mediaItem(aac)).media!!.contentType)
    }

    @Test fun whatTheTvReportsBackIsRecognisedAsTheSameStation() {
        val converter = RadioCastConverter()
        val back = converter.toMediaItem(converter.toMediaQueueItem(jazz.mediaItem(mp3)))
        assertEquals("a", back.mediaId)
        assertEquals("https://a.example/live.mp3", back.localConfiguration?.uri.toString())
    }

    @Test fun stationsGoToGooglesStandardReceiver() {
        assertEquals("CC1AD845", RadioCastOptions().getCastOptions(context).receiverApplicationId)
        val declared = context.packageManager.getApplicationInfo(context.packageName, android.content.pm.PackageManager.GET_META_DATA)
            .metaData.getString("com.google.android.gms.cast.framework.OPTIONS_PROVIDER_CLASS_NAME")
        assertEquals(RadioCastOptions::class.java.name, declared)
    }

    @Test fun thePlayerNamesTheDeviceThatIsPlaying() {
        show(playing.copy(castDevice = "Living room TV"))
        compose.onNodeWithTag("castDevice").assertTextEquals("Playing on Living room TV")
    }

    @Test fun onThePhoneItselfNoDeviceIsNamed() {
        show(playing)
        compose.onNodeWithTag("castDevice").assertDoesNotExist()
    }

    @Test fun whereNoCastSessionExistsThePlayerStillWorksAndNamesNoDevice() {
        assertNull(CastSupport.deviceName(context))
        show(playing)
        compose.onNodeWithTag("playerFavorite").assertExists()
        compose.onNodeWithTag("castDevice").assertDoesNotExist()
    }
}
