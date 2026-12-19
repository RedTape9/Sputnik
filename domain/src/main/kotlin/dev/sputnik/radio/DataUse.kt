package dev.sputnik.radio

import java.time.LocalDate

private const val MEGABYTE = 1024L * 1024L
private const val KEEP_DAYS = 62

/** Bytes loaded on one calendar day. "Mobile" also covers Wi-Fi the system marks as metered. */
data class DayUse(val day: Long, val wifi: Long = 0, val mobile: Long = 0)

data class Traffic(val wifi: Long = 0, val mobile: Long = 0)

enum class AtLimit { Warn, Stop }

/** Download counters per day with an optional monthly limit for mobile data. Kept on the device only. */
data class DataUse(val days: List<DayUse> = emptyList(), val limitMb: Int? = null, val atLimit: AtLimit = AtLimit.Warn) {
    fun add(day: Long, bytes: Long, mobile: Boolean): DataUse {
        if (bytes <= 0) return this
        val before = days.find { it.day == day } ?: DayUse(day)
        val now = if (mobile) before.copy(mobile = before.mobile + bytes) else before.copy(wifi = before.wifi + bytes)
        return copy(days = listOf(now) + days.filter { it.day != day && it.day > day - KEEP_DAYS })
    }

    fun today(day: Long): Traffic = days.find { it.day == day }?.let { Traffic(it.wifi, it.mobile) } ?: Traffic()

    /** The calendar month that [day] lies in, up to and including that day. */
    fun month(day: Long): Traffic {
        val first = LocalDate.ofEpochDay(day).withDayOfMonth(1).toEpochDay()
        val within = days.filter { it.day in first..day }
        return Traffic(within.sumOf { it.wifi }, within.sumOf { it.mobile })
    }

    fun reset(): DataUse = copy(days = emptyList())

    fun exceeded(day: Long): Boolean = limitMb != null && month(day).mobile >= limitMb * MEGABYTE

    /** Only the listener's own choice "stop" keeps a station from playing, and only on mobile data. */
    fun blocks(day: Long, connection: Connection?): Boolean =
        atLimit == AtLimit.Stop && connection != null && connection.counted && exceeded(day)

    fun warns(day: Long, connection: Connection?): Boolean =
        atLimit == AtLimit.Warn && connection != null && connection.counted && exceeded(day)
}

/** True where data usually costs money. */
val Connection.counted: Boolean get() = !wifi || metered
