package dev.sputnik.radio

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

@Composable
internal fun tintOf(station: Station): Tint = LocalTints.current.let { it[tint(station.name, it.size)] }

/** The station's logo, or its coloured monogram while the logo is missing or still loading. */
@Composable
internal fun StationAvatar(station: Station, size: Dp, shape: Shape, style: TextStyle = MaterialTheme.typography.titleMedium) {
    val colours = tintOf(station)
    var loaded by remember(station.logo) { mutableStateOf(false) }
    Box(Modifier.size(size).clip(shape).background(if (loaded) Color.White else colours.container), Alignment.Center) {
        if (!loaded) Text(monogram(station.name), color = colours.content, style = style, maxLines = 1)
        if (station.logo.isNotEmpty()) {
            AsyncImage(
                model = station.logo, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize(),
                onSuccess = { loaded = true }, onError = { loaded = false },
            )
        }
    }
}
