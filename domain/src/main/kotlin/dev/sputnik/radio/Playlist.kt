package dev.sputnik.radio

sealed interface Playlist {
    data object Hls : Playlist
    data class Entries(val items: List<Entry>) : Playlist
}

data class Entry(val url: String, val title: String? = null)

private val plsField = Regex("""(file|title)(\d+)\s*=\s*(.*)""", RegexOption.IGNORE_CASE)
private val webUrl = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

/** Null unless the text is M3U, M3U8 or PLS; entry URLs are returned as written, unchecked. */
fun parsePlaylist(text: String): Playlist? {
    val lines = text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val first = lines.firstOrNull() ?: return null
    return when {
        lines.any { it.startsWith("#EXT-X-") } -> Playlist.Hls
        first.equals("[playlist]", ignoreCase = true) -> Playlist.Entries(plsEntries(lines))
        first.startsWith("#EXTM3U") || first.startsWith("#EXTINF") ||
            lines.filterNot { it.startsWith("#") }.run { isNotEmpty() && all(webUrl::matches) } ->
            Playlist.Entries(m3uEntries(lines))
        else -> null
    }
}

private fun m3uEntries(lines: List<String>): List<Entry> {
    var title: String? = null
    return lines.mapNotNull { line ->
        when {
            line.startsWith("#EXTINF") -> null.also { title = line.substringAfter(',', "").clean() }
            line.startsWith("#") -> null
            else -> Entry(line, title).also { title = null }
        }
    }
}

private fun plsEntries(lines: List<String>): List<Entry> {
    val fields = lines.mapNotNull(plsField::matchEntire).associate { match ->
        val (key, number, value) = match.destructured
        (key.lowercase() to number.toBigInteger()) to value.clean()
    }
    return fields.keys.filter { it.first == "file" }.sortedBy { it.second }.mapNotNull { (_, number) ->
        fields["file" to number]?.let { Entry(it, fields["title" to number]) }
    }
}

private fun String.clean() = trim().takeIf { it.isNotEmpty() }
