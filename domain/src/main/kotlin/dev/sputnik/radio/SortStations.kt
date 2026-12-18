package dev.sputnik.radio

enum class Sort { RELEVANCE, NAME, POPULARITY, BITRATE, CHECKED }

/** Stable ordering. Stations without the sorted value keep their order at the end. */
fun sortStations(stations: List<Station>, sort: Sort): List<Station> = when (sort) {
    Sort.RELEVANCE -> stations
    Sort.NAME -> stations.sortedBy { it.name.searchKey() }
    Sort.POPULARITY -> stations.highestFirst { it.popularity }
    Sort.BITRATE -> stations.highestFirst { it.bestKbps }
    Sort.CHECKED -> stations.highestFirst { it.checkedAt }
}

private fun <T : Comparable<T>> List<Station>.highestFirst(value: (Station) -> T?): List<Station> =
    sortedWith(compareBy<Station> { value(it) == null }.thenByDescending { value(it) })
