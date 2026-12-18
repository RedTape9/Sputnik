package dev.sputnik.radio

private val separators = Regex("[^\\p{L}\\p{N}]+")

/** Two characters that stand in for a station without a logo: initials of two words, or the start of one. */
fun monogram(name: String): String {
    val words = name.split(separators).filter(String::isNotEmpty)
    val named = words.filter { it.first().isLetter() }
    val mark = when {
        named.size >= 2 -> "${named[0].first()}${named[1].first()}"
        words.isEmpty() -> "?"
        words.first().length > 2 && words.first().last().isDigit() -> "${words.first().first()}${words.first().last()}"
        else -> words.first().take(2)
    }
    return mark.uppercase()
}

/** Stable palette slot for a station, so its placeholder keeps one colour everywhere. */
fun tint(name: String, colours: Int): Int = Math.floorMod(name.searchKey().hashCode(), colours)
