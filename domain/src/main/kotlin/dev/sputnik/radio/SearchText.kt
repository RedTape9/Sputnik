package dev.sputnik.radio

import java.text.Normalizer

private val accents = Regex("\\p{Mn}+")
private val spaces = Regex("\\s+")

private val latin = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z",
    'и' to "i", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
    'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh",
    'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
)

/** Lower case without accents or repeated spaces, so «Ёлка» equals «елка» and «Köln» equals «koln». */
internal fun String.searchKey(): String =
    Normalizer.normalize(trim().lowercase(), Normalizer.Form.NFD)
        .replace(accents, "").replace(spaces, " ")

/** Latin spelling of a search key, so «маяк» and «mayak» compare equal. */
internal fun String.latinized(): String =
    buildString { this@latinized.forEach { append(latin[it] ?: it) } }

/** True when every word of the query occurs in one of the texts, in either alphabet. */
internal fun matchesQuery(query: String, texts: List<String>): Boolean {
    val words = query.searchKey().split(' ').filter(String::isNotEmpty)
    if (words.isEmpty()) return true
    val haystack = texts.joinToString("\n") { it.searchKey() }
    val latinHaystack = haystack.latinized()
    return words.all { it in haystack || it.latinized() in latinHaystack }
}
