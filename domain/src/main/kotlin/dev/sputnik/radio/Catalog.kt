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
) {
    val languages: List<String> get() = language.split(',').map(String::trim).filter(String::isNotEmpty)
    val bestKbps: Int? get() = streams.mapNotNull { it.kbps }.maxOrNull()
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
