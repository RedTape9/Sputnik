package dev.sputnik.radio

import com.google.gson.Gson

object TrackStorage {
    private val gson = Gson()

    fun encodeHistory(history: TrackHistory): String = gson.toJson(history.entries)

    fun decodeHistory(text: String): TrackHistory = runCatching {
        TrackHistory(gson.fromJson(text, Array<StoredPlayed?>::class.java).mapNotNull { it?.played() }).let {
            it.copy(entries = it.entries.take(it.limit))
        }
    }.getOrDefault(TrackHistory())

    fun encodeSongs(songs: Songs): String = gson.toJson(songs.items)

    fun decodeSongs(text: String): Songs = runCatching {
        Songs(gson.fromJson(text, Array<StoredTrack?>::class.java).mapNotNull { it?.track() })
    }.getOrDefault(Songs())

    /** Gson bypasses Kotlin null-safety, so stored shapes are nullable and validated before reaching the domain. */
    private class StoredTrack(val artist: String?, val title: String?) {
        fun track(): Track? = title?.takeIf { it.isNotBlank() }?.let { Track(artist?.takeIf(String::isNotBlank), it) }
    }

    private class StoredPlayed(val track: StoredTrack?, val stationId: String?, val stationName: String?, val at: Long?) {
        fun played(): Played? {
            val id = stationId?.takeIf { it.isNotBlank() } ?: return null
            return Played(track?.track() ?: return null, id, stationName ?: return null, at ?: return null)
        }
    }
}
