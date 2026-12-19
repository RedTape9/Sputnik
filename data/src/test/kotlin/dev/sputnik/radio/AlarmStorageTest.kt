package dev.sputnik.radio

import java.time.DayOfWeek
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmStorageTest {
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)))

    @Test fun alarmsSurviveSavingWithStationDaysAndSnooze() {
        val alarms = Alarms()
            .save(Alarm(hour = 6, minute = 45, days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), station = jazz, rampSeconds = 60, stopAfterMinutes = 30))
            .save(Alarm(hour = 9, minute = 0, enabled = false, snoozeMinutes = 5))
            .snooze(1, Instant.ofEpochMilli(1_000))
        assertEquals(alarms, AlarmStorage.decode(AlarmStorage.encode(alarms)))
    }

    @Test fun damagedAlarmsAreDroppedAndTheRestIsKept() {
        val text = """{"alarms":[{"id":1,"hour":7,"minute":5},{"id":2,"hour":25,"minute":0},null,{"hour":7,"minute":0},
            {"id":3,"hour":8,"minute":0,"days":[0,3,9],"ramp":-5,"snooze":0,"station":"broken"}],"snoozeId":9,"snoozeAt":5}"""
        assertEquals(
            Alarms(listOf(Alarm(1, 7, 5), Alarm(3, 8, 0, setOf(DayOfWeek.WEDNESDAY), rampSeconds = 0, snoozeMinutes = 1))),
            AlarmStorage.decode(text),
        )
    }

    @Test fun anUnreadableFileMeansNoAlarms() {
        assertEquals(Alarms(), AlarmStorage.decode("not json"))
        assertEquals(Alarms(), AlarmStorage.decode("null"))
    }
}
