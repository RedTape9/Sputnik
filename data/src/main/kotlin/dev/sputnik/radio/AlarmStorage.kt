package dev.sputnik.radio

import com.google.gson.Gson
import java.time.DayOfWeek
import java.time.Instant

/** JSON for the alarms. A damaged alarm is dropped on its own; a damaged file means "no alarms". */
object AlarmStorage {
    private val gson = Gson()

    private class Saved(val alarms: List<Item?>?, val snoozeId: Int?, val snoozeAt: Long?)

    private class Item(
        val id: Int?, val hour: Int?, val minute: Int?, val days: List<Int>?, val station: String?,
        val enabled: Boolean?, val ramp: Int?, val snooze: Int?, val stopAfter: Int?,
    )

    fun encode(alarms: Alarms): String = gson.toJson(
        Saved(
            alarms.items.map {
                Item(
                    it.id, it.hour, it.minute, it.days.map(DayOfWeek::getValue).sorted(),
                    it.station?.let { station -> StationStorage.encode(listOf(station)) },
                    it.enabled, it.rampSeconds, it.snoozeMinutes, it.stopAfterMinutes,
                )
            },
            alarms.snoozed?.alarmId, alarms.snoozed?.at?.toEpochMilli(),
        ),
    )

    fun decode(text: String): Alarms = runCatching {
        val saved = gson.fromJson(text, Saved::class.java) ?: return Alarms()
        val items = saved.alarms.orEmpty().mapNotNull { it?.toAlarm() }.distinctBy { it.id }
        val snoozed = saved.snoozeId?.let { id -> saved.snoozeAt?.let { Snooze(id, Instant.ofEpochMilli(it)) } }
        Alarms(items, snoozed?.takeIf { snooze -> items.any { it.id == snooze.alarmId } })
    }.getOrDefault(Alarms())

    private fun Item.toAlarm(): Alarm? {
        if (id == null || id <= 0 || hour == null || hour !in 0..23 || minute == null || minute !in 0..59) return null
        return Alarm(
            id, hour, minute,
            days.orEmpty().filter { it in 1..7 }.map(DayOfWeek::of).toSet(),
            station?.let { StationStorage.decode(it).firstOrNull() },
            enabled != false,
            (ramp ?: 30).coerceIn(0, 300),
            (snooze ?: 10).coerceIn(1, 60),
            stopAfter?.takeIf { it > 0 },
        )
    }
}
