package dev.sputnik.radio

import com.google.gson.Gson

object StationStorage {
    private val gson = Gson()

    fun encode(stations: List<Station>): String = gson.toJson(stations)

    fun decode(text: String): List<Station> = runCatching {
        gson.fromJson(text, Array<Station>::class.java).filter { station ->
            station.id.isNotBlank() && station.name.isNotBlank() && station.streams.isNotEmpty() &&
                station.streams.all { isSecureStream(it.url) }
        }
    }.getOrDefault(emptyList())
}
