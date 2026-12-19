package dev.sputnik.radio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal val rates = listOf(64, 96, 128, 192, 256, 320)
private val knownCodecs = listOf("MP3", "AAC", "AAC+", "OPUS", "FLAC", "OGG")

@Composable
fun FilterDialog(initial: Filters, facets: Facets, onApply: (Filters) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    val valid = (draft.minimum ?: 0) <= (draft.maximum ?: Int.MAX_VALUE)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filters)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Options(R.string.minimum, "min", rates, draft.minimum) { draft = draft.copy(minimum = it) }
                OwnRate("min-custom", draft.minimum) { draft = draft.copy(minimum = it) }
                Options(R.string.maximum, "max", rates, draft.maximum) { draft = draft.copy(maximum = it) }
                OwnRate("max-custom", draft.maximum) { draft = draft.copy(maximum = it) }
                if (!valid) Text(stringResource(R.string.range_error), color = MaterialTheme.colorScheme.error)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(draft.includeUnknown) { draft = draft.copy(includeUnknown = it) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(draft.includeUnknown, onCheckedChange = null)
                    Text(stringResource(R.string.unknown), Modifier.padding(start = 12.dp))
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkedOnly")
                        .toggleable(draft.checkedOnly) { draft = draft.copy(checkedOnly = it) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(draft.checkedOnly, onCheckedChange = null)
                    Text(stringResource(R.string.checked_only), Modifier.padding(start = 12.dp))
                }
                val codecs = (knownCodecs + facets.codecs).distinct()
                Choices(R.string.codec, "codec", codecs, draft.codecs) { draft = draft.copy(codecs = it) }
                Options(R.string.delivery, "hls", listOf(false, true), draft.hls, label = { deliveryLabel(it) }) {
                    draft = draft.copy(hls = it)
                }
                Choices(R.string.filter_country, "country", facets.countries, draft.countries) {
                    draft = draft.copy(countries = it)
                }
                Choices(R.string.filter_language, "language", facets.languages, draft.languages) {
                    draft = draft.copy(languages = it)
                }
                Choices(R.string.filter_genre, "genre", facets.tags.take(MAX_GENRES), draft.tags) {
                    draft = draft.copy(tags = it)
                }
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
            TextButton(onClick = { onApply(initial.cleared()) }) {
                Text(stringResource(R.string.reset))
            }
        },
    )
}

private const val HIGHEST_RATE = 9999

/** Any bound between the quick values; the field stays empty while one of the chips is chosen. */
@Composable
private fun OwnRate(tag: String, value: Int?, choose: (Int?) -> Unit) {
    OutlinedTextField(
        value = value?.takeUnless { it in rates }?.toString().orEmpty(),
        onValueChange = { text -> if (text.all(Char::isDigit)) choose(text.toIntOrNull()?.coerceAtMost(HIGHEST_RATE)) },
        label = { Text(stringResource(R.string.own_rate)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.padding(bottom = 8.dp).testTag(tag),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T : Any> Options(
    title: Int,
    key: String,
    values: List<T>,
    selected: T?,
    emptyLabel: Int = R.string.any,
    label: @Composable (T) -> String = { it.toString() },
    choose: (T?) -> Unit,
) {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(null) + values).forEach { value ->
            FilterChip(
                selected = value == selected,
                onClick = { choose(value) },
                label = { Text(value?.let { label(it) } ?: stringResource(emptyLabel)) },
                modifier = Modifier.testTag("$key-$value"),
            )
        }
    }
}

private const val MAX_GENRES = 40

@Composable
private fun deliveryLabel(hls: Boolean) = if (hls) "HLS" else stringResource(R.string.direct)

/** Several values of one group may be selected. A group without provider data is not shown. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(title: Int, key: String, values: List<String>, selected: Set<String>, choose: (Set<String>) -> Unit) {
    if (values.isEmpty()) return
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            FilterChip(
                selected = value in selected,
                onClick = { choose(if (value in selected) selected - value else selected + value) },
                label = { Text(value) },
                modifier = Modifier.testTag("$key-$value"),
            )
        }
    }
}
