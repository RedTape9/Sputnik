package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.decode.SvgDecoder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage

private var loader: ImageLoader? = null

/** One loader for all logos; it also reads SVG, which many stations use. */
internal fun logoLoader(context: Context): ImageLoader =
    loader ?: ImageLoader.Builder(context.applicationContext).components { add(SvgDecoder.Factory()) }.build().also { loader = it }

@Composable
internal fun tintOf(station: Station): Tint = tintFor(station.name)

@Composable
internal fun tintFor(name: String): Tint = LocalTints.current.let { it[tint(name, it.size)] }

/** The station's logo, or its coloured monogram while the logo is missing or still loading. */
@Composable
internal fun StationAvatar(station: Station, size: Dp, shape: Shape, style: TextStyle = MaterialTheme.typography.titleMedium) {
    val colours = tintOf(station)
    val sources = remember(station.logo, station.homepage) { logoSources(station.logo, station.homepage) }
    var attempt by remember(sources) { mutableStateOf(0) }
    var loaded by remember(sources) { mutableStateOf(false) }
    val context = LocalContext.current
    Box(Modifier.size(size).clip(shape).background(if (loaded) Color.White else colours.container), Alignment.Center) {
        if (!loaded) Text(monogram(station.name), color = colours.content, style = style, maxLines = 1)
        sources.getOrNull(attempt)?.let { address ->
            AsyncImage(
                model = address, contentDescription = null, contentScale = ContentScale.Fit,
                imageLoader = logoLoader(context),
                modifier = Modifier.matchParentSize(),
                // A logo that cannot be loaded makes room for the next place to look.
                onSuccess = { loaded = true }, onError = { loaded = false; attempt++ },
            )
        }
    }
}
