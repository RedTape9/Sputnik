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
import java.util.Date

/** The listener sees what is stored about their listening and can remove entries, all of it, or stop recording. */
@Composable
internal fun HistoryDialog(history: ListeningHistory, command: (Command) -> Unit, dismiss: () -> Unit) {
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    var query by remember { mutableStateOf("") }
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
                    TextButton(onClick = { command(Command.ClearStations) }, modifier = Modifier.testTag("clearHistory")) {
                        Text(stringResource(R.string.clear_history))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}
