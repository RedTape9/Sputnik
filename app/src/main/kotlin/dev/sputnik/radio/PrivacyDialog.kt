package dev.sputnik.radio

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Says which servers the app talks to and lets every kind of stored data be removed on its own. */
@Composable
internal fun PrivacyDialog(
    clearSearches: () -> Unit,
    clearCatalog: () -> Unit,
    clearFavorites: () -> Unit,
    command: (Command) -> Unit,
    personal: Boolean = true,
    setPersonal: (Boolean) -> Unit = {},
    hidden: List<Station> = emptyList(),
    unhide: (String) -> Unit = {},
    dismiss: () -> Unit,
) {
    var confirmFavorites by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.privacy)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.privacy_local))
                Text(stringResource(R.string.privacy_network_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.privacy_network), style = MaterialTheme.typography.bodyMedium)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("personalPicks").toggleable(personal, onValueChange = setPersonal),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.personal_picks), Modifier.weight(1f))
                    Switch(checked = personal, onCheckedChange = null)
                }
                if (hidden.isNotEmpty()) {
                    Text(stringResource(R.string.hidden_stations), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                    hidden.forEach { station ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(station.name, Modifier.weight(1f), maxLines = 1)
                            TextButton(onClick = { unhide(station.id) }, modifier = Modifier.testTag("unhide-${station.id}")) {
                                Text(stringResource(R.string.unhide_station))
                            }
                        }
                    }
                }
                Text(stringResource(R.string.privacy_delete_title), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                Removal(R.string.clear_recents, "clearSearches", clearSearches)
                Removal(R.string.clear_catalog, "clearCatalog", clearCatalog)
                Removal(R.string.clear_listening, "clearListening") { command(Command.ClearStations) }
                Removal(R.string.clear_songs, "clearSongs") { command(Command.ClearTracks) }
                Removal(R.string.clear_favorites, "clearFavorites") { confirmFavorites = true }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
    if (confirmFavorites) {
        AlertDialog(
            onDismissRequest = { confirmFavorites = false },
            title = { Text(stringResource(R.string.clear_favorites)) },
            text = { Text(stringResource(R.string.clear_favorites_warning)) },
            confirmButton = {
                Button(
                    onClick = { clearFavorites(); confirmFavorites = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirmClearFavorites"),
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmFavorites = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Removal(label: Int, tag: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(stringResource(label)) }
}
