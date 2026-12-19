package dev.sputnik.radio

/**
 * Keep only matching variants so that playback cannot silently use a different stream.
 * [troubled] are stations that failed on this device; they only drop out while "passed the last check" is asked for.
 */
fun selectStations(stations: List<Station>, filters: Filters, troubled: Set<String> = emptySet()): List<Station> =
    stations.mapNotNull { station ->
        if (!filters.accepts(station)) return@mapNotNull null
        if (filters.checkedOnly && (station.checkedAt == null || station.id in troubled)) return@mapNotNull null
        val matching = station.streams.filter(filters::accepts)
        if (matching.isEmpty()) null else station.copy(streams = matching)
    }

private fun Filters.accepts(station: Station): Boolean =
    matchesQuery(query, station.searchTexts()) &&
        countries.allows(listOf(station.country)) &&
        languages.allows(station.languages) &&
        tags.allows(station.tags)

private fun Station.searchTexts() = listOf(name, country, place, language) + tags

private fun Set<String>.allows(values: List<String>): Boolean =
    isEmpty() || values.any { value -> any { it.equals(value, ignoreCase = true) } }

private fun Filters.accepts(stream: Stream): Boolean {
    if (!codecs.allows(listOf(stream.codec))) return false
    if (hls != null && hls != stream.hls) return false
    val rate = stream.kbps ?: return includeUnknown || (minimum == null && maximum == null)
    return (minimum == null || rate >= minimum) && (maximum == null || rate <= maximum)
}
