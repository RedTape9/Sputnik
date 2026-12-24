package dev.sputnik.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The same loudness for every station, and the news on the hour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SoundDialog(playback: Playback, stations: List<Station>, command: (Command) -> Unit, dismiss: () -> Unit) {
    val wish = playback.news
    // Whatever was chosen earlier stays in the list even when it is no favorite any more.
    val choices = remember(stations, wish.station) { (listOfNotNull(wish.station) + featuredStations.filter { it.id == "dlf" } + stations).distinctBy { it.id } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.sound_news)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRow(R.string.even_sound, playback.evenSound, "evenSound") { command(Command.EvenSound(it)) }
                Text(stringResource(R.string.even_sound_info), style = MaterialTheme.typography.bodySmall)
                SwitchRow(R.string.hour_news, wish.on, "hourNews") { command(Command.News(wish.copy(on = it, station = wish.station ?: choices.firstOrNull()))) }
                Text(stringResource(R.string.hour_news_info), style = MaterialTheme.typography.bodySmall)
                if (wish.on) {
                    Text(stringResource(R.string.hour_news_length), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 10, 15).forEach { minutes ->
                            FilterChip(
                                selected = wish.minutes == minutes, onClick = { command(Command.News(wish.copy(minutes = minutes))) },
                                label = { Text(stringResource(R.string.minutes_short, minutes)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("newsMinutes-$minutes"),
                            )
                        }
                    }
                    Text(stringResource(R.string.hour_news_station), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                    choices.forEach { station ->
                        Row(
                            Modifier.fillMaxWidth().selectable(station.id == wish.station?.id, role = Role.RadioButton) { command(Command.News(wish.copy(station = station))) }
                                .heightIn(min = 48.dp).testTag("news-${station.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(station.id == wish.station?.id, onClick = null)
                            Text(station.name, Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("soundClose")) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun SwitchRow(label: Int, on: Boolean, tag: String, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).heightIn(min = 48.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f).padding(end = 12.dp), fontWeight = FontWeight.Bold)
        Switch(checked = on, onCheckedChange = null)
    }
}

/** Shown while the news are on: where it goes back to, and the ways to change that. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewsCard(home: Station, leftMs: Long, command: (Command) -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().testTag("newsCard")) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.news_back_in, home.name, clock(leftMs)), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { command(Command.NewsOver) }, modifier = Modifier.heightIn(min = 48.dp).testTag("newsBack")) { Text(stringResource(R.string.news_back_now)) }
                OutlinedButton(onClick = { command(Command.NewsLonger) }, modifier = Modifier.heightIn(min = 48.dp).testTag("newsLonger")) { Text(stringResource(R.string.news_longer)) }
                TextButton(onClick = { command(Command.NewsStay) }, modifier = Modifier.heightIn(min = 48.dp).testTag("newsStay")) { Text(stringResource(R.string.news_stay)) }
            }
        }
    }
}
