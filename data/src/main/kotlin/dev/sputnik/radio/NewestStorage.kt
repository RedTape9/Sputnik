package dev.sputnik.radio

import com.google.gson.Gson

/** The latest episodes as text for the device's storage. Damaged or foreign text reads as nothing. */
object NewestStorage {
    private class Kept(val episodes: String?, val at: Map<String, Long?>?)

    fun encode(newest: Newest): String = Gson().toJson(Kept(PodcastStorage.encodeEpisodes(newest.episodes), newest.at))

    fun decode(text: String): Newest = runCatching {
        val kept = Gson().fromJson(text, Kept::class.java)
        Newest(PodcastStorage.decodeEpisodes(kept.episodes.orEmpty()), kept.at.orEmpty().mapNotNull { (id, at) -> at?.let { id to it } }.toMap())
    }.getOrDefault(Newest())
}
