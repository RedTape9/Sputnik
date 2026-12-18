package dev.sputnik.radio

import java.net.URI

const val OFFICIAL = "official:"

/** Published by the broadcaster itself, as opposed to an entry maintained by a community directory. */
val Station.isOfficial: Boolean get() = id.startsWith(OFFICIAL)

private val Stream.host: String? get() = runCatching { URI(url).host?.lowercase() }.getOrNull()

/** Comparison keys of one entry, computed once because every entry is compared with many others. */
private class Candidate(val station: Station) {
    val name = station.name.searchKey()
    val country = station.country.uppercase()
    val urls = station.streams.map { it.url }
    val hosts = station.streams.mapNotNull { it.host }
}

private class Broadcast(first: Candidate) {
    var station = first.station
        private set
    private val name = first.name
    private val country = first.country
    private val ids = mutableSetOf(first.station.id)
    private val urls = first.urls.toMutableSet()
    private val hosts = first.hosts.toMutableSet()
    private var official = first.station.isOfficial

    /**
     * The same id or address is certain. An equal name in one country counts only with a shared server,
     * or when exactly one side is the broadcaster's own entry; regional namesakes stay apart.
     */
    fun includes(other: Candidate): Boolean {
        if (other.station.id in ids || other.urls.any(urls::contains)) return true
        if (other.name != name || other.country != country) return false
        return official != other.station.isOfficial || other.hosts.any(hosts::contains)
    }

    fun add(other: Candidate) {
        ids += other.station.id
        urls += other.urls
        hosts += other.hosts
        official = official || other.station.isOfficial
        station = station.copy(
            streams = (station.streams + other.station.streams).distinctBy { it.url },
            tags = (station.tags + other.station.tags).distinct(),
            place = station.place.ifEmpty { other.station.place },
            logo = station.logo.ifEmpty { other.station.logo },
            popularity = listOfNotNull(station.popularity, other.station.popularity).maxOrNull(),
            checkedAt = listOfNotNull(station.checkedAt, other.station.checkedAt).maxOrNull(),
        )
    }
}

/** Collapses entries of one broadcast into one station. The first entry names it, so list trusted sources first. */
fun mergeVariants(stations: List<Station>): List<Station> {
    val broadcasts = mutableListOf<Broadcast>()
    for (entry in stations.map(::Candidate)) {
        broadcasts.firstOrNull { it.includes(entry) }?.add(entry) ?: broadcasts.add(Broadcast(entry))
    }
    return broadcasts.map { it.station }
}

/** Saved stations follow the directory: a known id takes over its current addresses, logo and details. */
fun refreshSaved(saved: List<Station>, directory: List<Station>): List<Station> {
    val current = directory.associateBy { it.id }
    return saved.map { current[it.id] ?: it }
}

private val Station.described: Boolean get() = streams.any { it.kbps != null && it.codec.isNotBlank() }

private const val LONGEST_PLAIN_NAME = 60

/** Directory entries that pack a list of genres into the name to catch searches. */
private val Station.stuffed: Boolean get() = name.length > LONGEST_PLAIN_NAME && name.count { it == ',' } >= 3

/** Stations whose stream quality is known come first, the most listened leading; keyword-stuffed names go last. */
fun rankByQuality(stations: List<Station>): List<Station> =
    stations.sortedWith(
        compareBy<Station> { it.stuffed }.thenBy { !it.described }
            .thenBy { it.popularity == null }.thenByDescending { it.popularity },
    )
