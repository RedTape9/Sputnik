package dev.sputnik.radio

data class Played(val track: Track, val stationId: String, val stationName: String, val at: Long)

data class TrackHistory(val entries: List<Played> = emptyList(), val limit: Int = 500) {
    /** Servers repeat the current title, so a station's newest entry is never recorded twice in a row. */
    fun record(track: Track, station: Station, at: Long): TrackHistory =
        if (entries.firstOrNull { it.stationId == station.id }?.track?.sameSong(track) == true) this
        else copy(entries = (listOf(Played(track, station.id, station.name, at)) + entries).take(limit))

    fun remove(entry: Played): TrackHistory = copy(entries = entries - entry)

    fun clear(): TrackHistory = copy(entries = emptyList())

    fun search(query: String): List<Played> {
        val needle = normalise(query)
        return entries.filter { played ->
            listOfNotNull(played.track.artist, played.track.title, played.stationName).any { needle in normalise(it) }
        }
    }
}

data class Songs(val items: List<Track> = emptyList()) {
    fun contains(track: Track): Boolean = items.any { it.sameSong(track) }

    fun toggle(track: Track): Songs =
        Songs(if (contains(track)) items.filterNot { it.sameSong(track) } else listOf(track) + items)
}

fun Track.sameSong(other: Track): Boolean =
    normalise(artist.orEmpty()) == normalise(other.artist.orEmpty()) && normalise(title) == normalise(other.title)

fun searchQuery(track: Track): String = listOfNotNull(track.artist, track.title).joinToString(" ")

data class NowPlaying(val stationId: String? = null, val track: Track? = null)

fun NowPlaying.onStation(id: String?): NowPlaying = if (id == stationId) this else NowPlaying(id)

fun NowPlaying.onTitle(raw: String?): NowPlaying = copy(track = raw?.let { parseTrack(repairCyrillic(it)) })

private val spaces = Regex("\\s+")

private fun normalise(text: String) = text.trim().replace(spaces, " ").lowercase()
