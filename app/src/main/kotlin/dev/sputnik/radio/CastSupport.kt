package dev.sputnik.radio

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.media3.cast.Cast
import androidx.media3.cast.MediaRouteButton
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.common.images.WebImage

/** Playing on a TV or speaker through Google Cast. Everything here gives way quietly on phones without Google Play services. */
@OptIn(UnstableApi::class)
internal object CastSupport {
    fun ready(context: Context): Boolean = runCatching {
        val cast = Cast.getSingletonInstance(context.applicationContext)
        if (cast.needsInitialization()) cast.initialize()
        cast.castContextLoadFailure == null
    }.getOrDefault(false)

    fun deviceName(context: Context): String? = runCatching {
        Cast.getSingletonInstance(context.applicationContext).currentCastSession?.castDevice?.friendlyName
    }.getOrNull()
}

/** The familiar cast button: it lists the TVs and speakers in the same Wi-Fi and moves playback there and back. */
@OptIn(UnstableApi::class)
@Composable
internal fun CastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ready = remember(context) { CastSupport.ready(context) }
    if (ready) MediaRouteButton(modifier.testTag("cast"))
}

/**
 * Stations are sent to Google's own standard receiver, the one made for plain audio and video addresses.
 * It needs no account or registration, and it answers the play and pause keys of the TV's remote.
 */
class RadioCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setResumeSavedSession(false)
        .setEnableReconnectionService(false)
        .setStopReceiverApplicationWhenEndingSession(true)
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * How a station is described to a TV or speaker: as a live broadcast that has no end and no length,
 * with its name and picture. A receiver told otherwise waits for the end of a file that never comes.
 */
@OptIn(UnstableApi::class)
internal class RadioCastConverter(private val fallback: MediaItemConverter = DefaultMediaItemConverter()) : MediaItemConverter {
    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem = fallback.toMediaItem(mediaQueueItem)

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val local = mediaItem.localConfiguration ?: return fallback.toMediaQueueItem(mediaItem)
        val described = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            mediaItem.mediaMetadata.title?.let { putString(MediaMetadata.KEY_TITLE, it.toString()) }
            mediaItem.mediaMetadata.artworkUri?.let { addImage(WebImage(it)) }
        }
        val address = local.uri.toString()
        val info = MediaInfo.Builder(address)
            .setContentUrl(address)
            .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
            .setContentType(local.mimeType ?: "audio/mpeg")
            .setMetadata(described)
            // The phone reads its own description of the station back from here.
            .setCustomData(fallback.toMediaQueueItem(mediaItem).media?.customData)
            .build()
        return MediaQueueItem.Builder(info).build()
    }
}
