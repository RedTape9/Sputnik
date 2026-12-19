package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for the data counters and the limit. Damaged days are dropped; a damaged file starts from zero. */
object DataUseStorage {
    private val gson = Gson()

    private class Saved(val days: List<Day?>?, val limitMb: Int?, val stop: Boolean?)

    private class Day(val day: Long?, val wifi: Long?, val mobile: Long?)

    fun encode(use: DataUse): String =
        gson.toJson(Saved(use.days.map { Day(it.day, it.wifi, it.mobile) }, use.limitMb, use.atLimit == AtLimit.Stop))

    fun decode(text: String): DataUse = runCatching {
        val saved = gson.fromJson(text, Saved::class.java) ?: return DataUse()
        val days = saved.days.orEmpty().mapNotNull { item ->
            val day = item?.day ?: return@mapNotNull null
            DayUse(day, (item.wifi ?: 0).coerceAtLeast(0), (item.mobile ?: 0).coerceAtLeast(0))
        }.distinctBy { it.day }
        DataUse(days, saved.limitMb?.takeIf { it > 0 }, if (saved.stop == true) AtLimit.Stop else AtLimit.Warn)
    }.getOrDefault(DataUse())
}
