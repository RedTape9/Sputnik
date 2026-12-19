package dev.sputnik.radio

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow

const val RING = "dev.sputnik.radio.RING"
const val ALARM_ID = "alarm"
const val ALARM_STOP = "dev.sputnik.radio.ALARM_STOP"
const val ALARM_SNOOZE = "dev.sputnik.radio.ALARM_SNOOZE"
const val ALARM_KEEP = "dev.sputnik.radio.ALARM_KEEP"
const val SHOW_ALARM = "dev.sputnik.radio.SHOW_ALARM"

interface AlarmBook {
    var alarms: Alarms
}

class LocalAlarms(context: Context) : AlarmBook {
    private val preferences = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    override var alarms: Alarms
        get() = AlarmStorage.decode(preferences.getString("alarms", null) ?: "null")
        set(value) = preferences.edit { putString("alarms", AlarmStorage.encode(value)) }
}

/** What the running alarm and the screens tell each other inside the app. */
object AlarmLink {
    val ringing = MutableStateFlow<Int?>(null)
    var control: ((String) -> Unit)? = null
}

/** Hands the single next ring time to the system. Call it after every change to alarms, clock, zone or permission. */
class AlarmScheduler(
    private val context: Context,
    private val book: AlarmBook = LocalAlarms(context),
    private val now: () -> Instant = Instant::now,
) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    /** False when the system only grants an approximate time; the alarm may then ring late. */
    val exact: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    private fun ring(id: Int) = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlarmReceiver::class.java).setAction(RING).putExtra(ALARM_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun next(): Due? = book.alarms.next(now(), ZoneId.systemDefault())

    fun schedule(): Due? {
        val due = next()
        if (due == null) {
            manager.cancel(ring(0))
            return null
        }
        val at = due.at.toEpochMilli()
        val show = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // The permission can be withdrawn between the check and the call; an approximate alarm is better than none.
        val set = exact && runCatching { manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), ring(due.alarm.id)) }.isSuccess
        if (!set) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring(due.alarm.id))
        return due
    }
}

/** Receives the ring time and the buttons of the alarm notification. Reachable only from inside the app. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val action = intent.action) {
            RING -> AlarmService.ring(context, intent.getIntExtra(ALARM_ID, 0))
            ALARM_STOP, ALARM_SNOOZE, ALARM_KEEP -> AlarmLink.control?.invoke(action)
        }
    }
}

/** After a restart, an update, a new time zone, a changed clock or a changed permission the ring time is set again. */
class ClockChanges : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler(context.applicationContext).schedule()
    }
}
