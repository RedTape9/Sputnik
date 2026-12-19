package dev.sputnik.radio

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val NO_BREAK_SPACE = '\u00A0'
private const val WORD_JOINER = "\u2060"

/**
 * Keeps each fact of a line such as "MP3 · 128 kbit/s · ≈ 57.6 MB/h" in one piece when the line has to wrap:
 * a break may fall between the facts, never inside "57.6 MB/h" or after its slash.
 */
internal fun String.unbroken(): String = split(" · ").joinToString(" · ") { fact ->
    fact.trim().replace(' ', NO_BREAK_SPACE).replace("/", "/$WORD_JOINER")
}

/**
 * The smallest size a one-line label may shrink to before it is cut short. Normally 9 sp; for listeners who
 * enlarged the system font the floor is held at a readable physical size instead of growing with the setting,
 * because a whole word in smaller type serves them better than half a word in large type.
 */
@Composable
internal fun shrinkFloor(): TextUnit {
    val physical = with(LocalDensity.current) { 10.dp.toSp() }
    return if (physical.value < 9f) physical else 9.sp
}
