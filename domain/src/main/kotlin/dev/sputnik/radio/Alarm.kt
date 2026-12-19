package dev.sputnik.radio

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A radio alarm. No weekdays means "once"; no station means "what I heard last".
 * [stopAfterMinutes] ends the broadcast again, so an alarm is also a schedule with a start and an end.
 */
data class Alarm(
    val id: Int = 0,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<DayOfWeek> = emptySet(),
    val station: Station? = null,
    val enabled: Boolean = true,
    val rampSeconds: Int = 30,
    val snoozeMinutes: Int = 10,
    val stopAfterMinutes: Int? = null,
) {
    /**
     * The next moment the clock on the wall shows this alarm's time, strictly after [after].
     * A time skipped by daylight saving rings at the first existing minute after it; a repeated hour rings once.
     */
    fun next(after: Instant, zone: ZoneId): Instant? {
        if (!enabled) return null
        val start = after.atZone(zone).toLocalDate()
        return (0L..7L).asSequence()
            .map { start.plusDays(it) }
            .filter { days.isEmpty() || it.dayOfWeek in days }
            .map { ZonedDateTime.of(it, LocalTime.of(hour, minute), zone).toInstant() }
            .firstOrNull { it > after }
    }
}

data class Snooze(val alarmId: Int, val at: Instant)

data class Due(val alarm: Alarm, val at: Instant)

data class Alarms(val items: List<Alarm> = emptyList(), val snoozed: Snooze? = null) {
    operator fun get(id: Int): Alarm? = items.find { it.id == id }

    /** Stores a new alarm under a fresh number or replaces the one with the same number. */
    fun save(alarm: Alarm): Alarms {
        if (alarm.id != 0 && this[alarm.id] != null) return copy(items = items.map { if (it.id == alarm.id) alarm else it })
        return copy(items = items + alarm.copy(id = (items.maxOfOrNull { it.id } ?: 0) + 1))
    }

    fun remove(id: Int): Alarms = copy(items = items.filterNot { it.id == id }, snoozed = snoozed?.takeUnless { it.alarmId == id })

    fun enable(id: Int, enabled: Boolean): Alarms =
        copy(items = items.map { if (it.id == id) it.copy(enabled = enabled) else it }, snoozed = snoozed?.takeUnless { it.alarmId == id && !enabled })

    /** The alarm went off: one without weekdays has done its job, a pending snooze is used up. */
    fun rang(id: Int): Alarms =
        copy(items = items.map { if (it.id == id && it.days.isEmpty()) it.copy(enabled = false) else it }, snoozed = null)

    fun snooze(id: Int, now: Instant): Alarms {
        val alarm = this[id] ?: return this
        return copy(snoozed = Snooze(id, now.plusSeconds(alarm.snoozeMinutes * 60L)))
    }

    /** What rings first. A snooze that lies in the past, for example after a restart of the phone, is dropped. */
    fun next(now: Instant, zone: ZoneId): Due? {
        val repeat = snoozed?.takeIf { it.at > now }?.let { snooze -> this[snooze.alarmId]?.let { Due(it, snooze.at) } }
        val regular = items.mapNotNull { alarm -> alarm.next(now, zone)?.let { Due(alarm, it) } }
        return (regular + listOfNotNull(repeat)).minByOrNull { it.at }
    }
}

enum class RingSound { Silent, Radio, Signal }

private const val GRACE_MS = 15_000L
private const val QUIET = 0.1f

/** The radio gets a short while to connect. Without a network or after the grace period the local signal takes over. */
fun ringSound(elapsedMs: Long, playing: Boolean, online: Boolean, hasStation: Boolean = true): RingSound = when {
    playing -> RingSound.Radio
    !hasStation || !online || elapsedMs >= GRACE_MS -> RingSound.Signal
    else -> RingSound.Silent
}

/** Volume rises evenly from quiet to full; without a ramp it is full at once. */
fun rampVolume(elapsedMs: Long, rampSeconds: Int): Float {
    if (rampSeconds <= 0 || elapsedMs >= rampSeconds * 1000L) return 1f
    return QUIET + (1f - QUIET) * (elapsedMs.coerceAtLeast(0) / (rampSeconds * 1000f))
}
