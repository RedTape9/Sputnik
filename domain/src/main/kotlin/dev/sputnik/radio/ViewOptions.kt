package dev.sputnik.radio

/** How the listener likes the lists to look. The defaults are the look of a fresh install. */
data class ViewOptions(
    val grid: Boolean = false,
    val compact: Boolean = false,
    val streamDetails: Boolean = true,
    val picksFirst: Boolean = false,
    val black: Boolean = false,
    val calm: Boolean = false,
)

/** Stations laid out as rows of tiles; the last row may be shorter. */
fun <T> tileRows(items: List<T>, columns: Int): List<List<T>> = items.chunked(columns.coerceAtLeast(1))
