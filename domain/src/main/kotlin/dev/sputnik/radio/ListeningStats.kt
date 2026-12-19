package dev.sputnik.radio

/** Time one station was audible on one calendar day, counted as days since 1970 in the listener's time zone. */
data class Heard(val stationId: String, val name: String, val day: Long, val millis: Long)

data class StationTime(val name: String, val millis: Long)

data class StatsSummary(val total: Long, val stations: List<StationTime>)

enum class Period(val days: Int) { Week(7), Month(30) }

/** Listening time per station and day. Nothing finer is kept, and nothing older than the longest period. */
data class ListeningStats(val heard: List<Heard> = emptyList()) {
    fun add(station: Station, day: Long, millis: Long): ListeningStats {
        if (millis <= 0) return this
        val before = heard.find { it.stationId == station.id && it.day == day }?.millis ?: 0
        val kept = heard.filterNot { it.stationId == station.id && it.day == day || it.day <= day - Period.Month.days }
        return copy(heard = listOf(Heard(station.id, station.name, day, before + millis)) + kept)
    }

    fun forget(id: String): ListeningStats = copy(heard = heard.filterNot { it.stationId == id })

    fun summary(period: Period, today: Long): StatsSummary {
        val recent = heard.filter { it.day > today - period.days && it.day <= today }
        val stations = recent.groupBy { it.stationId }.values
            .map { days -> StationTime(days.maxBy { it.day }.name, days.sumOf { it.millis }) }
            .sortedWith(compareByDescending<StationTime> { it.millis }.thenBy { it.name })
        return StatsSummary(recent.sumOf { it.millis }, stations)
    }
}
