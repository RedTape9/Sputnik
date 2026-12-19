package dev.sputnik.radio

data class Listened(val station: Station, val at: Long)

/** Stations the listener tuned in to, newest first, one entry per station. Kept on the device only. */
data class ListeningHistory(
    val entries: List<Listened> = emptyList(),
    val enabled: Boolean = true,
    val limit: Int = 100,
) {
    val stations: List<Station> get() = entries.map { it.station }
    val last: Station? get() = entries.firstOrNull()?.station

    fun record(station: Station, at: Long): ListeningHistory =
        if (!enabled) this
        else copy(entries = (listOf(Listened(station, at)) + entries.filterNot { it.station.id == station.id }).take(limit))

    fun forget(id: String): ListeningHistory = copy(entries = entries.filterNot { it.station.id == id })

    fun clear(): ListeningHistory = copy(entries = emptyList())

    fun recording(enabled: Boolean): ListeningHistory = copy(enabled = enabled)

    fun search(query: String): List<Listened> {
        val found = selectStations(stations, Filters(query = query)).map { it.id }.toSet()
        return entries.filter { it.station.id in found }
    }
}

/** A station to start and the list that "next" and "previous" move through. */
data class Resume(val station: Station, val queue: List<Station>)

/** Picks what a tap outside the app should play: the named station, else the last one heard, else the first favorite. */
fun resume(id: String?, favorites: List<Station>, history: ListeningHistory): Resume? {
    val lists = listOf(favorites, history.stations)
    if (id != null) {
        return lists.firstNotNullOfOrNull { list -> list.find { it.id == id }?.let { Resume(it, list) } }
    }
    return history.last?.let { Resume(it, history.stations) } ?: favorites.firstOrNull()?.let { Resume(it, favorites) }
}
