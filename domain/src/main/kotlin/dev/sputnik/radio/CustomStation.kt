package dev.sputnik.radio

import java.net.URI

private const val CUSTOM = "custom:"

val Station.isCustom: Boolean get() = id.startsWith(CUSTOM)

/** A station entered by address. The address is its identity, so adding it twice yields one station. */
fun customStation(audio: Resolution.Audio): Station {
    val name = audio.name?.trim().orEmpty().ifEmpty { URI(audio.stream.url).host }
    return Station(CUSTOM + audio.stream.url, name, "", "", listOf(audio.stream))
}
