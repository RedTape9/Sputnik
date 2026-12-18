package dev.sputnik.radio

data class Stream(val url: String, val codec: String, val kbps: Int?, val hls: Boolean = false) {
    val megabytesPerHour: Double? get() = kbps?.times(0.45)
}

data class Station(
    val id: String,
    val name: String,
    val country: String,
    val language: String,
    val streams: List<Stream>,
)

data class Filters(
    val query: String = "",
    val language: String? = null,
    val codec: String? = null,
    val minimum: Int? = null,
    val maximum: Int? = null,
    val includeUnknown: Boolean = false,
)

fun interface StationCatalog {
    fun search(query: String): List<Station>
}
