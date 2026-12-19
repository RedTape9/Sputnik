package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

/** Everything known about one station, with the three things to do with it. Facts the directory lacks are left out. */
@Composable
internal fun StationCard(
    station: Station,
    saved: Boolean,
    play: () -> Unit,
    save: () -> Unit,
    troubled: Boolean = false,
    hidden: Boolean = false,
    hide: (Boolean) -> Unit = {},
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StationAvatar(station, 56.dp, RoundedCornerShape(18.dp))
                Text(station.name, Modifier.padding(start = 12.dp).testTag("cardName"), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (troubled) Text(stringResource(R.string.troubled), Modifier.testTag("cardTroubled"), color = MaterialTheme.colorScheme.error)
                Fact(R.string.filter_country, listOf(station.country, station.place).filter(String::isNotBlank).joinToString(", "))
                Fact(R.string.filter_language, station.languages.joinToString(", "))
                Fact(R.string.filter_genre, station.tags.joinToString(", "))
                station.checkedAt?.let { Fact(R.string.last_check, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))) }
                if (station.homepage.isNotEmpty()) {
                    Text(
                        station.homepage, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight().testTag("cardWebsite")
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.open_website)) {
                                runCatching { links.openUri(station.homepage) }
                            },
                    )
                }
                Text(stringResource(R.string.streams), fontWeight = FontWeight.Bold)
                station.streams.forEach { Text(streamLabel(it), Modifier.testTag("cardStream"), style = MaterialTheme.typography.bodyMedium) }
                // A shortcut starts a station from the favorites, so it is offered for those only.
                if (saved && StationShortcuts.canPin(context)) {
                    TextButton(onClick = { StationShortcuts.pin(context, station) }, modifier = Modifier.testTag("cardShortcut")) {
                        Text(stringResource(R.string.add_shortcut))
                    }
                }
                TextButton(onClick = { hide(!hidden) }, modifier = Modifier.testTag("cardHide")) {
                    Text(stringResource(if (hidden) R.string.unhide_station else R.string.hide_station))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = save, modifier = Modifier.testTag("cardSave")) {
                        Text(stringResource(if (saved) R.string.card_remove else R.string.card_save))
                    }
                    shareText(station)?.let { text ->
                        OutlinedButton(onClick = { context.shareText(text) }, modifier = Modifier.testTag("cardShare")) {
                            Text(stringResource(R.string.share))
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = play, modifier = Modifier.testTag("cardPlay")) { Text(stringResource(R.string.play)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Fact(label: Int, value: String) {
    if (value.isBlank()) return
    Text(stringResource(label) + ": " + value, style = MaterialTheme.typography.bodyMedium)
}
