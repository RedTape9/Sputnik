package dev.sputnik.radio

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants

/** Names of the shelves as the car shows them. */
data class CarNames(val app: String, val favorites: String, val recent: String, val podcasts: String, val downloads: String, val fresh: String = "")

/**
 * What a car display can browse: favorite stations, what was heard lately, podcasts and downloads. Short lists only,
 * because the driver has to choose from them at a glance. [episodes] asks the web and may take a while.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class CarLibrary(
    private val names: CarNames,
    private val favorites: () -> List<Station>,
    private val heard: () -> List<Station>,
    private val podcasts: () -> PodcastLibrary,
    private val kept: () -> List<Started>,
    private val episodes: (Podcast) -> List<Episode>,
    private val picture: (String) -> Uri?,
    private val icon: (String) -> Uri? = { null },
    /** The latest episodes of all followed shows. */
    private val fresh: () -> List<Started> = { emptyList() },
) {
    /** Episodes of shows that were opened; an episode chosen from such a list is found here again. */
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Started>()

    fun root(): MediaItem = folder(ROOT, names.app)

    fun children(id: String): List<MediaItem>? = when {
        id == ROOT -> listOf(
            folder(FAVORITES, names.favorites, icon = "star", grid = true), folder(RECENT, names.recent, icon = "recent", grid = true),
            folder(PODCASTS, names.podcasts, icon = "podcasts"), folder(DOWNLOADS, names.downloads, icon = "downloads"),
        )
        // Someone without favorites still finds something to listen to.
        id == FAVORITES -> favorites().ifEmpty { featuredStations }.take(MOST).map { station(it, FAVORITES) }
        id == RECENT -> heard().take(MOST).map { station(it, RECENT) }
        id == PODCASTS -> podcasts().let { library ->
            library.unfinished.take(5).map(::episode) + listOfNotNull(folder(FRESH, names.fresh, icon = "new").takeIf { fresh().isNotEmpty() }) + library.subscriptions.take(MOST).map { folder(SHOW + it.podcast.id, it.podcast.title, it.podcast.author, it.podcast.artwork) }
        }
        id == FRESH -> fresh().take(MOST).map(::episode)
        id == DOWNLOADS -> kept().take(MOST).map(::episode)
        id.startsWith(SHOW) -> show(id)?.let { show -> episodes(show).take(MOST).map { episode(Started(show, it)) } }
        else -> null
    }

    fun item(id: String): MediaItem? = when {
        id == ROOT -> root()
        id.startsWith(STATION) -> chosen(id)?.let { station(it.station, it.list) }
        id.startsWith(EPISODE) -> entry(id)?.let(::episode)
        else -> children(ROOT)?.firstOrNull { it.mediaId == id }
    }

    /** A station together with the list it was chosen from, so that "next" in the car stays within that list. */
    data class Chosen(val station: Station, val stations: List<Station>, val list: String)

    fun chosen(id: String): Chosen? {
        val (list, key) = id.removePrefix(STATION).split('|', limit = 2).takeIf { it.size == 2 && id.startsWith(STATION) } ?: return null
        val stations = if (list == RECENT) heard() else favorites().ifEmpty { featuredStations }
        val everywhere = stations + favorites() + heard() + featuredStations
        return everywhere.firstOrNull { it.id == key }?.let { Chosen(it, stations.takeIf { all -> it in all } ?: listOf(it), list) }
    }

    fun entry(id: String): Started? {
        if (!id.startsWith(EPISODE)) return null
        val key = id.removePrefix(EPISODE)
        return seen[key] ?: podcasts().let { fresh() + kept() + it.started + it.queue }.firstOrNull { it.key == key }
    }

    /** "Play …": a station or show whose name holds the words, the listener's own first. Without words: what was on last. */
    fun find(words: String): List<MediaItem> {
        val wanted = words.trim()
        if (wanted.isEmpty()) return (heard() + favorites() + featuredStations).take(1).map { station(it, RECENT) }
        val stations = named(wanted, favorites() + heard() + featuredStations)
        val library = podcasts()
        val shows = (kept() + library.unfinished + library.queue).distinctBy { it.key }.filter { it.podcast.title.contains(wanted, true) || it.episode.title.contains(wanted, true) }
        return (stations.map { station(it, FAVORITES) } + shows.map(::episode)).take(MOST)
    }

    private fun show(id: String) = podcasts().subscriptions.firstOrNull { it.podcast.id == id.removePrefix(SHOW) }?.podcast

    private fun station(station: Station, list: String) = playable("$STATION$list|${station.id}", station.name, station.tags.firstOrNull().orEmpty(), station.logo, MediaMetadata.MEDIA_TYPE_RADIO_STATION)

    private fun episode(entry: Started): MediaItem {
        seen[entry.key] = entry
        return playable(EPISODE + entry.key, entry.episode.title, entry.podcast.title, entry.podcast.artwork, MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
    }

    private fun playable(id: String, title: String, below: String, art: String, type: Int) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setSubtitle(below).setArtist(below).setArtworkUri(picture(art)).setMediaType(type).setIsBrowsable(false).setIsPlayable(true).build(),
    ).build()

    private fun folder(id: String, title: String, below: String = "", art: String = "", icon: String? = null, grid: Boolean = false) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setSubtitle(below).setArtworkUri(icon?.let(this.icon) ?: picture(art)).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            .setIsBrowsable(true).setIsPlayable(false)
            .setExtras(Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            }).build(),
    ).build()

    companion object {
        const val ROOT = "root"
        const val FAVORITES = "favorites"
        const val RECENT = "recent"
        const val PODCASTS = "podcasts"
        const val DOWNLOADS = "downloads"
        const val FRESH = "fresh"
        const val SHOW = "show|"
        const val STATION = "station|"
        const val EPISODE = "episode|"
        private const val MOST = 40
    }
}

/** Stations meant by spoken [words]: "play Radio Paradise please" holds the name, "Paradise" is a part of it. */
internal fun named(words: String, stations: List<Station>): List<Station> =
    stations.distinctBy { it.id }.filter { it.name.isNotBlank() && (it.name.contains(words, true) || words.contains(it.name, true)) }
