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

/**
 * Where to look for a station's picture, best first: the logo the directory names,
 * then the large icon most websites keep for phones. Only secure addresses are asked.
 */
fun logoSources(logo: String, homepage: String): List<String> {
    val site = Regex("^https://[^/?#]+", RegexOption.IGNORE_CASE).find(homepage.trim())?.value
    return listOfNotNull(logo.trim().takeIf { it.isNotEmpty() }, site?.let { "$it/apple-touch-icon.png" }).distinct()
}
