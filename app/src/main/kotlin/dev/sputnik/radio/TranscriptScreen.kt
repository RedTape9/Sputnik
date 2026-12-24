package dev.sputnik.radio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Reading {
    data object Loading : Reading
    data object Failed : Reading
    data class Ready(val text: Transcript) : Reading
}

/**
 * The episode's text, as its show publishes it or, with a [note] of its own, as the phone wrote it. A text with times follows the voice, and a tap on a passage plays
 * from there. Scrolling by hand stops the following until the listener asks for it again. The text can be copied and saved,
 * and, when there is a way to [delete] it, deleted after a question.
 */
@Composable
internal fun TranscriptScreen(on: EpisodeOnAir, load: (Episode) -> Transcript, command: (Command) -> Unit, note: Int? = null, delete: (() -> Unit)? = null, deleteInfo: Int = R.string.transcript_delete_info, dismiss: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var reading by remember(on.episode.id) { mutableStateOf<Reading>(Reading.Loading) }
    LaunchedEffect(on.episode.id, attempt) {
        reading = Reading.Loading
        reading = try {
            withContext(podcastLoading) { load(on.episode) }.let { if (it.lines.isEmpty()) Reading.Failed else Reading.Ready(it) }
        } catch (_: IOException) {
            Reading.Failed
        }
    }
    val notices = remember { Notices() }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.safeDrawingPadding()) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.transcript), style = MaterialTheme.typography.titleLarge)
                            Text(on.episode.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        (reading as? Reading.Ready)?.let { TranscriptMore(on, it.text, notices, delete, deleteInfo) }
                        IconButton(onClick = dismiss, modifier = Modifier.testTag("transcriptClose")) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
                    }
                    when (val state = reading) {
                        Reading.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        Reading.Failed -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.transcript_failed), style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = { attempt++ }, modifier = Modifier.testTag("transcriptRetry")) { Text(stringResource(R.string.retry_search)) }
                        }
                        is Reading.Ready -> TranscriptText(state.text, on.positionMs, note, notices, command)
                    }
                }
                NoticeBar(notices, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** What can be done with the whole text. */
@Composable
private fun TranscriptMore(on: EpisodeOnAir, text: Transcript, notices: Notices, delete: (() -> Unit)?, deleteInfo: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val copied = stringResource(R.string.transcript_copied)
    val tooLong = stringResource(R.string.transcript_too_long)
    val saved = stringResource(R.string.transcript_saved)
    val unsaved = stringResource(R.string.transcript_unsaved)
    val content by rememberUpdatedState(text)
    // Android's own page asks where the file goes, so Sputnik needs no access to the storage.
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { place ->
        if (place != null) scope.launch {
            val done = withContext(podcastLoading) {
                runCatching {
                    val file = context.contentResolver.openOutputStream(place, "wt") ?: throw IOException("The file cannot be written")
                    file.use { it.write(transcriptFile(on.podcast, on.episode, content).toByteArray()) }
                }.isSuccess
            }
            notices.show(Notice(if (done) saved else unsaved))
        }
    }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("transcriptMore")) { Icon(Icons.Default.MoreVert, stringResource(R.string.transcript_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.transcript_copy)) }, leadingIcon = { Icon(painterResource(R.drawable.copy), null) },
                onClick = {
                    open = false
                    // The clipboard refuses very long texts instead of cutting them.
                    notices.show(Notice(if (runCatching { context.copy(content.plainText(times = false)) }.isSuccess) copied else tooLong))
                },
                modifier = Modifier.testTag("transcriptCopy"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.transcript_save)) }, leadingIcon = { Icon(painterResource(R.drawable.download), null) },
                onClick = {
                    open = false
                    if (runCatching { saver.launch(episodeFileName(on.podcast, on.episode, "txt")) }.isFailure) notices.show(Notice(unsaved))
                },
                modifier = Modifier.testTag("transcriptSave"),
            )
            if (delete != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.transcript_delete)) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                onClick = { open = false; asking = true }, modifier = Modifier.testTag("transcriptDelete"),
                colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error, leadingIconColor = MaterialTheme.colorScheme.error),
            )
        }
    }
    if (asking && delete != null) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.transcript_delete_question)) },
        text = { Text(stringResource(deleteInfo)) },
        confirmButton = {
            TextButton(onClick = { asking = false; delete() }, modifier = Modifier.testTag("confirmTranscriptDelete")) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.TranscriptText(text: Transcript, positionMs: Long, note: Int?, notices: Notices, command: (Command) -> Unit) {
    var words by remember { mutableStateOf("") }
    val hits = remember(text, words) { text.find(words) }
    var hit by remember(hits) { mutableIntStateOf(0) }
    var follow by remember { mutableStateOf(text.timed) }
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    val calm = LocalCalm.current
    val current = text.at(positionMs)
    // With a single voice there is nothing to tell apart, and "Speaker 0" would only be noise.
    val voices = remember(text) { text.lines.mapTo(mutableSetOf()) { it.speaker }.size > 1 }
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(current, follow) {
        // One passage of what came before stays in sight.
        if (follow && current >= 0) (current - 1).coerceAtLeast(0).let { if (calm) list.scrollToItem(it) else list.animateScrollToItem(it) }
    }
    LaunchedEffect(hits, hit) {
        hits.getOrNull(hit)?.let { follow = false; list.scrollToItem(it) }
    }
    val context = LocalContext.current
    val copied = stringResource(R.string.transcript_passage_copied)
    OutlinedTextField(
        value = words, onValueChange = { words = it }, singleLine = true, shape = RoundedCornerShape(28.dp),
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("transcriptQuery"),
        placeholder = { OneLine(stringResource(R.string.transcript_search)) },
        trailingIcon = {
            if (words.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (hits.isEmpty()) "0" else "${hit + 1}/${hits.size}", Modifier.testTag("transcriptHits"), style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { hit = (hit - 1 + hits.size) % hits.size }, enabled = hits.size > 1, modifier = Modifier.testTag("transcriptPrevious")) {
                    Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.transcript_previous))
                }
                IconButton(onClick = { hit = (hit + 1) % hits.size }, enabled = hits.size > 1, modifier = Modifier.testTag("transcriptNext")) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.transcript_next))
                }
            }
        },
    )
    Box(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().testTag("transcriptLines"), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)) {
            itemsIndexed(text.lines) { index, line ->
                val spoken = index == current
                val found = hits.getOrNull(hit) == index
                val colours = MaterialTheme.colorScheme
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (spoken || found) colours.secondaryContainer else colours.background)
                        .then(
                            line.startMs?.let { at ->
                                Modifier.combinedClickable(
                                    onClickLabel = stringResource(R.string.transcript_play_here), onLongClickLabel = stringResource(R.string.copy),
                                    onLongClick = { context.copy(line.text); notices.show(Notice(copied)) },
                                ) { follow = true; command(Command.Seek(at)) }
                            } ?: Modifier,
                        )
                        .semantics(mergeDescendants = true) { selected = spoken }.testTag("line-$index").padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    // A speaker is named when the voice changes, not on every passage.
                    val named = line.speaker.takeIf { voices && it.isNotEmpty() && it != text.lines.getOrNull(index - 1)?.speaker }
                    val head = listOfNotNull(line.startMs?.let(::clock), named).joinToString("  ")
                    if (head.isNotEmpty()) Text(head, style = MaterialTheme.typography.labelMedium, color = colours.onSurfaceVariant)
                    Text(marked(line.text, words.trim()), style = MaterialTheme.typography.bodyLarge, color = if (spoken || !text.timed) colours.onBackground else colours.onSurfaceVariant)
                }
            }
            item {
                Text(
                    stringResource(note ?: if (text.timed) R.string.transcript_note else R.string.transcript_note_untimed),
                    Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (text.timed && !follow) {
            Button(onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp).heightIn(min = 48.dp).testTag("transcriptFollow")) {
                Text(stringResource(R.string.transcript_follow))
            }
        }
    }
}

/** The searched words stand out by weight alone, so colour is not needed to see them. */
internal fun marked(text: String, words: String) = buildAnnotatedString {
    append(text)
    if (words.isEmpty()) return@buildAnnotatedString
    var at = text.indexOf(words, ignoreCase = true)
    while (at >= 0) {
        addStyle(SpanStyle(fontWeight = FontWeight.ExtraBold), at, at + words.length)
        at = text.indexOf(words, at + words.length, ignoreCase = true)
    }
}
