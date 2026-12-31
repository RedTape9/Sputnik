package dev.sputnik.radio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Station lists in and out, and a backup file the listener keeps wherever they like. */
@Composable
internal fun TransferDialog(model: RadioModel, playback: Playback, files: FileAccess, command: (Command) -> Unit, texts: OwnTranscripts = NoOwnTranscripts, dismiss: () -> Unit) {
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var incoming by remember { mutableStateOf<String?>(null) }
    var withHistory by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val noList = stringResource(R.string.import_invalid)
    val noBackup = stringResource(R.string.backup_invalid)
    val restoredNote = stringResource(R.string.backup_restored)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.transfer)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                Text(stringResource(R.string.transfer_lists), fontWeight = FontWeight.Bold)
                Action(R.string.import_list, "importList") {
                    files.open { text ->
                        preview = model.preview(text)
                        note = if (preview == null) noList else null
                    }
                }
                Action(R.string.export_list, "exportList") {
                    val export = model.exportFavorites()
                    files.save("sputnik-favorites.m3u", export.text)
                    note = null
                }
                Text(stringResource(R.string.export_info), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.transfer_backup), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("backupHistory")
                        .toggleable(withHistory) { withHistory = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(withHistory, onCheckedChange = null)
                    Text(stringResource(R.string.backup_history), Modifier.padding(start = 12.dp))
                }
                Text(stringResource(R.string.backup_contents), style = MaterialTheme.typography.bodySmall)
                Action(R.string.backup_create, "createBackup") {
                    files.save("sputnik-backup.json", model.backup(playback.listened.takeIf { withHistory }, playback.profiles, playback.podcasts, playback.songs, texts.all()))
                    note = null
                }
                Action(R.string.backup_restore, "restoreBackup") {
                    files.open { text ->
                        val valid = BackupStorage.decode(text) != null
                        incoming = text.takeIf { valid }
                        note = if (valid) null else noBackup
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
    preview?.let { found ->
        ImportPreviewDialog(found, { model.addStations(found.stations); preview = null }) { preview = null }
    }
    incoming?.let { file ->
        fun apply(replace: Boolean) {
            model.restore(file, replace, playback.listened, playback.profiles, playback.podcasts, playback.songs, texts.all())?.let { restored ->
                restored.profiles?.let { command(Command.Network(it)) }
                restored.history?.let { command(Command.RestoreStations(it)) }
                restored.podcasts?.let { command(Command.RestorePodcasts(it)) }
                restored.songs?.let { command(Command.RestoreSongs(it)) }
                restored.texts?.let(texts::put)
                note = restoredNote
            }
            incoming = null
        }
        AlertDialog(
            onDismissRequest = { incoming = null },
            title = { Text(stringResource(R.string.backup_restore)) },
            text = { Text(stringResource(R.string.backup_choice)) },
            confirmButton = {
                Button(onClick = { apply(replace = false) }, modifier = Modifier.testTag("restoreMerge")) {
                    Text(stringResource(R.string.backup_merge))
                }
            },
            dismissButton = {
                TextButton(onClick = { apply(replace = true) }, modifier = Modifier.testTag("restoreReplace")) {
                    Text(stringResource(R.string.backup_replace))
                }
            },
        )
    }
}

@Composable
private fun Action(label: Int, tag: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(stringResource(label)) }
}

private const val PREVIEW_ROWS = 30

@Composable
private fun ImportPreviewDialog(preview: ImportPreview, confirm: () -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.import_list)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    pluralStringResource(R.plurals.import_new, preview.stations.size, preview.stations.size) + " · " +
                        stringResource(R.string.import_skipped, preview.duplicates, preview.rejected),
                    fontWeight = FontWeight.Bold,
                )
                preview.stations.take(PREVIEW_ROWS).forEach { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (preview.stations.size > PREVIEW_ROWS) Text("…")
            }
        },
        confirmButton = {
            Button(onClick = confirm, enabled = preview.stations.isNotEmpty(), modifier = Modifier.testTag("confirmImport")) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
