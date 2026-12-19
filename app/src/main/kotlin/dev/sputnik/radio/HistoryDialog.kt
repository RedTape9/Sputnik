package dev.sputnik.radio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** The listener sees what is stored about their listening and can remove entries, all of it, or stop recording. */
@Composable
internal fun HistoryDialog(
    history: ListeningHistory,
    command: (Command) -> Unit,
    today: Long = LocalDate.now().toEpochDay(),
    dismiss: () -> Unit,
) {
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    var query by remember { mutableStateOf("") }
    // What is deleted here cannot be brought back, so it is asked for twice.
    var clearing by remember { mutableStateOf<Command?>(null) }
    clearing?.let { pending ->
        AlertDialog(
            onDismissRequest = { clearing = null },
            title = { Text(stringResource(if (pending == Command.ClearStatistics) R.string.clear_statistics_question else R.string.clear_history_question)) },
            text = { Text(stringResource(R.string.cannot_undo)) },
            confirmButton = {
                TextButton(onClick = { command(pending); clearing = null }, modifier = Modifier.testTag("confirmClear")) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { clearing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.history)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("recordHistory")
                        .toggleable(history.enabled) { command(Command.RecordStations(it)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.record_history), Modifier.weight(1f))
                    Switch(checked = history.enabled, onCheckedChange = null)
                }
                Text(stringResource(R.string.history_info), style = MaterialTheme.typography.bodySmall)
                Statistics(history.stats, today) { clearing = Command.ClearStatistics }
                if (history.entries.isEmpty()) Text(stringResource(R.string.no_tracks), Modifier.padding(top = 12.dp))
                if (history.entries.size > 1) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text(stringResource(R.string.search_history)) },
                        modifier = Modifier.fillMaxWidth().testTag("historySearch"),
                    )
                }
                history.search(query).forEach { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StationAvatar(entry.station, 40.dp, RoundedCornerShape(12.dp), MaterialTheme.typography.labelLarge)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(entry.station.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(time.format(Date(entry.at)), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { command(Command.ForgetStation(entry.station.id)) }) {
                            Icon(Icons.Default.Clear, stringResource(R.string.forget_station, entry.station.name))
                        }
                    }
                }
                if (history.entries.isNotEmpty()) {
                    TextButton(onClick = { clearing = Command.ClearStations }, modifier = Modifier.testTag("clearHistory")) {
                        Text(stringResource(R.string.clear_history))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}

private const val TOP_STATIONS = 5
private const val TOP_GENRES = 3

/** Listening time for the last week or month. Hidden until there is something to show. */
@Composable
private fun Statistics(stats: ListeningStats, today: Long, clear: () -> Unit) {
    if (stats.heard.isEmpty()) return
    var month by remember { mutableStateOf(false) }
    val summary = stats.summary(if (month) Period.Month else Period.Week, today)
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.statistics), style = MaterialTheme.typography.titleMedium)
        Segments(
            stringResource(R.string.last_week), stringResource(R.string.last_month), month,
            tags = "statsWeek" to "statsMonth",
        ) { month = it }
        Text(stringResource(R.string.listened_total, duration(summary.total)), Modifier.testTag("statsTotal"))
        summary.stations.take(TOP_STATIONS).forEach { station ->
            Row(Modifier.testTag("statsStation")) {
                Text(station.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(duration(station.millis), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (summary.genres.isNotEmpty()) {
            Text(
                stringResource(R.string.top_genres, summary.genres.take(TOP_GENRES).joinToString(", ") { it.name }),
                Modifier.testTag("statsGenres"), style = MaterialTheme.typography.bodyMedium,
            )
        }
        TextButton(onClick = clear, modifier = Modifier.testTag("clearStatistics")) {
            Text(stringResource(R.string.clear_statistics))
        }
    }
}

@Composable
private fun duration(millis: Long): String {
    val minutes = millis / 60_000
    return if (minutes < 60) stringResource(R.string.duration_minutes, minutes.toInt())
    else stringResource(R.string.duration_hours, (minutes / 60).toInt(), (minutes % 60).toInt())
}
