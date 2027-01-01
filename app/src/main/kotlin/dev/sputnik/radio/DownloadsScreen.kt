package dev.sputnik.radio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val Started.key: String get() = "${podcast.id}|${episode.id}"

/** Which episodes of a page are picked, while the listener is picking. */
internal class Picking {
    var active by mutableStateOf(false)
        private set
    var picked by mutableStateOf(emptySet<String>())
        private set

    /** Whether the page has anything to pick from. */
    var possible by mutableStateOf(false)

    fun start(first: String? = null) { active = true; picked = setOfNotNull(first) }
    fun toggle(key: String) { picked = if (key in picked) picked - key else picked + key }

    /** Picks all of [keys], or none of them when all are picked already. */
    fun toggleAll(keys: Collection<String>) { picked = if (picked.containsAll(keys)) picked - keys.toSet() else picked + keys }
    fun end() { active = false; picked = emptySet() }
}

/** A tap plays and a long press begins picking; while picking, a tap picks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.playOrPick(picking: Picking, key: String, label: String = stringResource(R.string.play), play: () -> Unit): Modifier =
    if (picking.active) toggleable(key in picking.picked, role = Role.Checkbox) { picking.toggle(key) }
    else combinedClickable(
        role = Role.Button, onClickLabel = label, onLongClickLabel = stringResource(R.string.pick_episodes),
        onLongClick = { picking.start(key) }, onClick = play,
    )

@Composable
internal fun PickButton(picking: Picking) {
    IconButton(onClick = { picking.start() }, modifier = Modifier.testTag("pickEpisodes")) { Icon(painterResource(R.drawable.pick), stringResource(R.string.pick_episodes)) }
}

/** Asks before anything is taken off the device; [bytes] is named when it is known. */
@Composable
internal fun DeleteEpisodesDialog(entries: List<Started>, bytes: Long, dismiss: () -> Unit, delete: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(pluralStringResource(R.plurals.delete_episodes_question, entries.size, entries.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                entries.singleOrNull()?.let { Text(it.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                if (bytes >= 1_000_000) Text(stringResource(R.string.delete_episodes_frees, bytes / 1_000_000))
                Text(stringResource(R.string.delete_episodes_later))
            }
        },
        confirmButton = {
            TextButton(onClick = { dismiss(); delete() }, modifier = Modifier.testTag("confirmDeleteEpisodes")) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("keepEpisodes")) { Text(stringResource(R.string.cancel)) } },
    )
}

/** With more episodes than this a slip of the finger would cost a lot of data, so the listener is asked first. */
private const val MANY = 10

/** What can be done with the picked episodes. [fetch] and [delete] are those among them that can be fetched or deleted. */
@Composable
internal fun PickingBar(picking: Picking, all: Collection<String>, fetch: List<Started>, delete: List<Started>, files: EpisodeFiles, watch: SavedWatch, write: List<Started>? = null, own: OwnTranscripts = NoOwnTranscripts) {
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<Pair<List<Started>, Long>?>(null) }
    var fetching by remember { mutableStateOf<List<Started>?>(null) }
    val fetchNow = rememberFetching(files, watch)
    val deleteNow = rememberDeleting(files, watch)

    deleting?.let { (entries, bytes) -> DeleteEpisodesDialog(entries, bytes, { deleting = null }) { deleteNow(entries); picking.end() } }
    fetching?.let { entries ->
        AlertDialog(
            onDismissRequest = { fetching = null },
            title = { Text(pluralStringResource(R.plurals.fetch_episodes_question, entries.size, entries.size)) },
            text = { Text(stringResource(R.string.fetch_episodes_info)) },
            confirmButton = {
                TextButton(onClick = { fetching = null; fetchNow(entries); picking.end() }, modifier = Modifier.testTag("confirmFetchEpisodes")) { Text(stringResource(R.string.download)) }
            },
            dismissButton = { TextButton(onClick = { fetching = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    var writing by remember { mutableStateOf<List<Started>?>(null) }
    writing?.let { entries -> WriteManyDialog(entries, own, { writing = null }) { writing = null; picking.end() } }
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { picking.toggleAll(all) }, modifier = Modifier.heightIn(min = 48.dp).testTag("pickAll")) {
                Text(stringResource(if (all.isNotEmpty() && picking.picked.containsAll(all)) R.string.pick_none else R.string.pick_all), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            if (write != null) {
                val spokenWrite = stringResource(R.string.write_picked, write.size)
                TextButton(
                    onClick = { writing = write }, enabled = write.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spokenWrite }.testTag("writePicked"),
                ) {
                    Icon(painterResource(R.drawable.transcript), null, Modifier.size(20.dp))
                    Text("${write.size}", Modifier.padding(start = 6.dp))
                }
            }
            val spokenFetch = stringResource(R.string.fetch_picked, fetch.size)
            TextButton(
                onClick = { if (fetch.size > MANY) fetching = fetch else { fetchNow(fetch); picking.end() } }, enabled = fetch.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spokenFetch }.testTag("fetchPicked"),
            ) {
                Icon(painterResource(R.drawable.download), null, Modifier.size(20.dp))
                Text("${fetch.size}", Modifier.padding(start = 6.dp))
            }
            val spokenDelete = stringResource(R.string.delete_picked, delete.size)
            TextButton(
                onClick = { scope.launch { deleting = delete to withContext(podcastLoading) { delete.sumOf { files.bytes(it.podcast, it.episode) } } } },
                enabled = delete.isNotEmpty(), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spokenDelete }.testTag("deletePicked"),
            ) {
                Icon(Icons.Default.Delete, null, Modifier.size(20.dp))
                Text("${delete.size}", Modifier.padding(start = 6.dp))
            }
        }
    }
}

/**
 * Work that must finish although the bar that started it is gone a moment later: many episodes take a while to hand
 * over, and closing the page halfway must not leave the rest undone.
 */
private val episodeWork = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

@Composable
private fun rememberFetching(files: EpisodeFiles, watch: SavedWatch): (List<Started>) -> Unit {
    val notices = LocalNotices.current
    val resources = LocalContext.current.resources
    return { entries ->
        episodeWork.launch {
            val begun = withContext(podcastLoading) { entries.count { files.save(it.podcast, it.episode) } }
            val refused = entries.size - begun
            watch.changed()
            val told = listOfNotNull(
                begun.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.downloads_started, it, it) },
                refused.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.downloads_refused, it, it) },
            )
            notices.show(Notice(told.joinToString(" ")))
        }
    }
}

@Composable
private fun rememberDeleting(files: EpisodeFiles, watch: SavedWatch): (List<Started>) -> Unit {
    val notices = LocalNotices.current
    val resources = LocalContext.current.resources
    return { entries ->
        episodeWork.launch {
            withContext(podcastLoading) { entries.forEach { files.remove(it.podcast, it.episode) } }
            watch.changed()
            notices.show(Notice(resources.getQuantityString(R.plurals.downloads_removed, entries.size, entries.size)))
        }
    }
}

@Composable
private fun summary(count: Int, bytes: Long) = pluralStringResource(R.plurals.episode_count, count, count) + ", " + stringResource(R.string.size_mb, bytes / 1_000_000)

/** The way to the downloads, with how much is there. [bytes] is left out where it is not known. */
@Composable
internal fun DownloadsEntry(count: Int, bytes: Long?, modifier: Modifier = Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier.fillMaxWidth().testTag("downloadsOpen"), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.downloaded), null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                Text(stringResource(R.string.downloaded), fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        count == 0 -> stringResource(R.string.downloads_none)
                        bytes == null -> pluralStringResource(R.plurals.episode_count, count, count)
                        else -> summary(count, bytes)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** An episode on the device or on its way there. */
internal data class Kept(val entry: Started, val state: Saved, val bytes: Long)

internal fun EpisodeFiles.look(entry: Started): Kept {
    val state = state(entry.podcast, entry.episode)
    return Kept(entry, state, if (state == Saved.YES) bytes(entry.podcast, entry.episode) else 0)
}

/** Everything on the device, show by show. */
@Composable
internal fun DownloadsPage(
    playback: Playback, files: EpisodeFiles, own: OwnTranscripts, picking: Picking,
    write: (Started) -> Unit, open: (Podcast) -> Unit, command: (Command) -> Unit,
) {
    val watch = remember(files) { SavedWatch() }
    var all by remember(files) { mutableStateOf<List<Kept>?>(null) }
    LaunchedEffect(files, watch.beat) {
        val now = withContext(podcastLoading) { files.kept().map(files::look).filter { it.state != Saved.NO } }
        all = now
        if (now.any { it.state == Saved.LOADING }) {
            delay(1000)
            watch.changed()
        }
    }
    val kept = all ?: return
    SideEffect { picking.possible = kept.isNotEmpty() }
    // The show with the latest download first, and in each the newest episode first.
    val shows = remember(kept) { kept.groupBy { it.entry.podcast.id }.values.map { show -> show.sortedByDescending { it.entry.episode.publishedAt ?: 0 } } }
    val places = remember(shows) { shows.flatten().withIndex().associate { (place, one) -> one.entry.key to place } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("downloadsList"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            if (kept.isEmpty()) {
                item { Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { Notice(R.string.downloads_empty) } }
            } else {
                item {
                    val heard = kept.filter { playback.podcasts.progressOf(it.entry.podcast, it.entry.episode)?.done == true }.map { it.entry.key }
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(summary(kept.size, kept.sumOf { it.bytes }), Modifier.weight(1f).testTag("downloadsTotal"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // The quick way to tidy up; deleting still asks.
                        if (heard.isNotEmpty()) TextButton(onClick = { if (!picking.active) picking.start(); picking.toggleAll(heard) }, modifier = Modifier.heightIn(min = 48.dp).testTag("pickHeard")) {
                            Text(stringResource(R.string.pick_heard), maxLines = 1)
                        }
                    }
                }
            }
            shows.forEach { show ->
                item(key = "group-${show.first().entry.podcast.id}") { ShowHeading(show, picking, open) }
                items(show, key = { "kept-${it.entry.key}" }) { one ->
                    KeptRow(places[one.entry.key] ?: 0, one, playback.podcasts, watch, files, own, picking, write, command)
                }
            }
        }
        if (picking.active) {
            val picked = kept.filter { it.entry.key in picking.picked }
            // What is here need not be fetched; what failed can be tried again.
            PickingBar(
                picking, kept.map { it.entry.key }, picked.filter { it.state == Saved.FAILED }.map { it.entry }, picked.map { it.entry }, files, watch,
                write = picked.filter { it.state == Saved.YES && it.entry.episode.transcripts.isEmpty() }.map { it.entry }.takeIf { own.languages.isNotEmpty() }, own = own,
            )
        }
    }
}

/** A show above its episodes: opens it, or picks all of its episodes. */
@Composable
private fun ShowHeading(show: List<Kept>, picking: Picking, open: (Podcast) -> Unit) {
    val podcast = show.first().entry.podcast
    val keys = show.map { it.entry.key }
    val whole = picking.picked.containsAll(keys)
    val touch = if (picking.active) Modifier.toggleable(whole, role = Role.Checkbox) { picking.toggleAll(keys) } else Modifier.clickable(role = Role.Button) { open(podcast) }
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).then(touch).heightIn(min = 60.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp).testTag("group-${podcast.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picking.active) Checkbox(whole, null, Modifier.padding(end = 12.dp))
        PodcastArt(podcast, 48.dp, 12.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(podcast.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary(show.size, show.sumOf { it.bytes }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!picking.active) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** Makes the page look again at what is saved: once a second while something is loading, and at once after a tap. */
internal class SavedWatch {
    var beat by mutableStateOf(0)
        private set
    var loading by mutableStateOf(false)

    fun changed() { beat++ }
}

@Composable
internal fun rememberSavedWatch(files: EpisodeFiles): SavedWatch {
    val watch = remember(files) { SavedWatch() }
    LaunchedEffect(watch, watch.loading) {
        while (watch.loading) {
            delay(1000)
            watch.loading = false
            watch.changed()
        }
    }
    return watch
}

/** The button for an episode whose state nobody has looked up yet. */
@Composable
internal fun SaveButton(podcast: Podcast, episode: Episode, watch: SavedWatch, files: EpisodeFiles, tag: String) {
    val state = remember(watch.beat, podcast.id, episode.id) { files.state(podcast, episode) }
    if (state == Saved.LOADING) SideEffect { watch.loading = true }
    SaveButton(Started(podcast, episode), state, watch, files, tag)
}

/** One control for the whole life of a saved episode: fetch it, stop fetching, or, after a question, take it off the device again. */
@Composable
private fun SaveButton(entry: Started, state: Saved, watch: SavedWatch, files: EpisodeFiles, tag: String, bin: Boolean = false) {
    val notices = LocalNotices.current
    val refused = stringResource(R.string.download_refused)
    val removed = stringResource(R.string.download_removed)
    val started = stringResource(R.string.download_started)
    var asking by remember { mutableStateOf(false) }
    fun remove() {
        files.remove(entry.podcast, entry.episode)
        notices.show(Notice(removed))
        watch.changed()
    }
    if (asking) DeleteEpisodesDialog(listOf(entry), remember { files.bytes(entry.podcast, entry.episode) }, { asking = false }, ::remove)
    IconButton(
        onClick = {
            when (state) {
                Saved.NO, Saved.FAILED -> {
                    notices.show(Notice(if (files.save(entry.podcast, entry.episode)) started else refused))
                    watch.changed()
                }
                // Nothing is lost yet, so stopping needs no question.
                Saved.LOADING -> remove()
                Saved.YES -> asking = true
            }
        },
        modifier = Modifier.testTag(tag),
    ) {
        when (state) {
            Saved.NO -> Icon(painterResource(R.drawable.download), stringResource(R.string.download_episode), tint = MaterialTheme.colorScheme.outline)
            Saved.FAILED -> Icon(painterResource(R.drawable.download), stringResource(R.string.download_failed), tint = MaterialTheme.colorScheme.error)
            Saved.LOADING -> {
                val spoken = stringResource(R.string.downloading)
                CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = spoken }, strokeWidth = 2.5.dp)
            }
            // Where everything is downloaded anyway, a bin says better what the button does.
            Saved.YES -> if (bin) Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.outline)
            else Icon(painterResource(R.drawable.downloaded), stringResource(R.string.remove_download), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A saved episode under its show: enough to recognise it, play it, pick it and take it off the device. */
@Composable
internal fun KeptRow(
    index: Int, kept: Kept, library: PodcastLibrary, watch: SavedWatch, files: EpisodeFiles, own: OwnTranscripts, picking: Picking,
    write: (Started) -> Unit, command: (Command) -> Unit,
) {
    val entry = kept.entry
    val doing by own.work.collectAsState()
    val work = doing.firstOrNull { it.key == transcriptKey(entry.podcast, entry.episode) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .playOrPick(picking, entry.key) { command(Command.PlayEpisode(entry.podcast, entry.episode)) }
            .heightIn(min = 64.dp).padding(start = 8.dp, top = 6.dp, bottom = 6.dp).testTag("kept-$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picking.active) Checkbox(entry.key in picking.picked, null, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                when (kept.state) {
                    Saved.LOADING -> stringResource(R.string.download_busy)
                    Saved.FAILED -> stringResource(R.string.download_broken)
                    else -> stringResource(R.string.size_mb, kept.bytes / 1_000_000)
                },
                leftOf(library.progressOf(entry.podcast, entry.episode), entry.episode),
                work?.takeIf { it.step != TranscriptStep.FAILED }?.let { doing ->
                    doing.share?.takeIf { doing.step == TranscriptStep.WRITING }?.let { stringResource(R.string.write_share, (it * 100).toInt()) }
                        ?: stringResource(if (doing.step == TranscriptStep.PLANNED) R.string.write_planned else R.string.write_soon)
                },
            )
            Text(
                facts.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (kept.state == Saved.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!picking.active) {
            // A show's own text is read in the player; here is the way to one the phone writes.
            if (kept.state == Saved.YES && entry.episode.transcripts.isEmpty() && remember(watch.beat, kept) { own.offered(entry.podcast, entry.episode) }) {
                IconButton(onClick = { write(entry) }, modifier = Modifier.testTag("keptTranscript-$index")) {
                    Icon(painterResource(R.drawable.transcript), stringResource(R.string.transcript), tint = MaterialTheme.colorScheme.outline)
                }
            }
            SaveButton(entry, kept.state, watch, files, "keptState-$index", bin = true)
        }
    }
}
