package dev.sputnik.radio

import java.io.IOException

/** Files that were fetched and checked; each lists the broadcaster's own streams with their bitrates. */
val officialFeeds = listOf(
    Feed("https://www.antenne.de/radiodns/spi/3.1/SI.xml", "DE"),
    Feed("https://www.rockantenne.de/radiodns/spi/3.1/SI.xml", "DE"),
    Feed("https://epg.musicradio.com/radiodns/spi/3.1/SI.xml", "GB"),
    Feed("https://epg.p4.no/radiodns/spi/3.1/SI.xml", "NO"),
)

/** Stations published by broadcasters themselves. A feed that cannot be read is skipped and tried again later. */
class BroadcasterFeeds(
    private val feeds: List<Feed> = officialFeeds,
    private val load: (String) -> String = ::fetch,
) : StationDirectory {
    private val loaded = mutableMapOf<Feed, List<Station>>()

    override fun search(query: String): List<Station> =
        selectStations(feeds.flatMap(::stations), Filters(query = query))

    /** Only the listener's own country: a worldwide start list is left to the directories that count listeners. */
    override fun popular(country: String?): List<Station> =
        feeds.filter { it.country.equals(country?.trim(), ignoreCase = true) }.flatMap(::stations)

    @Synchronized
    private fun stations(feed: Feed): List<Station> = loaded[feed] ?: try {
        parseServiceInformation(load(feed.url), feed).also { if (it.isNotEmpty()) loaded[feed] = it }
    } catch (_: IOException) {
        emptyList()
    }
}

/** Several sources as one. Earlier sources are trusted more: their entries name the merged stations. */
class CombinedDirectory(private val sources: List<StationDirectory>) : StationDirectory {
    override fun search(query: String): List<Station> = ask { it.search(query) }

    override fun popular(country: String?): List<Station> = ask { it.popular(country) }

    private fun ask(question: (StationDirectory) -> List<Station>): List<Station> {
        var failure: IOException? = null
        val answers = sources.mapNotNull { source ->
            try {
                question(source)
            } catch (e: IOException) {
                failure = e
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
