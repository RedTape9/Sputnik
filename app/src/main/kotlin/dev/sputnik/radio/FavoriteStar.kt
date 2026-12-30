package dev.sputnik.radio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val Gold = Color(0xFFFFB300)
private const val RAYS = 8
private const val SPARKLE_MS = 700

/** Favorite toggle. Saving a station fills the star with gold and lets it sparkle once. */
@Composable
internal fun FavoriteStar(saved: Boolean, description: String, onToggle: () -> Unit) {
    val sparkle = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(saved) }
    val calm = LocalCalm.current
    LaunchedEffect(saved) {
        if (saved && !shown && !calm) {
            sparkle.snapTo(0f)
            sparkle.animateTo(1f, tween(SPARKLE_MS))
        }
        shown = saved
    }
    val progress = sparkle.value
    IconButton(onClick = onToggle) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(40.dp)) {
                if (progress >= 1f) return@Canvas
                val reach = size.minDimension / 2
                repeat(RAYS) { ray ->
                    val angle = 2 * PI * ray / RAYS
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(
                        color = Gold.copy(alpha = 1f - progress),
                        start = center + direction * (reach * (0.55f + 0.3f * progress)),
                        end = center + direction * (reach * (0.7f + 0.3f * progress)),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            // The star swells while the rays fly out and settles back to its size.
            val pop = 1f + 0.35f * (1f - progress) * progress * 4f
            if (saved) Icon(Icons.Default.Star, description, Modifier.scale(pop), tint = Gold)
            else Icon(painterResource(R.drawable.star_outline), description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
