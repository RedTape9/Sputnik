package dev.sputnik.radio

/** How the listener likes the lists to look. The defaults are the look of a fresh install. */
data class ViewOptions(
    val grid: Boolean = false,
    val compact: Boolean = false,
    /** Codec, bitrate and data use in every list row; off by default, the station card always has them. */
    val streamDetails: Boolean = false,
    val picksFirst: Boolean = false,
    val black: Boolean = false,
    val calm: Boolean = false,
    /** Colours taken from the wallpaper where the system offers them; Sputnik's own colours otherwise. */
    val wallpaper: Boolean = false,
)

/** Stations laid out as rows of tiles; the last row may be shorter. */
fun <T> tileRows(items: List<T>, columns: Int): List<List<T>> = items.chunked(columns.coerceAtLeast(1))
