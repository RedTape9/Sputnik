package dev.sputnik.radio

/** What a station list would add: new stations, entries already saved, and entries that cannot be used. */
data class ImportPreview(val stations: List<Station>, val duplicates: Int, val rejected: Int)

/** Reads an M3U, M3U8 or PLS station list. Null when the text is no such list. Nothing is fetched. */
fun previewImport(text: String, existing: List<Station>, plain: Boolean = false): ImportPreview? {
    val entries = (parsePlaylist(text) as? Playlist.Entries)?.items ?: return null
    val known = existing.flatMap { station -> station.streams.map { it.url } }.toMutableSet()
    val stations = mutableListOf<Station>()
    var duplicates = 0
    var rejected = 0
    for (entry in entries) {
        when {
            checkAddress(entry.url, plain) != null -> rejected++
            !known.add(entry.url.trim()) -> duplicates++
            else -> stations += customStation(Resolution.Audio(Stream(entry.url.trim(), "", null), entry.title))
        }
    }
    return ImportPreview(stations, duplicates, rejected)
}

/** An M3U text and the number of stations left out because their address is private or carries a key. */
data class Export(val text: String, val withheld: Int)

fun exportM3u(stations: List<Station>): Export {
    val public = stations.mapNotNull { station ->
        val url = station.streams.map { it.url }.firstOrNull { redactUrl(it) == it }
        if (station.isCustom || url == null) null else "#EXTINF:-1,${station.name.replace('\n', ' ')}\n$url\n"
    }
    return Export("#EXTM3U\n" + public.joinToString(""), stations.size - public.size)
}

/** Everything a backup file carries. History is optional: the listener decides whether it is included. */
data class Backup(
    val favorites: List<Station> = emptyList(),
    val history: ListeningHistory? = null,
    val profiles: Profiles? = null,
    val dark: Boolean? = null,
    val shelves: Shelves? = null,
    /** Followed shows, progress in episodes and the queue. */
    val podcasts: PodcastLibrary? = null,
    val songs: Songs? = null,
    /** Transcripts on the phone. */
    val texts: List<WrittenText>? = null,
) {
    /** Merging keeps what is there and adds what is missing; replacing takes the backup, but never invents data it lacks. */
    fun restore(backup: Backup, replace: Boolean): Backup =
        if (replace) {
            Backup(
                backup.favorites, backup.history ?: history, backup.profiles ?: profiles, backup.dark ?: dark, backup.shelves ?: shelves, backup.podcasts ?: podcasts,
                backup.songs ?: songs, both(texts, backup.texts),
            )
        } else {
            Backup(
                favorites = (favorites + backup.favorites).distinctBy { it.id },
                history = merge(history, backup.history),
                profiles = profiles ?: backup.profiles,
                dark = dark ?: backup.dark,
                shelves = if (shelves == null || backup.shelves == null) shelves ?: backup.shelves else shelves.merge(backup.shelves),
                podcasts = if (podcasts == null || backup.podcasts == null) podcasts ?: backup.podcasts else podcasts.merge(backup.podcasts),
                songs = if (songs == null || backup.songs == null) songs ?: backup.songs else songs.with(backup.songs),
                texts = both(texts, backup.texts),
            )
        }

    private fun both(mine: List<WrittenText>?, theirs: List<WrittenText>?) = if (mine == null || theirs == null) mine ?: theirs else mine.with(theirs)

    private fun merge(mine: ListeningHistory?, theirs: ListeningHistory?): ListeningHistory? {
        if (mine == null || theirs == null) return mine ?: theirs
        val entries = (mine.entries + theirs.entries).sortedByDescending { it.at }.distinctBy { it.station.id }
        return mine.copy(entries = entries.take(mine.limit))
    }
}
