package dev.sputnik.radio

import androidx.compose.ui.platform.LocalConfiguration
import java.time.LocalDate
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import java.util.Locale

@Composable
internal fun NetworkDialog(
    profiles: Profiles,
    buffer: BufferProfile,
    save: (Profiles, BufferProfile) -> Unit,
    data: DataUse = DataUse(),
    command: (Command) -> Unit = {},
    today: Long = LocalDate.now().toEpochDay(),
    dismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(profiles) }
    var buffering by remember { mutableStateOf(buffer) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.network)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Toggle(R.string.wifi_only, draft.wifiOnly) { draft = draft.copy(wifiOnly = it) }
                Toggle(R.string.no_roaming, draft.blockRoaming) { draft = draft.copy(blockRoaming = it) }
                ProfileEditor(R.string.wifi, "wifi", draft.wifi) { draft = draft.copy(wifi = it) }
                ProfileEditor(R.string.mobile, "mobile", draft.mobile) { draft = draft.copy(mobile = it) }
                Text(stringResource(R.string.profile_info), style = MaterialTheme.typography.bodySmall)
                BufferEditor(buffering) { buffering = it }
                DataSection(data, today, command)
            }
        },
        confirmButton = {
            Button(onClick = { save(draft, buffering) }, modifier = Modifier.testTag("saveNetwork")) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Toggle(label: Int, checked: Boolean, tag: String = "", change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag).toggleable(checked, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

private val limits = listOf(500, 1000, 2000, 5000)

@Composable
private fun megabytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    val locale = LocalConfiguration.current.locales[0]
    return if (mb >= 1000) stringResource(R.string.gigabytes, String.format(locale, "%.1f", mb / 1024))
    else stringResource(R.string.megabytes, String.format(locale, "%.0f", mb))
}

@Composable
private fun limitLabel(mb: Int): String = megabytes(mb * 1024L * 1024L)

/** Counters and the monthly limit take effect at once; they are not part of the draft above. */
@Composable
private fun DataSection(data: DataUse, today: Long, command: (Command) -> Unit) {
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Text(stringResource(R.string.data_use), style = MaterialTheme.typography.titleMedium)
    val day = data.today(today)
    val month = data.month(today)
    Text(stringResource(R.string.data_today, megabytes(day.wifi), megabytes(day.mobile)), Modifier.testTag("dataToday"))
    Text(stringResource(R.string.data_month, megabytes(month.wifi), megabytes(month.mobile)), Modifier.testTag("dataMonth"))
    if (data.exceeded(today)) {
        Text(stringResource(R.string.data_limit_passed), Modifier.testTag("dataOver"), color = MaterialTheme.colorScheme.error)
    }
    Options(R.string.data_limit, "dataLimit", limits, data.limitMb, R.string.no_limit, { limitLabel(it) }) {
        command(Command.DataLimit(it, data.atLimit))
    }
    if (data.limitMb != null) {
        Toggle(R.string.data_stop, data.atLimit == AtLimit.Stop, "dataStop") {
            command(Command.DataLimit(data.limitMb, if (it) AtLimit.Stop else AtLimit.Warn))
        }
    }
    TextButton(onClick = { command(Command.ResetData) }, modifier = Modifier.testTag("resetData")) {
        Text(stringResource(R.string.data_reset))
    }
    Text(stringResource(R.string.data_info), style = MaterialTheme.typography.bodySmall)
}

private val BufferProfile.label get() = when (this) {
    BufferProfile.FastStart -> R.string.buffer_fast
    BufferProfile.Normal -> R.string.buffer_normal
    BufferProfile.Unstable -> R.string.buffer_unstable
}

/** One choice out of three, with the cost of a larger buffer spelled out. */
@Composable
private fun BufferEditor(chosen: BufferProfile, choose: (BufferProfile) -> Unit) {
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Text(stringResource(R.string.buffering_title), style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup()) {
        BufferProfile.entries.forEach { profile ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("buffer-${profile.name}")
                    .selectable(profile == chosen, role = Role.RadioButton) { choose(profile) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = profile == chosen, onClick = null)
                Text(stringResource(profile.label), Modifier.padding(start = 12.dp))
            }
        }
    }
    Text(stringResource(R.string.buffering_info), style = MaterialTheme.typography.bodySmall)
}

internal val Mode.label get() = when (this) {
    Mode.AUTO -> R.string.auto
    Mode.BEST -> R.string.best
    Mode.ECONOMY -> R.string.economy
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditor(title: Int, key: String, profile: Profile, update: (Profile) -> Unit) {
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Mode.entries.forEach { mode ->
            FilterChip(
                selected = mode == profile.mode,
                onClick = { update(profile.copy(mode = mode)) },
                label = { Text(stringResource(mode.label)) },
            )
        }
    }
    Options(R.string.maximum_kbps, key, rates, profile.limit, R.string.no_limit) {
        update(profile.copy(limit = it))
    }
}

internal fun countdownLabel(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepDialog(remaining: Long?, action: (Command) -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    var custom by remember { mutableStateOf("") }
    val minutes = custom.toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.sleep)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (remaining != null) {
                    Text(countdownLabel(remaining), style = MaterialTheme.typography.headlineMedium)
                    TextButton(onClick = { action(Command.Extend) }) { Text(stringResource(R.string.extend)) }
                    TextButton(onClick = { action(Command.CancelSleep) }) {
                        Text(stringResource(R.string.cancel_sleep))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60).forEach { value ->
                        OutlinedButton(
                            onClick = { action(Command.Sleep(value * 60_000L)) },
                            modifier = Modifier.testTag("sleep-$value"),
                        ) { Text("$value min") }
                    }
                }
                OutlinedTextField(
                    value = custom,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) custom = it },
                    label = { Text(stringResource(R.string.minutes) + " (1–1440)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = custom.isNotEmpty() && minutes !in 1..1440,
                    singleLine = true,
                )
                TextButton(onClick = {
                    val time = ZonedDateTime.now().plusMinutes(30)
                    TimePickerDialog(context, { _, h, m ->
                        action(Command.Sleep(delayUntil(ZonedDateTime.now(), h, m)))
                    }, time.hour, time.minute, DateFormat.is24HourFormat(context)).show()
                }) { Text(stringResource(R.string.clock)) }
                Text(stringResource(R.string.timer_fade), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(enabled = minutes in 1..1440, onClick = { action(Command.Sleep(minutes * 60_000L)) }) {
                Text(stringResource(R.string.timer_start))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
