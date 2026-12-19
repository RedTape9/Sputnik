package dev.sputnik.radio

import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(text: String, zone: ZoneId = berlin): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    @Test fun aOneTimeAlarmRingsTodayIfItsTimeIsStillAheadElseTomorrow() {
        val alarm = Alarm(hour = 7, minute = 30)
        assertEquals(at("2026-12-21T07:30"), alarm.next(at("2026-12-21T06:00"), berlin))
        assertEquals(at("2026-12-22T07:30"), alarm.next(at("2026-12-21T07:30"), berlin))
    }

    @Test fun weekdaysAreRespectedAcrossTheWeekBoundary() {
        val weekend = Alarm(hour = 9, minute = 0, days = setOf(SATURDAY, SUNDAY))
        assertEquals(at("2026-12-26T09:00"), weekend.next(at("2026-12-21T10:00"), berlin))
        val mondays = Alarm(hour = 6, minute = 0, days = setOf(MONDAY))
        assertEquals(at("2026-12-28T06:00"), mondays.next(at("2026-12-21T06:00"), berlin))
    }

    @Test fun aDisabledAlarmNeverRings() {
        assertNull(Alarm(enabled = false).next(at("2026-12-21T06:00"), berlin))
    }

    @Test fun whenClocksJumpForwardTheAlarmRingsAtTheFirstMinuteThatExists() {
        // 29 March 2026: 02:00 becomes 03:00 in Berlin, so 02:30 does not exist.
        assertEquals(at("2026-03-29T03:30"), Alarm(hour = 2, minute = 30).next(at("2026-03-28T12:00"), berlin))
    }

    @Test fun whenClocksFallBackARepeatedHourRingsOnlyOnce() {
        // 25 October 2026: 02:30 happens twice in Berlin.
        val alarm = Alarm(hour = 2, minute = 30, days = java.time.DayOfWeek.entries.toSet())
        val first = alarm.next(at("2026-10-24T12:00"), berlin)!!
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), first)
        assertEquals(at("2026-10-26T02:30"), alarm.next(first, berlin))
    }

    @Test fun afterATimeZoneChangeTheAlarmFollowsTheNewWallClock() {
        val alarm = Alarm(hour = 7, minute = 0)
        val now = at("2026-12-21T05:00")
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(at("2026-12-22T07:00", tokyo), alarm.next(now, tokyo))
    }

    @Test fun severalAlarmsGetTheirOwnNumbersAndTheEarliestIsDue() {
        val alarms = Alarms().save(Alarm(hour = 9, minute = 0)).save(Alarm(hour = 6, minute = 15)).save(Alarm(hour = 8, minute = 0, enabled = false))
        assertEquals(listOf(1, 2, 3), alarms.items.map { it.id })
        val due = alarms.next(at("2026-12-21T05:00"), berlin)!!
        assertEquals(2, due.alarm.id)
        assertEquals(at("2026-12-21T06:15"), due.at)
        assertEquals(1, alarms.remove(2).next(at("2026-12-21T05:00"), berlin)!!.alarm.id)
        assertNull(Alarms().next(at("2026-12-21T05:00"), berlin))
    }

    @Test fun editingKeepsTheNumberAndSwitchingOffSilencesTheAlarm() {
        val alarms = Alarms().save(Alarm(hour = 9, minute = 0))
        val edited = alarms.save(alarms[1]!!.copy(hour = 10))
        assertEquals(listOf(Alarm(id = 1, hour = 10, minute = 0)), edited.items)
        assertNull(edited.enable(1, false).next(at("2026-12-21T05:00"), berlin))
    }

    @Test fun aOneTimeAlarmSwitchesItselfOffAfterRingingAndARepeatingOneStaysOn() {
        val alarms = Alarms().save(Alarm(hour = 7, minute = 0)).save(Alarm(hour = 8, minute = 0, days = setOf(MONDAY)))
        val after = alarms.rang(1).rang(2)
        assertFalse(after[1]!!.enabled)
        assertTrue(after[2]!!.enabled)
    }

    @Test fun snoozeRingsAgainAfterTheChosenIntervalAndIsUsedUpByRinging() {
        val now = at("2026-12-21T07:00")
        val alarms = Alarms().save(Alarm(hour = 7, minute = 0, snoozeMinutes = 5)).rang(1).snooze(1, now)
        assertEquals(Due(alarms[1]!!, at("2026-12-21T07:05")), alarms.next(now, berlin))
        assertNull(alarms.rang(1).next(now, berlin))
    }

    @Test fun aSnoozeFromBeforeARestartThatAlreadyPassedDoesNotRingLate() {
        val alarms = Alarms().save(Alarm(hour = 7, minute = 0)).rang(1).snooze(1, at("2026-12-21T07:00"))
        assertNull(alarms.next(at("2026-12-21T09:00"), berlin))
        assertNull(alarms.remove(1).snoozed)
    }

    @Test fun radioGetsAGracePeriodThenTheLocalSignalTakesOver() {
        assertEquals(RingSound.Silent, ringSound(5_000, playing = false, online = true))
        assertEquals(RingSound.Signal, ringSound(15_000, playing = false, online = true))
        assertEquals(RingSound.Radio, ringSound(60_000, playing = true, online = true))
    }

    @Test fun withoutNetworkOrStationTheSignalSoundsAtOnce() {
        assertEquals(RingSound.Signal, ringSound(0, playing = false, online = false))
        assertEquals(RingSound.Signal, ringSound(0, playing = false, online = true, hasStation = false))
    }

    @Test fun volumeRisesFromQuietToFullOverTheRamp() {
        assertEquals(0.1f, rampVolume(0, 30), 0.001f)
        assertEquals(0.55f, rampVolume(15_000, 30), 0.001f)
        assertEquals(1f, rampVolume(30_000, 30), 0f)
        assertEquals(1f, rampVolume(0, 0), 0f)
    }
}
