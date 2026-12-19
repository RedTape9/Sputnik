package dev.sputnik.radio

import java.net.URI

private const val CUSTOM = "custom:"

val Station.isCustom: Boolean get() = id.startsWith(CUSTOM)

/** A station entered by address. The address is its identity, so adding it twice yields one station. */
fun customStation(audio: Resolution.Audio): Station {
    val name = audio.name?.trim().orEmpty().ifEmpty { URI(audio.stream.url).host }
    return Station(CUSTOM + audio.stream.url, name, "", "", listOf(audio.stream))
}

/** Only stations the listener added carry a name of their choosing; a blank name changes nothing. */
fun renameStation(stations: List<Station>, id: String, name: String): List<Station> {
    val wanted = name.trim()
    if (wanted.isEmpty()) return stations
    return stations.map { if (it.id == id && it.isCustom) it.copy(name = wanted) else it }
}
