package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for saved stations. Records written by earlier versions lack newer fields, damaged ones are dropped. */
object StationStorage {
    private val gson = Gson()

    fun encode(stations: List<Station>): String = gson.toJson(stations)

    fun decode(text: String): List<Station> = runCatching {
        gson.fromJson(text, Array<SavedStation>::class.java).mapNotNull { it?.toStation() }
    }.getOrDefault(emptyList())
}

private class SavedStream(val url: String?, val codec: String?, val kbps: Int?, val hls: Boolean?) {
    fun toStream(): Stream? = url?.takeIf(::isSecureStream)?.let { Stream(it, codec.orEmpty(), kbps, hls == true) }
}

private class SavedStation(
    val id: String?,
    val name: String?,
    val country: String?,
    val language: String?,
    val streams: List<SavedStream?>?,
    val tags: List<String?>?,
    val place: String?,
    val popularity: Int?,
    val checkedAt: Long?,
    val logo: String?,
    val homepage: String?,
    val changedAt: Long?,
) {
    fun toStation(): Station? {
        val variants = streams.orEmpty().map { it?.toStream() ?: return null }
        if (id.isNullOrBlank() || name.isNullOrBlank() || variants.isEmpty()) return null
        return Station(
            id, name, country.orEmpty(), language.orEmpty(), variants,
            tags.orEmpty().filterNotNull(), place.orEmpty(), popularity, checkedAt,
            logo?.takeIf(::isSecureStream).orEmpty(),
            homepage?.takeIf(::isSecureStream).orEmpty(),
            changedAt,
        )
    }
}
