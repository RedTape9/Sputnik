package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for the listening history. Stations go through [StationStorage], so damaged ones are dropped there. */
object HistoryStorage {
    private val gson = Gson()

    private class Saved(val stations: String?, val times: Map<String, Long>?, val enabled: Boolean?, val heard: List<Day>?)

    private class Day(val id: String?, val name: String?, val day: Long?, val millis: Long?, val tags: List<String?>?)

    fun encode(history: ListeningHistory): String = gson.toJson(
        Saved(
            StationStorage.encode(history.stations),
            history.entries.associate { it.station.id to it.at },
            history.enabled,
            history.stats.heard.map { Day(it.stationId, it.name, it.day, it.millis, it.tags) },
        ),
    )

    fun decode(text: String): ListeningHistory = runCatching {
        val saved = gson.fromJson(text, Saved::class.java) ?: return ListeningHistory()
        val times = saved.times.orEmpty()
        val entries = StationStorage.decode(saved.stations ?: "[]").map { Listened(it, times[it.id] ?: 0) }
        val heard = saved.heard.orEmpty().mapNotNull {
            if (it.id == null || it.day == null || (it.millis ?: 0) <= 0) null
            else Heard(it.id, it.name.orEmpty(), it.day, it.millis!!, it.tags.orEmpty().filterNotNull())
        }
        ListeningHistory(entries, saved.enabled != false, stats = ListeningStats(heard))
    }.getOrDefault(ListeningHistory())
}
