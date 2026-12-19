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
import androidx.media3.common.util.UnstableApi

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
