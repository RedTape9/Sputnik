package dev.sputnik.radio

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class Track(val artist: String?, val title: String) {
    val label: String get() = if (artist == null) title else "$artist — $title"
}

private val whitespace = Regex("\\s+")
private val nonLetters = Regex("[^\\p{L}]+")
private val separator = Regex(" [-–—] ")
private val streamTitle = Regex("StreamTitle='(.*?)(?:';|'$)", RegexOption.DOT_MATCHES_ALL)
private val placeholders = setOf("unknown", "n/a")
private val windows1251: Charset = Charset.forName("windows-1251")

fun parseTrack(raw: String?): Track? {
    val text = raw.orEmpty().replace(whitespace, " ").trim(' ', '-', '–', '—')
    if (text.none(Char::isLetterOrDigit) || text.lowercase() in placeholders) return null
    val parts = text.split(separator, limit = 2)
    return if (parts.size == 2) Track(parts[0].trim(), parts[1].trim()) else Track(null, text)
}

fun extractStreamTitle(metadata: String): String? = streamTitle.find(metadata)?.groupValues?.get(1)

/** ICY metadata declares no charset: valid UTF-8 wins, then windows-1251 when it reads as Cyrillic, then ISO-8859-1. */
fun decodeIcyTitle(bytes: ByteArray): String = utf8(bytes) ?: repairCyrillic(String(bytes, Charsets.ISO_8859_1))

/** Restores Cyrillic that was read as ISO-8859-1; words mixing Latin and Cyrillic letters mark genuine Latin-1 text. */
fun repairCyrillic(text: String): String {
    if (text.all { it.code < 0x80 } || text.any { it.code > 0xFF }) return text
    val bytes = text.toByteArray(Charsets.ISO_8859_1)
    utf8(bytes)?.takeIf { it.any(::isCyrillic) }?.let { return it }
    val repaired = String(bytes, windows1251)
    val words = repaired.split(nonLetters)
    val plausible = '\uFFFD' !in repaired && repaired.count(::isCyrillic) >= 2 &&
        words.none { word -> word.any(::isCyrillic) && word.any { it in 'A'..'Z' || it in 'a'..'z' } }
    return if (plausible) repaired else text
}

private fun isCyrillic(char: Char) = char in '\u0400'..'\u04FF'

private fun utf8(bytes: ByteArray): String? = runCatching {
    Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
}.getOrNull()
