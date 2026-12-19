package dev.sputnik.radio

/** Values inside one set are alternatives, different groups must all match. */
data class Filters(
    val query: String = "",
    val countries: Set<String> = emptySet(),
    val languages: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val codecs: Set<String> = emptySet(),
    val minimum: Int? = null,
    val maximum: Int? = null,
    val includeUnknown: Boolean = false,
    val hls: Boolean? = null,
    val checkedOnly: Boolean = false,
) {
    fun cleared() = Filters(query = query)

    fun conditions(): List<Condition> = buildList {
        countries.forEach { add(Condition(it, copy(countries = countries - it))) }
        languages.forEach { add(Condition(it, copy(languages = languages - it))) }
        tags.forEach { add(Condition(it, copy(tags = tags - it))) }
        codecs.forEach { add(Condition(it, copy(codecs = codecs - it))) }
        rangeLabel()?.let { add(Condition(it, copy(minimum = null, maximum = null, includeUnknown = false))) }
        hls?.let { add(Condition(if (it) "HLS" else "≠ HLS", copy(hls = null))) }
        if (checkedOnly) add(Condition(CHECKED, copy(checkedOnly = false)))
    }

    private fun rangeLabel(): String? = when {
        minimum != null && maximum != null -> "$minimum–$maximum"
        minimum != null -> "≥ $minimum"
        maximum != null -> "≤ $maximum"
        else -> null
    }
}

/** Label of the "passed the last check" condition; it needs no translation. */
const val CHECKED = "✓"

/** One active condition and the filters that remain after removing it. */
data class Condition(val label: String, val without: Filters)

/** Filter values present in the given stations, genres most common first. An empty list means the provider sent none. */
data class Facets(
    val countries: List<String>,
    val languages: List<String>,
    val tags: List<String>,
    val codecs: List<String>,
)

fun facets(stations: List<Station>): Facets {
    fun values(read: (Station) -> List<String>) =
        stations.flatMap(read).filter(String::isNotBlank).distinct().sorted()
    return Facets(
        countries = values { listOf(it.country.uppercase()) },
        languages = values { station -> station.languages.map(String::lowercase) },
        tags = stations.flatMap { station -> station.tags.map(String::lowercase).distinct() }
            .filter(String::isNotBlank).groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key },
        codecs = values { station -> station.streams.map { it.codec.uppercase() } },
    )
}
