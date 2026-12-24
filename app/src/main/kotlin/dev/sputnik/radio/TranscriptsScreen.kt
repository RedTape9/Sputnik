package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext

/** The way to all transcripts. */
@Composable
internal fun TranscriptsEntry(count: Int, modifier: Modifier = Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier.fillMaxWidth().testTag("transcriptsOpen"), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.transcript), null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                Text(stringResource(R.string.transcripts), fontWeight = FontWeight.SemiBold)
                Text(
                    if (count == 0) stringResource(R.string.transcripts_none) else pluralStringResource(R.plurals.transcripts_searchable, count, count),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Every text on the phone, and the places where searched words were said. [changes] makes the page look again. */
@Composable
internal fun TranscriptsPage(own: OwnTranscripts, changes: Any?, read: (Started) -> Unit, play: (Started, Long) -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    val all = produceState<List<WrittenText>?>(null, own, changes) { value = withContext(podcastLoading) { own.all() } }.value ?: return
    val searching = words.isNotBlank()
    val hits = produceState(emptyList<TextHits>(), all, words) { value = withContext(podcastLoading) { all.search(words) } }.value
    LazyColumn(Modifier.fillMaxSize().testTag("transcriptsList"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        if (all.isEmpty()) {
            item { Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { Notice(R.string.transcripts_empty) } }
            return@LazyColumn
        }
        item {
            OutlinedTextField(
                value = words, onValueChange = { words = it }, singleLine = true, shape = RoundedCornerShape(28.dp),
                placeholder = { OneLine(stringResource(R.string.transcripts_search)) },
                trailingIcon = { if (words.isNotEmpty()) IconButton(onClick = { words = "" }) { Icon(Icons.Default.Close, stringResource(R.string.transcripts_clear)) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).testTag("transcriptsQuery"),
            )
        }
        if (searching && hits.isEmpty()) item { Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { Notice(R.string.transcripts_no_hits) } }
        if (searching) {
            hits.forEachIndexed { index, found ->
                val entry = found.written.entry
                item(key = "hit-${entry.key}") {
                    TextRow(entry, pluralStringResource(R.plurals.transcripts_hits, found.count, found.count), "hit-$index") { read(entry) }
                }
                itemsIndexed(found.passages, key = { place, _ -> "hit-${entry.key}-$place" }) { place, line ->
                    val at = line.startMs
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .clickable(onClickLabel = stringResource(if (at == null) R.string.transcript else R.string.transcript_play_here)) { if (at == null) read(entry) else play(entry, at) }
                            .padding(start = 72.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).testTag("passage-$index-$place"),
                    ) {
                        at?.let { Text(clock(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                        Text(marked(line.text, words.trim()), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            itemsIndexed(all, key = { _, it -> it.entry.key }) { index, written ->
                val note = when {
                    written.made.published -> stringResource(R.string.transcripts_published)
                    written.made.complete -> written.entry.podcast.title
                    else -> stringResource(R.string.transcripts_unfinished, clock(written.made.doneMs))
                }
                TextRow(written.entry, note, "text-$index") { read(written.entry) }
            }
        }
    }
}

@Composable
private fun TextRow(entry: Started, note: String, tag: String, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open).heightIn(min = 64.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodcastArt(entry.podcast, 48.dp, 12.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(entry.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Several transcripts at once: now, or whenever the phone is charging. */
@Composable
internal fun WriteManyDialog(entries: List<Started>, own: OwnTranscripts, dismiss: () -> Unit, done: () -> Unit) {
    val wanted = remember(entries) { entries.map { it to (guessSpoken(it.podcast, it.episode).takeIf { spoken -> spoken in own.languages } ?: own.languages.firstOrNull() ?: Spoken.EN) } }
    val missing = remember(wanted) { wanted.map { modelFor(it.second) }.distinct().sumOf { model -> own.missing(model.languages.first()) } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(pluralStringResource(R.plurals.write_episodes, entries.size, entries.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.write_episodes_info))
                if (missing > 0) Text(stringResource(R.string.own_transcript_fetch, (missing + 999_999) / 1_000_000))
                Button(onClick = { own.startLater(wanted); done() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("writeCharging")) { Text(stringResource(R.string.write_charging)) }
                OutlinedButton(onClick = { wanted.forEach { (entry, spoken) -> own.start(entry.podcast, entry.episode, spoken) }; done() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("writeNow")) {
                    Text(stringResource(R.string.write_now))
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
