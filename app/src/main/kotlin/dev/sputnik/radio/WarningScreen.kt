package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import java.io.IOException
import java.util.Date
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal var warningLoading: CoroutineDispatcher = Dispatchers.IO

private const val PORTAL = "https://warnung.bund.de"

@Composable
private fun language(): String = LocalConfiguration.current.locales[0].language

private fun Context.time(at: Long): String = "${DateFormat.getMediumDateFormat(this).format(Date(at))}, ${DateFormat.getTimeFormat(this).format(Date(at))}"

/** The gravest warning in one line at the top of the start page; everything else is a tap away. */
@Composable
internal fun WarningBanner(state: WarningState, modifier: Modifier = Modifier, open: () -> Unit) {
    val first = state.warnings.firstOrNull { !it.allClear } ?: return
    val colours = MaterialTheme.colorScheme
    val others = state.warnings.count { !it.allClear } - 1
    Surface(
        onClick = open, modifier = modifier.testTag("warningBanner").semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(16.dp),
        color = if (first.pressing) colours.errorContainer else colours.secondaryContainer,
        contentColor = if (first.pressing) colours.onErrorContainer else colours.onSecondaryContainer,
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.warning), null)
            Column(Modifier.weight(1f)) {
                Text(first.headline(language()), fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val more = if (others > 0) pluralStringResource(R.plurals.warnings_more, others, others) else null
                Text(listOfNotNull(state.district?.name, more).joinToString(", "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Choosing the district, and reading what the authorities say about it. */
@Composable
internal fun WarningScreen(
    state: WarningState,
    districts: List<District>,
    choose: (District?) -> Unit,
    load: (String, String) -> WarningText,
    asker: @Composable ((Boolean) -> Unit) -> (() -> Unit) = { rememberNotificationAsk(it) },
    dismiss: () -> Unit,
) {
    var picking by remember { mutableStateOf(state.district == null) }
    var words by remember { mutableStateOf("") }
    var refused by remember { mutableStateOf(false) }
    val ask = asker { granted -> refused = !granted }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.warnings), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = dismiss, modifier = Modifier.testTag("warningsClose")) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
                }
                LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize().testTag("warnings"), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (picking) {
                        item { Text(stringResource(R.string.warnings_about)) }
                        item {
                            OutlinedTextField(
                                words, { words = it }, Modifier.fillMaxWidth().testTag("districtQuery"), singleLine = true, shape = RoundedCornerShape(28.dp),
                                placeholder = { OneLine(stringResource(R.string.warnings_district_search)) },
                            )
                        }
                        items(districts.named(words), key = { it.key }) { district ->
                            Text(
                                district.name,
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { picking = false; choose(district); ask() }.testTag("district-${district.key}").padding(vertical = 12.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        item { Small(stringResource(R.string.warnings_map_source)) }
                    } else {
                        item {
                            Column {
                                Text(state.district?.name.orEmpty(), Modifier.testTag("warningDistrict"), style = MaterialTheme.typography.titleMedium)
                                Row {
                                    TextButton(onClick = { words = ""; picking = true }, modifier = Modifier.testTag("changeDistrict")) { Text(stringResource(R.string.warnings_change)) }
                                    TextButton(onClick = { choose(null); dismiss() }, modifier = Modifier.testTag("warningsOff")) { Text(stringResource(R.string.warnings_off)) }
                                }
                            }
                        }
                        if (refused) item { Text(stringResource(R.string.warnings_refused), Modifier.testTag("warningsRefused"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        item { Standing(state) }
                        items(state.warnings, key = { it.id }) { WarningCard(it, load) }
                        item { Small(stringResource(R.string.warnings_limits)) }
                        item {
                            val context = LocalContext.current
                            TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, PORTAL.toUri())) } }, modifier = Modifier.testTag("warningPortal")) {
                                Text(stringResource(R.string.warnings_portal))
                            }
                        }
                        item { Small(stringResource(R.string.warnings_source)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** "No warnings" is only ever said when the authorities have just answered so; silence is named as silence. */
@Composable
private fun Standing(state: WarningState) {
    val context = LocalContext.current
    val asked = state.checkedAt?.let(context::time)
    Text(
        when {
            state.failed && asked == null -> stringResource(R.string.warnings_unreachable)
            state.failed -> stringResource(R.string.warnings_stale, asked.orEmpty())
            asked == null -> stringResource(R.string.warnings_asking)
            state.warnings.isEmpty() -> stringResource(R.string.warnings_none, asked)
            else -> stringResource(R.string.warnings_as_of, asked)
        },
        Modifier.testTag("warningStanding"), color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun WarningCard(warning: OfficialWarning, load: (String, String) -> WarningText) {
    var open by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf<WarningText?>(null) }
    val language = language()
    val context = LocalContext.current
    LaunchedEffect(open, language) {
        if (!open) return@LaunchedEffect
        failed = false
        try {
            text = withContext(warningLoading) { load(warning.id, language) }
        } catch (_: IOException) {
            failed = true
        }
    }
    Card(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().testTag("warning-${warning.id}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val level = when (warning.severity) {
                Severity.EXTREME -> R.string.severity_extreme
                Severity.SEVERE -> R.string.severity_severe
                Severity.MODERATE -> R.string.severity_moderate
                Severity.MINOR -> R.string.severity_minor
                Severity.UNKNOWN -> null
            }
            val label = if (warning.allClear) R.string.warning_all_clear else level
            if (label != null) Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = if (warning.pressing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(warning.headline(language), fontWeight = FontWeight.Bold)
            warning.expiresAt?.let { Small(stringResource(R.string.warning_until, context.time(it))) }
            if (open) {
                if (failed) Text(stringResource(R.string.warnings_unreachable), color = MaterialTheme.colorScheme.error)
                text?.let { said ->
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (said.description.isNotEmpty()) Text(said.description)
                            if (said.instruction.isNotEmpty()) Text(said.instruction, fontWeight = FontWeight.SemiBold)
                            if (said.sender.isNotEmpty()) Small(said.sender)
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.warning_read), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
