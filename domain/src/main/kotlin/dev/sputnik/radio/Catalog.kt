package dev.sputnik.radio

data class Stream(val url: String, val codec: String, val kbps: Int?, val hls: Boolean = false) {
    val megabytesPerHour: Double? get() = kbps?.times(0.45)
}

/** Provider-independent station. Optional facts stay empty or null when the provider has no data. */
data class Station(
    val id: String,
    val name: String,
    val country: String,
    val language: String,
    val streams: List<Stream>,
    val tags: List<String> = emptyList(),
    val place: String = "",
    val popularity: Int? = null,
    val checkedAt: Long? = null,
    val logo: String = "",
    val homepage: String = "",
    val changedAt: Long? = null,
) {
    val languages: List<String> get() = language.split(',').map(String::trim).filter(String::isNotEmpty)
    val bestKbps: Int? get() = streams.mapNotNull { it.kbps }.maxOrNull()
}

/** Finds one station by the id its directory gave it. Null means the directory does not know it. */
fun interface StationLookup {
    fun byId(id: String): Station?
}

fun interface StationCatalog {
    fun search(query: String): List<Station>
}

/** A source that can both search and suggest stations. */
interface StationDirectory : StationCatalog, PopularStations

/** Most listened stations of a country, or of the whole world when no country is given. */
fun interface PopularStations {
    fun popular(country: String?): List<Station>
}
