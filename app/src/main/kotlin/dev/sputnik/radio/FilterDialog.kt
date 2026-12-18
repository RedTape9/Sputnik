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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal val rates = listOf(64, 96, 128, 192, 256, 320)
private val codecs = listOf("MP3", "AAC", "AAC+", "OPUS", "FLAC", "OGG")

@Composable
fun FilterDialog(initial: Filters, onApply: (Filters) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    val valid = (draft.minimum ?: 0) <= (draft.maximum ?: Int.MAX_VALUE)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filters)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Options(R.string.minimum, "min", rates, draft.minimum) { draft = draft.copy(minimum = it) }
                Options(R.string.maximum, "max", rates, draft.maximum) { draft = draft.copy(maximum = it) }
                if (!valid) Text(stringResource(R.string.range_error), color = MaterialTheme.colorScheme.error)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(draft.includeUnknown) { draft = draft.copy(includeUnknown = it) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(draft.includeUnknown, onCheckedChange = null)
                    Text(stringResource(R.string.unknown), Modifier.padding(start = 12.dp))
                }
                Options(R.string.codec, "codec", codecs, draft.codec) { draft = draft.copy(codec = it) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(draft) },
                enabled = valid,
                modifier = Modifier.testTag("apply"),
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = { onApply(Filters(query = initial.query)) }) {
                Text(stringResource(R.string.reset))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T : Any> Options(title: Int, key: String, values: List<T>, selected: T?, emptyLabel: Int = R.string.any, choose: (T?) -> Unit) {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(null) + values).forEach { value ->
            FilterChip(
                selected = value == selected,
                onClick = { choose(value) },
                label = { Text(value?.toString() ?: stringResource(emptyLabel)) },
                modifier = Modifier.testTag("$key-$value"),
            )
        }
    }
}
