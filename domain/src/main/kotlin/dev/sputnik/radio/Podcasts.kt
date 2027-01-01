package dev.sputnik.radio

/** A show: what the directory knows about it and where its episodes are listed. */
data class Podcast(
    val id: String, val title: String, val author: String = "", val feed: String, val artwork: String = "",
    /** What the show says about itself, when the place it was found tells. */
    val about: String = "",
    /** The catalog's numbers for what it is about; see [Genre]. */
    val genres: Set<Int> = emptySet(),
)

/** What a show publishes: a few words about itself and its episodes. */
data class ShowFeed(val about: String, val episodes: List<Episode>)

/** One episode of a show. [id] is the feed's own identifier, or the audio address when the feed gives none. */
data class Episode(
    val id: String,
    val title: String,
    val audio: String,
    val publishedAt: Long? = null,
    val durationMs: Long? = null,
    val summary: String = "",
    val type: String = "",
    /** The episode's own page on the web, when the feed names one. */
    val link: String = "",
    /** The places where the show publishes the episode as text; empty when it does not. */
    val transcripts: List<TranscriptSource> = emptyList(),
)

/** How far the listener got in one episode and when they last listened to it. */
data class Progress(val positionMs: Long = 0, val durationMs: Long? = null, val done: Boolean = false, val at: Long = 0) {
    /** 0..1 for a progress bar; unknown lengths show nothing. */
    val share: Float?
        get() = when {
            done -> 1f
            durationMs == null || durationMs <= 0 -> null
            else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        }
}

/** A show the listener follows; [seenAt] is the date of the newest episode they have been shown. */
data class Subscription(val podcast: Podcast, val seenAt: Long = 0)

/** An episode the listener started, kept so that it can be picked up again. */
data class Started(val podcast: Podcast, val episode: Episode)

private const val FINISHED_WITHIN_MS = 30_000L
private const val BARELY_STARTED_MS = 5_000L
private const val REWIND_MS = 3_000L
private const val KEPT_STARTED = 20

/** Everything Sputnik remembers about podcasts. All of it stays on the device. */
data class PodcastLibrary(
    val subscriptions: List<Subscription> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val started: List<Started> = emptyList(),
    /** Episodes lined up to play one after the other, the next one first. */
    val queue: List<Started> = emptyList(),
) {
    fun queued(podcast: Podcast, episode: Episode): Boolean = queue.any { key(it.podcast, it.episode) == key(podcast, episode) }

    /** Lines an episode up behind what is already waiting; one that waits already keeps its place. */
    fun enqueue(podcast: Podcast, episode: Episode): PodcastLibrary =
        if (queued(podcast, episode)) this else copy(queue = queue + Started(podcast, episode))

    fun dequeue(podcast: Podcast, episode: Episode): PodcastLibrary =
        copy(queue = queue.filterNot { key(it.podcast, it.episode) == key(podcast, episode) })

    /**
     * Episodes of a followed show the listener has not been told about: published after they last looked at the show
     * and after [announcedAt], the newest first. Nothing for a show they do not follow.
     */
    fun unannounced(podcast: Podcast, episodes: List<Episode>, announcedAt: Long): List<Episode> {
        val seenAt = subscriptions.firstOrNull { it.podcast.id == podcast.id }?.seenAt ?: return emptyList()
        val since = maxOf(seenAt, announcedAt)
        return episodes.filter { (it.publishedAt ?: 0) > since }.sortedByDescending { it.publishedAt }
    }

    /**
     * Two libraries as one, for restoring a backup next to what is on the device: every followed show is kept,
     * and of two notes about the same episode the more recent one counts.
     */
    fun merge(other: PodcastLibrary): PodcastLibrary {
        val follows = (subscriptions + other.subscriptions).groupBy { it.podcast.id }.values.map { same -> same.first().copy(seenAt = same.maxOf { it.seenAt }) }
        val notes = (progress.keys + other.progress.keys).associateWith { key ->
            listOfNotNull(progress[key], other.progress[key]).maxBy { it.at }
        }
        val begun = (started + other.started).distinctBy { key(it.podcast, it.episode) }.take(KEPT_STARTED)
        val waiting = (queue + other.queue).distinctBy { key(it.podcast, it.episode) }
        return PodcastLibrary(follows, notes, begun, waiting)
    }

    fun follows(podcastId: String): Boolean = subscriptions.any { it.podcast.id == podcastId }

    /** Following a show starts with everything published so far counted as seen, so "new" means new from now on. */
    fun follow(podcast: Podcast, newestAt: Long): PodcastLibrary =
        if (follows(podcast.id)) this else copy(subscriptions = listOf(Subscription(podcast, newestAt)) + subscriptions)

    fun unfollow(podcastId: String): PodcastLibrary = copy(subscriptions = subscriptions.filterNot { it.podcast.id == podcastId })

    /** The listener opened the show and saw its list: nothing in it counts as new any more. */
    fun seen(podcastId: String, newestAt: Long): PodcastLibrary = copy(
        subscriptions = subscriptions.map { if (it.podcast.id == podcastId && newestAt > it.seenAt) it.copy(seenAt = newestAt) else it },
    )

    /** How many of [episodes] came out after the listener last looked at the show; 0 for a show they do not follow. */
    fun newIn(podcastId: String, episodes: List<Episode>): Int {
        val seenAt = subscriptions.firstOrNull { it.podcast.id == podcastId }?.seenAt ?: return 0
        return episodes.count { (it.publishedAt ?: 0) > seenAt }
    }

    fun progressOf(podcast: Podcast, episode: Episode): Progress? = progress[key(podcast, episode)]

    /**
     * Notes where the listener is. An episode counts as heard once its last half minute is reached;
     * the newest started episode moves to the front of what can be continued.
     */
    fun heard(podcast: Podcast, episode: Episode, positionMs: Long, durationMs: Long?, at: Long): PodcastLibrary {
        val length = durationMs?.takeIf { it > 0 } ?: episode.durationMs
        val done = length != null && positionMs >= length - FINISHED_WITHIN_MS
        val entry = Started(podcast, episode)
        return copy(
            progress = progress + (key(podcast, episode) to Progress(positionMs.coerceAtLeast(0), length, done, at)),
            started = (listOf(entry) + started.filterNot { key(it.podcast, it.episode) == key(podcast, episode) }).take(KEPT_STARTED),
        )
    }

    /** Marks an episode as heard or as not heard; unhearing puts it back at its beginning. */
    fun mark(podcast: Podcast, episode: Episode, done: Boolean, at: Long): PodcastLibrary {
        val known = progressOf(podcast, episode)
        val changed = if (done) (known ?: Progress(durationMs = episode.durationMs)).copy(done = true, at = at) else Progress(durationMs = known?.durationMs, at = at)
        return copy(
            progress = progress + (key(podcast, episode) to changed),
            started = if (done) started else started.filterNot { key(it.podcast, it.episode) == key(podcast, episode) },
        )
    }

    /** Where playback begins: a little before the remembered place, or at the start for a heard or barely begun episode. */
    fun resumeAt(podcast: Podcast, episode: Episode): Long {
        val known = progressOf(podcast, episode) ?: return 0
        if (known.done || known.positionMs < BARELY_STARTED_MS) return 0
        return (known.positionMs - REWIND_MS).coerceAtLeast(0)
    }

    /** Episodes that were begun and not finished, the most recent first. */
    val unfinished: List<Started>
        get() = started.filter { entry -> progressOf(entry.podcast, entry.episode)?.let { !it.done && it.positionMs >= BARELY_STARTED_MS } == true }

    private fun key(podcast: Podcast, episode: Episode) = "${podcast.id}|${episode.id}"
}

/**
 * What is sent when a show or one of its episodes is shared: its name and an address that opens anywhere.
 * An episode's own page is preferred; otherwise the show's page in the public catalog, or its feed.
 */
fun shareLine(podcast: Podcast, episode: Episode? = null): String {
    val page = if (podcast.id.isNotEmpty() && podcast.id.all(Char::isDigit)) "https://podcasts.apple.com/podcast/id${podcast.id}" else podcast.feed
    val name = if (episode == null) podcast.title else "${episode.title} — ${podcast.title}"
    return "$name\n${episode?.link?.takeIf { it.isNotBlank() } ?: page}"
}

private val UNFIT_FOR_NAMES = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

/**
 * The name a saved episode gets in a folder the listener chose: readable in any file manager, and free of the
 * characters that file systems refuse. [kind] is the ending, such as "mp3".
 */
fun episodeFileName(podcast: Podcast, episode: Episode, kind: String): String {
    fun clean(text: String, most: Int) = text.replace(UNFIT_FOR_NAMES, " ").replace(Regex("\\s+"), " ").trim().trim('.').take(most).trim()
    val name = listOf(clean(podcast.title, 40), clean(episode.title, 80)).filter(String::isNotEmpty).joinToString(" - ").ifEmpty { "episode" }
    return "$name.$kind"
}

/** "1:02:03" or "4:05" for a length or a position. */
fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    val (h, m, s) = Triple(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** What a feed says about an episode's length: seconds, or hours, minutes and seconds with colons. */
fun parseDuration(text: String): Long? {
    val parts = text.trim().split(':').map { it.trim().toLongOrNull() ?: return null }
    if (parts.isEmpty() || parts.size > 3 || parts.any { it < 0 }) return null
    val seconds = parts.fold(0L) { total, part -> total * 60 + part }
    return (seconds * 1000).takeIf { it > 0 }
}

/** The speeds the listener can choose between; speech stays intelligible across this range. */
val SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f)

fun nextSpeed(current: Float): Float = SPEEDS.firstOrNull { it > current + 0.01f } ?: SPEEDS.first()

/** The station-shaped stand-in under which the player carries an episode; its id never collides with a station's. */
fun Episode.asStation(podcast: Podcast): Station = Station(
    id = "$PODCAST${podcast.id}|$id", name = title, country = "", language = "",
    streams = listOf(Stream(audio, if (type.contains("mpeg") || audio.substringBefore('?').endsWith(".mp3", true)) "MP3" else "", null)),
    logo = podcast.artwork,
)

const val PODCAST = "podcast:"

/** Where shows are found and their episodes listed. Every call may fail with an IOException when there is no connection. */
interface PodcastCatalog {
    fun search(term: String, country: String): List<Podcast>
    fun top(country: String): List<Podcast>

    /** A longer chart, of one [genre] or of all. */
    fun top(country: String, genre: Genre?): List<Podcast> = top(country)
    fun episodes(podcast: Podcast): List<Episode>

    /** The episodes together with what the show says about itself. */
    fun feed(podcast: Podcast): ShowFeed = ShowFeed(podcast.about, episodes(podcast))

    /** The episode's text as published by the show; empty when there is none. */
    fun transcript(episode: Episode): Transcript = Transcript()
}

/** Whether an episode is kept on the device for listening without a connection. */
enum class Saved { NO, LOADING, YES, FAILED }

/** Episodes kept on the device. Saving runs in the background and survives leaving the app. */
interface EpisodeFiles {
    fun state(podcast: Podcast, episode: Episode): Saved

    /** Starts saving; false when it cannot be started, for example for an unencrypted address the listener's rules exclude. */
    fun save(podcast: Podcast, episode: Episode): Boolean
    fun remove(podcast: Podcast, episode: Episode)

    /** The address of the saved copy, or null while there is none. */
    fun local(podcast: Podcast, episode: Episode): String?

    /** Everything that is saved or being saved, the newest first. */
    fun kept(): List<Started>
    fun bytes(): Long = kept().sumOf { bytes(it.podcast, it.episode) }

    /** What one saved episode takes up; 0 while it is not here. */
    fun bytes(podcast: Podcast, episode: Episode): Long
}
