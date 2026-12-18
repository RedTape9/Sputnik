package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for the listening history. Stations go through [StationStorage], so damaged ones are dropped there. */
object HistoryStorage {
    private val gson = Gson()

    private class Saved(val stations: String?, val times: Map<String, Long>?, val enabled: Boolean?)

    fun encode(history: ListeningHistory): String = gson.toJson(
        Saved(
            StationStorage.encode(history.stations),
            history.entries.associate { it.station.id to it.at },
            history.enabled,
        ),
    )

    fun decode(text: String): ListeningHistory = runCatching {
        val saved = gson.fromJson(text, Saved::class.java) ?: return ListeningHistory()
        val times = saved.times.orEmpty()
        val entries = StationStorage.decode(saved.stations ?: "[]").map { Listened(it, times[it.id] ?: 0) }
        ListeningHistory(entries, saved.enabled != false)
    }.getOrDefault(ListeningHistory())
}
