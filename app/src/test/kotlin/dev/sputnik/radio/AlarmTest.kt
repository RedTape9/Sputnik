package dev.sputnik.radio

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class AlarmTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val manager get() = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val stream = Stream("https://a.example/live.mp3", "MP3", 128)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(stream))
    private val now = Instant.parse("2026-12-21T05:00:00Z")
    private fun book(vararg alarms: Alarm) = LocalAlarms(context).apply { this.alarms = alarms.fold(Alarms()) { all, alarm -> all.save(alarm) } }
    private fun localTime(hour: Int) = now.atZone(ZoneId.systemDefault()).withHour(hour).withMinute(0).toInstant()

    @org.junit.Before fun allowExact() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    @After fun reset() {
        AlarmLink.ringing.value = null
        AlarmLink.control = null
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test fun theEarliestAlarmIsHandedToTheSystemAsAnAlarmClock() {
        val hour = now.atZone(ZoneId.systemDefault()).hour
        val book = book(Alarm(hour = (hour + 3) % 24, minute = 0), Alarm(hour = (hour + 1) % 24, minute = 0))
        val due = AlarmScheduler(context, book) { now }.schedule()!!
        assertEquals(2, due.alarm.id)
        val scheduled = manager.scheduledAlarms.single()
        assertEquals(due.at.toEpochMilli(), scheduled.triggerAtMs)
        assertEquals(due.at.toEpochMilli(), scheduled.alarmClockInfo?.triggerTime)
        assertEquals(due.at.toEpochMilli(), localTime((hour + 1) % 24).let { if (it > now) it else it.plusSeconds(86_400) }.toEpochMilli())
    }

    @Test fun removingTheLastAlarmCancelsWhatWasScheduled() {
        val book = book(Alarm(hour = 7, minute = 0))
        val scheduler = AlarmScheduler(context, book) { now }
        scheduler.schedule()
        book.alarms = book.alarms.remove(1)
        assertNull(scheduler.schedule())
        assertTrue(manager.scheduledAlarms.isEmpty())
    }

    @Test fun withoutPermissionForExactAlarmsAnApproximateOneIsStillSetAndSaidToBeInexact() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val scheduler = AlarmScheduler(context, book(Alarm(hour = 7, minute = 0))) { now }
        assertFalse(scheduler.exact)
        scheduler.schedule()
        assertNull(manager.scheduledAlarms.single().alarmClockInfo)
    }

    @Test fun afterARestartOrAClockChangeTheAlarmIsScheduledAgain() {
        book(Alarm(hour = 7, minute = 0, days = DayOfWeek.entries.toSet()))
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)) {
            manager.scheduledAlarms.toList().forEach { context.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
            ClockChanges().onReceive(context, Intent(action))
            assertEquals(action, 1, manager.scheduledAlarms.size)
        }
    }

    private fun ringing(alarm: Alarm) = Robolectric.buildService(AlarmService::class.java, Intent().putExtra(ALARM_ID, alarm.id)).create().startCommand(0, 1)

    @Test fun aRingingOneTimeAlarmShowsItsButtonsAndSwitchesItselfOff() {
        val book = book(Alarm(hour = 7, minute = 0, station = jazz))
        val service = ringing(book.alarms[1]!!)
        assertEquals(1, AlarmLink.ringing.value)
        assertFalse(LocalAlarms(context).alarms[1]!!.enabled)
        val shown = shadowOf(service.get()).lastForegroundNotification
        assertEquals(listOf("Stop", "Snooze", "Keep listening"), shown.actions.map { it.title.toString() })
        AlarmReceiver().onReceive(context, Intent(ALARM_STOP))
        assertNull(AlarmLink.ringing.value)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertNull(LocalAlarms(context).alarms.snoozed)
    }

    @Test fun snoozingSchedulesTheSameAlarmAgainAfterItsInterval() {
        val book = book(Alarm(hour = 7, minute = 0, days = setOf(DayOfWeek.MONDAY), snoozeMinutes = 5))
        ringing(book.alarms[1]!!)
        val before = System.currentTimeMillis()
        AlarmReceiver().onReceive(context, Intent(ALARM_SNOOZE))
        val snoozed = LocalAlarms(context).alarms.snoozed!!
        assertEquals(1, snoozed.alarmId)
        assertTrue(snoozed.at.toEpochMilli() - before in 299_000..301_000)
        assertTrue(manager.scheduledAlarms.any { it.triggerAtMs == snoozed.at.toEpochMilli() })
    }

    @Test fun withoutAReachableStationTheLocalSignalTakesOverAfterTheGracePeriod() {
        val book = book(Alarm(hour = 7, minute = 0, station = jazz))
        val service = ringing(book.alarms[1]!!).get()
        shadowOf(context.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(16))
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(RingSound.Signal, service.sound)
        AlarmReceiver().onReceive(context, Intent(ALARM_KEEP))
        assertEquals(RingSound.Silent, service.sound)
    }

    @Test fun anAlarmThatNoLongerExistsDoesNotRing() {
        val service = Robolectric.buildService(AlarmService::class.java, Intent().putExtra(ALARM_ID, 42)).create().startCommand(0, 1)
        assertNull(AlarmLink.ringing.value)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    private fun radio(player: ExoPlayer, clock: () -> Long) =
        RadioPlayer(player, ListeningPreferences(context), LocalTracks(context), LocalListening(context), clock) { clock() }

    @Test fun wakingStartsQuietlyGrowsLouderAndEndsAfterTheScheduledTime() {
        val player = ExoPlayer.Builder(context).build()
        var time = 0L
        val radio = radio(player) { time }
        radio.connectionChanged(Connection(true))
        radio.wake(listOf(jazz), jazz, rampSeconds = 30, stopAfterMinutes = 30)
        assertEquals(0.1f, player.volume, 0.001f)
        time = 15_000
        radio.tick()
        assertEquals(0.55f, player.volume, 0.001f)
        time = 31_000
        radio.tick()
        assertEquals(1f, player.volume, 0f)
        time = 30 * 60_000L + 1
        radio.tick()
        assertNull(radio.state.value.station)
        radio.release()
        player.release()
    }

    @Test fun afterTheAlarmWasStoppedALateConnectionDoesNotBringTheRadioBack() {
        val player = ExoPlayer.Builder(context).build()
        val radio = radio(player) { 0L }
        radio.wake(listOf(jazz), jazz, rampSeconds = 0, stopAfterMinutes = null)
        radio.command(Command.Stop)
        radio.connectionChanged(Connection(true))
        radio.tick()
        assertNull(radio.state.value.station)
        assertFalse(radio.state.value.active)
        assertEquals(0, player.mediaItemCount)
        radio.release()
        player.release()
    }

    private class FakeAlarms(override val exact: Boolean = true) : AlarmCenter {
        override val alarms = MutableStateFlow(Alarms())
        override val ringing = MutableStateFlow<Int?>(null)
        val controls = mutableListOf<String>()
        val tested = mutableListOf<Int>()
        var asked = false
        override fun next(): Due? = alarms.value.next(Instant.parse("2026-12-21T05:00:00Z"), ZoneId.of("UTC"))
        override fun save(alarm: Alarm) { alarms.value = alarms.value.save(alarm) }
        override fun remove(id: Int) { alarms.value = alarms.value.remove(id) }
        override fun enable(id: Int, enabled: Boolean) { alarms.value = alarms.value.enable(id, enabled) }
        override fun test(id: Int) { tested += id }
        override fun control(action: String) { controls += action }
        override fun allowExact() { asked = true }
    }

    @Test fun anAlarmIsCreatedWithWeekdaysStationAndEndAndCanBeSwitchedOff() {
        val center = FakeAlarms()
        compose.setContent { AlarmDialog(center, listOf(jazz)) {} }
        compose.onNodeWithText("No alarms yet.").assertExists()
        compose.onNodeWithTag("addAlarm").performClick()
        compose.onNodeWithTag("day-1").performScrollTo().performClick()
        compose.onNodeWithTag("day-5").performScrollTo().performClick()
        compose.onNodeWithTag("alarmStation").performScrollTo().performClick()
        compose.onNodeWithTag("alarmStation-a").performClick()
        compose.onNodeWithTag("ramp-60").performScrollTo().performClick()
        compose.onNodeWithTag("snooze-5").performScrollTo().performClick()
        compose.onNodeWithTag("end-30").performScrollTo().performClick()
        compose.onNodeWithTag("saveAlarm").performClick()
        val saved = Alarm(1, 7, 0, setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), jazz, rampSeconds = 60, snoozeMinutes = 5, stopAfterMinutes = 30)
        assertEquals(listOf(saved), center.alarms.value.items)
        compose.onNodeWithText("07:00").assertExists()
        compose.onNodeWithTag("nextAlarm").assertExists()
        compose.onNodeWithTag("inexact").assertDoesNotExist()
        compose.onNodeWithTag("alarm-switch-1").performClick()
        assertFalse(center.alarms.value[1]!!.enabled)
    }

    @Test fun aSavedAlarmCanBeTestedAndDeleted() {
        val center = FakeAlarms().apply { save(Alarm(hour = 6, minute = 30)) }
        compose.setContent { AlarmDialog(center, emptyList()) {} }
        compose.onNodeWithTag("alarm-1").performClick()
        compose.onNodeWithTag("testAlarm").performScrollTo().performClick()
        assertEquals(listOf(1), center.tested)
        compose.onNodeWithTag("alarm-1").performClick()
        compose.onNodeWithTag("deleteAlarm").performScrollTo().performClick()
        assertTrue(center.alarms.value.items.isEmpty())
    }

    @Test fun whenExactAlarmsAreForbiddenNoAccuracyIsPromisedAndTheSettingIsOffered() {
        val center = FakeAlarms(exact = false)
        compose.setContent { AlarmDialog(center, emptyList()) {} }
        compose.onNodeWithTag("inexact").performScrollTo().assertTextContains("may ring this alarm late", substring = true)
        compose.onNodeWithTag("allowExact").performScrollTo().performClick()
        assertTrue(center.asked)
    }

    @Test fun whileRingingTheAppOffersStopSnoozeAndKeepListening() {
        val center = FakeAlarms()
        compose.setContent { RingingDialog(center) }
        compose.onNodeWithTag("alarmStop").assertDoesNotExist()
        center.ringing.value = 1
        compose.onNodeWithTag("alarmSnooze").performClick()
        compose.onNodeWithTag("alarmKeep").performClick()
        compose.onNodeWithTag("alarmStop").performClick()
        assertEquals(listOf(ALARM_SNOOZE, ALARM_KEEP, ALARM_STOP), center.controls)
    }

    @Test fun alarmsAreReachedFromTheSettingsMenu() {
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), listOf(jazz), kotlinx.coroutines.Dispatchers.Unconfined)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, alarms = FakeAlarms()) }
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag("alarms").performScrollTo().performClick()
        compose.onNodeWithTag("addAlarm").assertExists()
    }
}
