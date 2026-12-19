package dev.sputnik.radio

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Sputnik's motion says one thing: a station is on the air. The rings of the app's own mark travel outward
 * from the station while sound really plays and rest while it connects, pauses or fails. Everything else
 * that moves only explains a change: a new song arriving, play turning into pause, the player opening.
 * A listener who asked for less motion gets none of it; every state is then shown by an instant cut.
 */

/** Arrivals slow down into place; nothing bounces. */
internal val Arrive = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

internal const val FEEDBACK_MS = 150
internal const val CHANGE_MS = 220
internal const val OPEN_MS = 340
internal const val CLOSE_MS = 180
private const val BROADCAST_MS = 2800
private const val FADE_IN_SHARE = 0.12f

/** One ring of the signal: its size relative to the station it leaves, and how visible it still is. */
internal data class Ring(val scale: Float, val alpha: Float)

/**
 * Where ring [index] of [count] is at [phase] (0..1) of one broadcast cycle. Rings leave evenly spaced,
 * slow down as they travel to [reach] times the size of their source, and fade out before they get there.
 */
internal fun ringAt(phase: Float, index: Int, count: Int, reach: Float): Ring {
    val travelled = ((phase + index.toFloat() / count) % 1f + 1f) % 1f
    val eased = 1f - (1f - travelled) * (1f - travelled)
    val appearing = (travelled / FADE_IN_SHARE).coerceAtMost(1f)
    return Ring(1f + (reach - 1f) * eased, appearing * (1f - travelled))
}

/**
 * Signal rings around a round station picture while [live] is true. They are drawn outside the picture and
 * never resize or move it; only the drawing is repeated, nothing is laid out or recomposed per frame.
 */
@Composable
internal fun Modifier.onAir(live: Boolean, color: Color, reach: Float = 1.3f, rings: Int = 3, stroke: Dp = 1.5.dp): Modifier {
    if (LocalCalm.current) return this
    val strength by animateFloatAsState(if (live) 1f else 0f, tween(if (live) 500 else 220), label = "on air")
    if (strength == 0f) return this
    val phase = rememberInfiniteTransition(label = "broadcast")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(BROADCAST_MS, easing = LinearEasing)), label = "phase")
    return drawBehind {
        val radius = size.minDimension / 2
        val now = phase.value
        repeat(rings) { index ->
            val ring = ringAt(now, index, rings, reach)
            drawCircle(color.copy(alpha = 0.6f * ring.alpha * strength), radius * ring.scale, style = Stroke(stroke.toPx()))
        }
    }
}

/** A control changing its meaning, such as play becoming pause: the old sign shrinks away as the new one grows in. */
internal fun signSwap(calm: Boolean): ContentTransform =
    if (calm) EnterTransition.None togetherWith ExitTransition.None
    else (scaleIn(tween(FEEDBACK_MS, easing = Arrive), initialScale = 0.6f) + fadeIn(tween(FEEDBACK_MS))) togetherWith
        (scaleOut(tween(FEEDBACK_MS / 2), targetScale = 0.6f) + fadeOut(tween(FEEDBACK_MS / 2)))

/** A new line of text replacing the last one, such as the next song: it comes up from below as the old one leaves upward. */
internal fun lineChange(calm: Boolean): ContentTransform =
    if (calm) EnterTransition.None togetherWith ExitTransition.None
    else ContentTransform(
        targetContentEnter = slideInVertically(tween(CHANGE_MS, easing = Arrive)) { it / 2 } + fadeIn(tween(CHANGE_MS)),
        initialContentExit = slideOutVertically(tween(CHANGE_MS / 2)) { -it / 2 } + fadeOut(tween(CHANGE_MS / 2)),
        sizeTransform = SizeTransform(clip = false),
    )
