package dev.sputnik.radio

/** The latest episodes of the followed shows, as far as they were looked up; [at] says when each show was asked. */
data class Newest(val episodes: List<Started> = emptyList(), val at: Map<String, Long> = emptyMap()) {
    /** Shows that should be asked again: never asked, or longer ago than [every]. */
    fun due(library: PodcastLibrary, now: Long, every: Long): List<Podcast> =
        library.subscriptions.map { it.podcast }.filter { now - (at[it.id] ?: 0) >= every }

    fun with(podcast: Podcast, latest: List<Episode>, now: Long): Newest = Newest(
        episodes.filterNot { it.podcast.id == podcast.id } + latest.sortedByDescending { it.publishedAt ?: 0 }.take(KEPT).map { Started(podcast, it) },
        at + (podcast.id to now),
    )

    /** Only what belongs to shows still followed. */
    fun only(library: PodcastLibrary): Newest = Newest(episodes.filter { library.follows(it.podcast.id) }, at.filterKeys(library::follows))

    /** How many episodes of a show came out since the listener last looked at it. */
    fun fresh(library: PodcastLibrary, podcastId: String): Int = library.newIn(podcastId, episodes.filter { it.podcast.id == podcastId }.map { it.episode })

    /** Episodes of all shows, the latest first, without those already heard. */
    fun open(library: PodcastLibrary): List<Started> =
        episodes.filter { library.follows(it.podcast.id) && library.progressOf(it.podcast, it.episode)?.done != true }.sortedByDescending { it.episode.publishedAt ?: 0 }

    /** One for each show: its latest episode, the show with the latest one first. */
    fun leading(library: PodcastLibrary): List<Started> = open(library).distinctBy { it.podcast.id }

    companion object {
        const val KEPT = 15
    }
}
