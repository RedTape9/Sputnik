package dev.sputnik.radio

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.io.IOException

/** Files that were fetched and checked; each lists the broadcaster's own streams with their bitrates. */
val officialFeeds = listOf(
    Feed("https://www.antenne.de/radiodns/spi/3.1/SI.xml", "DE"),
    Feed("https://www.rockantenne.de/radiodns/spi/3.1/SI.xml", "DE"),
    Feed("https://epg.musicradio.com/radiodns/spi/3.1/SI.xml", "GB"),
    Feed("https://epg.p4.no/radiodns/spi/3.1/SI.xml", "NO"),
)

/** Stations published by broadcasters themselves. A feed that cannot be read is skipped and tried again later. */
private val workers = Executors.newCachedThreadPool { task -> Thread(task, "station-sources").apply { isDaemon = true } }
private const val PATIENCE_MS = 3_000L
private const val PAUSE_AFTER_FAILURE_MS = 5 * 60_000L

/**
 * Station lists that broadcasters publish themselves.
 * A search never waits long for them: files are fetched side by side, a slow one is left to finish in the
 * background and is there for the next search, and a broadcaster that failed is left alone for a few minutes.
 */
class BroadcasterFeeds(
    private val feeds: List<Feed> = officialFeeds,
    private val patienceMs: Long = PATIENCE_MS,
    private val now: () -> Long = System::currentTimeMillis,
    private val plain: () -> Boolean = { false },
    private val load: (String) -> String = ::fetch,
) : StationDirectory, StationLookup {
    private val loaded = ConcurrentHashMap<Feed, List<Station>>()
    private val failedAt = ConcurrentHashMap<Feed, Long>()
    private val loading = ConcurrentHashMap<Feed, Future<List<Station>>>()

    override fun search(query: String): List<Station> =
        selectStations(stations(feeds), Filters(query = query))

    /** Only the listener's own country: a worldwide start list is left to the directories that count listeners. */
    override fun popular(country: String?): List<Station> =
        stations(feeds.filter { it.country.equals(country?.trim(), ignoreCase = true) })

    override fun byId(id: String): Station? = stations(feeds).find { it.id == id }

    /** Files are kept with every stream they list; what the listener may have is decided at each request. */
    private fun stations(wanted: List<Feed>): List<Station> {
        val deadline = System.nanoTime() + patienceMs * 1_000_000
        return wanted.map { it to request(it) }.flatMap { (_, answer) ->
            try {
                answer.get((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
            } catch (_: TimeoutException) {
                emptyList()
            } catch (_: ExecutionException) {
                emptyList()
            }
        }.permitted(plain())
    }

    private fun request(feed: Feed): Future<List<Station>> {
        loaded[feed]?.let { return CompletableFuture.completedFuture(it) }
        val failed = failedAt[feed]
        if (failed != null && now() - failed < PAUSE_AFTER_FAILURE_MS) return CompletableFuture.completedFuture(emptyList())
        return loading.computeIfAbsent(feed) {
            workers.submit<List<Station>> {
                try {
                    parseServiceInformation(load(feed.url), feed, plain = true).also { if (it.isNotEmpty()) loaded[feed] = it }
                } catch (_: IOException) {
                    failedAt[feed] = now()
                    emptyList()
                } finally {
                    loading.remove(feed)
                }
            }
        }
    }
}

/**
 * Several sources as one, asked side by side so the slowest one sets the pace, not the sum of all.
 * Earlier sources are trusted more: their entries name the merged stations.
 */
class CombinedDirectory(private val sources: List<StationDirectory>) : StationDirectory {
    override fun search(query: String): List<Station> = ask { it.search(query) }

    override fun popular(country: String?): List<Station> = ask { it.popular(country) }

    private fun ask(question: (StationDirectory) -> List<Station>): List<Station> {
        var failure: IOException? = null
        val pending = sources.map { source -> workers.submit<List<Station>> { question(source) } }
        val answers = pending.mapNotNull { answer ->
            try {
                answer.get()
            } catch (e: ExecutionException) {
                failure = e.cause as? IOException ?: throw e.cause ?: e
                null
            }
        }
        val stations = mergeVariants(answers.flatten())
        // An empty answer next to a failed source is an outage, not "nothing found".
        if (answers.isEmpty() || (stations.isEmpty() && failure != null)) {
            throw IOException("No station source available", failure)
        }
        return stations
    }
}
