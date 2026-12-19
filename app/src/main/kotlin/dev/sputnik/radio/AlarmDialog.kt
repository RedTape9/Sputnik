package dev.sputnik.radio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Everything the alarm screens need from the device. */
interface AlarmCenter {
    val alarms: StateFlow<Alarms>
    val ringing: StateFlow<Int?>

    /** False when the system only grants approximate times. */
    val exact: Boolean
    fun next(): Due?
    fun save(alarm: Alarm)
    fun remove(id: Int)
    fun enable(id: Int, enabled: Boolean)
    fun test(id: Int)
    fun control(action: String)
    fun allowExact()
}

class DeviceAlarms(private val context: Context, private val askNotifications: () -> Unit = {}) : AlarmCenter {
    private val book = LocalAlarms(context)
    private val scheduler = AlarmScheduler(context, book)
    private val current = MutableStateFlow(book.alarms)
    override val alarms: StateFlow<Alarms> = current
    override val ringing: StateFlow<Int?> = AlarmLink.ringing
    override val exact get() = scheduler.exact

    private fun change(edit: (Alarms) -> Alarms) {
        // Read again first: a ringing alarm may have switched itself off in the meantime.
        book.alarms = edit(book.alarms)
        current.value = book.alarms
        scheduler.schedule()
    }

    override fun next(): Due? = scheduler.next()

    override fun save(alarm: Alarm) {
        change { it.save(alarm) }
        askNotifications()
    }

    override fun remove(id: Int) = change { it.remove(id) }
    override fun enable(id: Int, enabled: Boolean) = change { it.enable(id, enabled) }
    override fun test(id: Int) = AlarmService.ring(context, id)
    override fun control(action: String) {
        AlarmLink.control?.invoke(action)
        current.value = book.alarms
    }

    override fun allowExact() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val settings = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** The alarm shows its buttons in a notification, so saving one asks once for permission to show notifications. */
@Composable
internal fun rememberAlarmCenter(): AlarmCenter {
    val context = LocalContext.current.applicationContext
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return remember(context, permission) {
        DeviceAlarms(context) {
            val missing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (missing) runCatching { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
}

private fun DayOfWeek.short(): String = getDisplayName(TextStyle.SHORT, Locale.getDefault())

@Composable
private fun Alarm.daysLabel(): String = when (days.size) {
    0 -> stringResource(R.string.alarm_once)
    7 -> stringResource(R.string.alarm_daily)
    else -> days.sorted().joinToString(", ") { it.short() }
}

/** The list of alarms with what the system can and cannot promise. */
@Composable
internal fun AlarmDialog(center: AlarmCenter, stations: List<Station>, dismiss: () -> Unit) {
    val alarms by center.alarms.collectAsState()
    var editing by remember { mutableStateOf<Alarm?>(null) }
    // One dialog at a time: the editor takes the place of the list and gives it back afterwards.
    if (editing == null) AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.alarms)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alarms.items.isEmpty()) Text(stringResource(R.string.no_alarms))
                alarms.items.forEach { alarm ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { editing = alarm }.testTag("alarm-${alarm.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(alarmTime(alarm.hour, alarm.minute), style = MaterialTheme.typography.headlineSmall)
                            Text(
                                alarm.daysLabel() + " · " + (alarm.station?.name ?: stringResource(R.string.alarm_last_station)),
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = alarm.enabled, onCheckedChange = { center.enable(alarm.id, it) },
                            modifier = Modifier.testTag("alarm-switch-${alarm.id}"),
                        )
                    }
                }
                center.next()?.takeIf { alarms.items.isNotEmpty() }?.let { due ->
                    val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                        .format(due.at.atZone(ZoneId.systemDefault()))
                    Text(stringResource(R.string.alarm_next, time), Modifier.testTag("nextAlarm"))
                }
                OutlinedButton(onClick = { editing = Alarm() }, modifier = Modifier.fillMaxWidth().testTag("addAlarm")) {
                    Text(stringResource(R.string.add_alarm))
                }
                if (!center.exact) {
                    Text(stringResource(R.string.alarm_inexact), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("inexact"))
                    TextButton(onClick = center::allowExact, modifier = Modifier.testTag("allowExact")) {
                        Text(stringResource(R.string.alarm_allow_exact))
                    }
                }
                Text(stringResource(R.string.alarm_limits), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
    editing?.let { alarm ->
        AlarmEditor(
            alarm, stations,
            save = { center.save(it); editing = null },
            remove = { center.remove(alarm.id); editing = null },
            test = { center.test(alarm.id); editing = null },
            dismiss = { editing = null },
        )
    }
}

private val ramps = listOf(30, 60, 120)
private val snoozes = listOf(5, 10, 15)
private val endings = listOf(30, 60, 120)
private const val STATION_CHOICES = 30

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AlarmEditor(
    alarm: Alarm,
    stations: List<Station>,
    save: (Alarm) -> Unit,
    remove: () -> Unit,
    test: () -> Unit,
    dismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(alarm) }
    val time = rememberTimePickerState(alarm.hour, alarm.minute, DateFormat.is24HourFormat(LocalContext.current))
    var choosing by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (alarm.id == 0) R.string.add_alarm else R.string.alarm)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeInput(time, Modifier.testTag("alarmTime"))
                Text(stringResource(R.string.alarm_days), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in draft.days,
                            onClick = { draft = draft.copy(days = if (day in draft.days) draft.days - day else draft.days + day) },
                            label = { Text(day.short()) },
                            modifier = Modifier.testTag("day-${day.value}"),
                        )
                    }
                }
                Text(stringResource(R.string.alarm_station), style = MaterialTheme.typography.titleSmall)
                Box {
                    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().testTag("alarmStation")) {
                        Text(draft.station?.name ?: stringResource(R.string.alarm_last_station), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.alarm_last_station)) },
                            onClick = { draft = draft.copy(station = null); choosing = false },
                        )
                        stations.take(STATION_CHOICES).forEach { station ->
                            DropdownMenuItem(
                                text = { Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = { draft = draft.copy(station = station); choosing = false },
                                modifier = Modifier.testTag("alarmStation-${station.id}"),
                            )
                        }
                    }
                }
                Options(R.string.alarm_ramp, "ramp", ramps, draft.rampSeconds.takeIf { it > 0 }, R.string.alarm_ramp_none, { seconds(it) }) {
                    draft = draft.copy(rampSeconds = it ?: 0)
                }
                Text(stringResource(R.string.snooze), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    snoozes.forEach { value ->
                        FilterChip(
                            selected = value == draft.snoozeMinutes,
                            onClick = { draft = draft.copy(snoozeMinutes = value) },
                            label = { Text(minutes(value)) },
                            modifier = Modifier.testTag("snooze-$value"),
                        )
                    }
                }
                Options(R.string.alarm_end, "end", endings, draft.stopAfterMinutes, R.string.alarm_end_none, { minutes(it) }) {
                    draft = draft.copy(stopAfterMinutes = it)
                }
                if (alarm.id != 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = test, modifier = Modifier.testTag("testAlarm")) { Text(stringResource(R.string.alarm_test)) }
                        TextButton(onClick = remove, modifier = Modifier.testTag("deleteAlarm")) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { save(draft.copy(hour = time.hour, minute = time.minute, enabled = true)) },
                modifier = Modifier.testTag("saveAlarm"),
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun minutes(value: Int) = stringResource(R.string.duration_minutes, value)

@Composable
private fun seconds(value: Int) = stringResource(R.string.duration_seconds, value)

/** While an alarm rings, the app offers the same three ways out as the notification. */
@Composable
internal fun RingingDialog(center: AlarmCenter) {
    val ringing by center.ringing.collectAsState()
    if (ringing == null) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.alarm)) },
        text = { Text(stringResource(R.string.alarm_ringing)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                Button(onClick = { center.control(ALARM_KEEP) }, modifier = Modifier.testTag("alarmKeep")) {
                    Text(stringResource(R.string.keep_listening))
                }
                TextButton(onClick = { center.control(ALARM_SNOOZE) }, modifier = Modifier.testTag("alarmSnooze")) {
                    Text(stringResource(R.string.snooze))
                }
                TextButton(onClick = { center.control(ALARM_STOP) }, modifier = Modifier.testTag("alarmStop")) {
                    Text(stringResource(R.string.stop))
                }
            }
        },
    )
}
