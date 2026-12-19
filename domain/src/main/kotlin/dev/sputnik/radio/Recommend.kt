package dev.sputnik.radio

private const val GENRE_WEIGHT = 3

/** "Others like this": stations ordered by audience. Entries without audience data are not guessed in. */
fun mostListened(stations: List<Station>, limit: Int): List<Station> =
    stations.filter { it.popularity != null }.sortedByDescending { it.popularity }.take(limit)

/**
 * "You might like this": stations resembling the listener's favorites. Shared genres count most, weighted by
 * how often a genre was saved; a shared language or country counts a little. Everything stays on the device.
 */
fun recommend(candidates: List<Station>, liked: List<Station>, limit: Int): List<Station> {
    if (liked.isEmpty()) return emptyList()
    val known = liked.map { it.id }.toSet()
    val genres = liked.flatMap { station -> station.tags.map(String::lowercase).distinct() }.groupingBy { it }.eachCount()
    val languages = liked.flatMap { station -> station.languages.map(String::lowercase) }.toSet()
    val countries = liked.map { it.country.uppercase() }.filter(String::isNotEmpty).toSet()

    fun score(station: Station): Int =
        GENRE_WEIGHT * station.tags.map(String::lowercase).distinct().sumOf { genres[it] ?: 0 } +
            (if (station.languages.any { it.lowercase() in languages }) 1 else 0) +
            (if (station.country.uppercase() in countries) 1 else 0)

    return candidates.filter { it.id !in known }.map { it to score(it) }.filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<Station, Int>> { it.second }.thenByDescending { it.first.popularity ?: 0 })
        .take(limit).map { it.first }
}

/** "New here": stations the directory added or changed most recently. Entries without a date are not guessed in. */
fun newest(stations: List<Station>, limit: Int): List<Station> =
    stations.filter { it.changedAt != null }.sortedByDescending { it.changedAt }.take(limit)

/** "Surprise me": a different handful for every [seed], the same handful for the same seed. */
fun randomPicks(stations: List<Station>, seed: Int, limit: Int): List<Station> =
    stations.shuffled(java.util.Random(seed.toLong())).take(limit)

/** Stations the listener chose not to see. Favorites are never hidden by this. */
fun withoutHidden(stations: List<Station>, hidden: List<Station>): List<Station> {
    if (hidden.isEmpty()) return stations
    val ids = hidden.map { it.id }.toSet()
    return stations.filterNot { it.id in ids }
}
