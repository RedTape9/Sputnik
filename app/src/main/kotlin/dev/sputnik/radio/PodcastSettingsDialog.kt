package dev.sputnik.radio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/**
 * Opens Android's folder chooser. The listener grants exactly one folder; the grant is kept so that
 * episodes saved there still play after a restart. No storage permission is involved.
 */
@Composable
internal fun rememberFolderPicker(picked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val kept = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.isSuccess
            if (kept) picked(uri.toString())
        }
    }
    return { runCatching { chooser.launch(null) } }
}

/** Asks for the permission to show notifications where Android wants it asked; [answer] hears whether they may be shown. */
@Composable
internal fun rememberNotificationAsk(answer: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), answer)
    return {
        val missing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (missing) runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }.onFailure { answer(false) } else answer(true)
    }
}

/** What the listener decides about podcasts: where saved episodes go, and whether new episodes are announced. */
@Composable
internal fun PodcastSettingsDialog(
    place: DownloadPlace,
    news: NewsSwitch,
    transcripts: OwnTranscripts = NoOwnTranscripts,
    picker: @Composable ((String) -> Unit) -> (() -> Unit) = { rememberFolderPicker(it) },
    asker: @Composable ((Boolean) -> Unit) -> (() -> Unit) = { rememberNotificationAsk(it) },
    dismiss: () -> Unit,
) {
    var changes by remember { mutableStateOf(0) }
    val folder = remember(changes) { place.folderName }
    val announcing = remember(changes) { news.news }
    var refused by remember { mutableStateOf(false) }
    val choose = picker { place.folder = it; changes++ }
    val allow = asker { granted ->
        news.news = granted
        refused = !granted
        changes++
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.podcasts)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.download_folder), fontWeight = FontWeight.Bold)
                Text(
                    folder ?: stringResource(R.string.download_folder_app), Modifier.testTag("downloadFolder"),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(if (folder == null) R.string.download_folder_app_info else R.string.download_folder_own_info),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = choose, modifier = Modifier.fillMaxWidth().testTag("chooseFolder")) { Text(stringResource(R.string.download_folder_choose)) }
                if (folder != null) {
                    TextButton(onClick = { place.folder = null; changes++ }, modifier = Modifier.heightIn(min = 48.dp).testTag("resetFolder")) {
                        Text(stringResource(R.string.download_folder_reset))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)
                        .toggleable(announcing, role = Role.Switch) { on ->
                            if (on) allow() else { news.news = false; refused = false; changes++ }
                        }.testTag("episodeNews"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.news_switch), Modifier.weight(1f).padding(end = 12.dp), fontWeight = FontWeight.Bold)
                    Switch(checked = announcing, onCheckedChange = null)
                }
                Text(stringResource(R.string.news_info), style = MaterialTheme.typography.bodySmall)
                var forgetting by remember { mutableStateOf(false) }
                if (forgetting) AlertDialog(
                    onDismissRequest = { forgetting = false },
                    title = { Text(stringResource(R.string.speech_models_question)) },
                    text = { Text(stringResource(R.string.speech_models_again)) },
                    confirmButton = {
                        TextButton(onClick = { forgetting = false; transcripts.forgetModels(); changes++ }, modifier = Modifier.testTag("confirmForgetModels")) {
                            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.cancel)) } },
                )
                val taken = remember(changes) { transcripts.modelBytes() }
                if (taken > 0) {
                    Text(stringResource(R.string.speech_models), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.speech_models_size, (taken + 999_999) / 1_000_000), Modifier.testTag("speechModels"), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { forgetting = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("forgetModels")) {
                        Text(stringResource(R.string.speech_models_delete))
                    }
                }
                if (refused) Text(stringResource(R.string.news_refused), Modifier.testTag("newsRefused"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("podcastSettingsClose")) { Text(stringResource(R.string.close)) } },
    )
}
