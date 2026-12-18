package dev.sputnik.radio

import java.text.Normalizer

/** Keep only matching variants so that playback cannot silently use a different stream. */
fun selectStations(stations: List<Station>, filters: Filters): List<Station> {
    val term = filters.query.searchKey()
    return stations.mapNotNull { station ->
        if (term !in station.name.searchKey()) return@mapNotNull null
        if (filters.language != null && station.language.split(',').none {
                it.trim().equals(filters.language, ignoreCase = true)
            }
        ) return@mapNotNull null

        val matching = station.streams.filter { filters.accepts(it) }
        if (matching.isEmpty()) null else station.copy(streams = matching)
    }
}

private fun Filters.accepts(stream: Stream): Boolean {
    if (codec != null && !codec.equals(stream.codec, ignoreCase = true)) return false
    val rate = stream.kbps ?: return includeUnknown || (minimum == null && maximum == null)
    return (minimum == null || rate >= minimum) && (maximum == null || rate <= maximum)
}

private val accents = Regex("\\p{Mn}+")
private val spaces = Regex("\\s+")

private fun String.searchKey(): String =
    Normalizer.normalize(trim().lowercase(), Normalizer.Form.NFD)
        .replace(accents, "").replace(spaces, " ")
