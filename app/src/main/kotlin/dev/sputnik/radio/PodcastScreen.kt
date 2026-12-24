package dev.sputnik.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the podcast pages are: the way in with search and chart, or one show with its episodes. */
internal sealed interface PodcastRoute {
    data object Browse : PodcastRoute
    data class Show(val podcast: Podcast) : PodcastRoute
}

/** A catalog that knows nothing, for previews and for tests that are not about podcasts. */
internal object NoPodcasts : PodcastCatalog {
    override fun search(term: String, country: String) = emptyList<Podcast>()
    override fun top(country: String) = emptyList<Podcast>()
    override fun episodes(podcast: Podcast) = emptyList<Episode>()
}

/** The catalog is asked off the main thread. Tests replace this so that answers arrive at once. */
internal var podcastLoading: CoroutineDispatcher = Dispatchers.IO

private sealed interface Loaded<out T> {
    data object Busy : Loaded<Nothing>
    data object Failed : Loaded<Nothing>
    data class Ready<T>(val value: T) : Loaded<T>
}

@Composable
private fun <T> loaded(key: Any?, attempt: Int, ask: () -> T): Loaded<T> =
    produceState<Loaded<T>>(Loaded.Busy, key, attempt) {
        value = Loaded.Busy
        value = try {
            Loaded.Ready(withContext(podcastLoading) { ask() })
        } catch (e: IOException) {
            Loaded.Failed
        }
    }.value

/** A show's picture, or its two letters on its own colour while the picture is missing or loading. */
@Composable
internal fun PodcastArt(podcast: Podcast, size: Dp, corner: Dp = 14.dp) {
    val standIn = remember(podcast) { Station(PODCAST + podcast.id, podcast.title, "", "", emptyList(), logo = podcast.artwork) }
    StationAvatar(standIn, size, RoundedCornerShape(corner), if (size > 64.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
}

/** The podcast corner of the start screen: what to go on with, what is followed, and the way to more. */
@Composable
internal fun PodcastsBlock(library: PodcastLibrary, command: (Command) -> Unit, open: (PodcastRoute) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.podcasts), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { open(PodcastRoute.Browse) }, modifier = Modifier.heightIn(min = 48.dp).testTag("podcastsOpen")) {
                Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                Text(stringResource(R.string.podcasts_discover), Modifier.padding(start = 6.dp))
            }
        }
        val next = library.unfinished.firstOrNull()
        if (next != null) {
            val progress = library.progressOf(next.podcast, next.episode)
            Surface(
                onClick = { command(Command.PlayEpisode(next.podcast, next.episode)) },
                modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("continueEpisode"),
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PodcastArt(next.podcast, 56.dp)
                    Column(Modifier.padding(horizontal = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.podcast_continue), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(next.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(leftOf(progress, next.episode) ?: next.podcast.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        progress?.share?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
                    }
                    Icon(Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (library.subscriptions.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(library.subscriptions, key = { it.podcast.id }) { followed ->
                    Column(
                        // Not clipped as a whole: a rounded cut would shave the first letters of the title.
                        Modifier.width(112.dp).testTag("followed-${followed.podcast.id}")
                            .clickable(role = Role.Button) { open(PodcastRoute.Show(followed.podcast)) },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PodcastArt(followed.podcast, 112.dp, 18.dp)
                        Text(followed.podcast.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                    }
                }
            }
        }
        if (next == null && library.subscriptions.isEmpty()) {
            // Nothing followed yet: one calm invitation instead of an empty shelf.
            Surface(
                onClick = { open(PodcastRoute.Browse) },
                modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("podcastsInvite"),
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    stringResource(R.string.podcasts_invite), Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun leftOf(progress: Progress?, episode: Episode): String? {
    val length = progress?.durationMs ?: episode.durationMs ?: return null
    if (progress?.done == true) return stringResource(R.string.heard)
    val position = progress?.positionMs ?: 0
    return if (position <= 0) clock(length) else stringResource(R.string.episode_left, clock((length - position).coerceAtLeast(0)))
}

/** Full-screen pages for finding shows and listening to their episodes; the small player stays in reach at the bottom. */
@Composable
internal fun PodcastScreen(
    route: PodcastRoute,
    catalog: PodcastCatalog,
    playback: Playback,
    command: (Command) -> Unit,
    navigate: (PodcastRoute) -> Unit,
    expandPlayer: () -> Unit,
    files: EpisodeFiles = NoEpisodeFiles,
    ownTranscripts: OwnTranscripts = NoOwnTranscripts,
    dismiss: () -> Unit,
) {
    var writing by remember { mutableStateOf<Started?>(null) }
    val back = { if (route is PodcastRoute.Show) navigate(PodcastRoute.Browse) else dismiss() }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, modifier = Modifier.testTag("podcastBack")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.podcast_back))
                    }
                    Text(
                        (route as? PodcastRoute.Show)?.podcast?.title ?: stringResource(R.string.podcasts), Modifier.padding(start = 4.dp).weight(1f),
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.weight(1f)) {
                    when (route) {
                        PodcastRoute.Browse -> BrowsePodcasts(catalog, playback.podcasts, navigate, files, ownTranscripts, { writing = it }, command)
                        is PodcastRoute.Show -> ShowPage(route.podcast, catalog, playback, command, files, ownTranscripts) { writing = it }
                    }
                    NoticeBar(LocalNotices.current, Modifier.align(Alignment.BottomCenter))
                }
                writing?.let { entry ->
                    val live = playback.episode?.takeIf { it.podcast.id == entry.podcast.id && it.episode.id == entry.episode.id }
                    val place = playback.podcasts.progressOf(entry.podcast, entry.episode)
                    val shown = live ?: EpisodeOnAir(entry.podcast, entry.episode, place?.positionMs ?: 0, entry.episode.durationMs, 1f)
                    OwnTranscriptPage(shown, ownTranscripts, { asked ->
                        // Another episode may be playing: the tapped passage belongs to this one, so this one starts first.
                        if (asked is Command.Seek && live == null) command(Command.PlayEpisode(entry.podcast, entry.episode))
                        command(asked)
                    }) { writing = null }
                }
                if (playback.stationId != null) {
                    MiniPlayer(playback, { command(Command.Toggle) }, { command(Command.Stop) }, expandPlayer)
                }
            }
        }
    }
}

@Composable
private fun BrowsePodcasts(
    catalog: PodcastCatalog,
    library: PodcastLibrary,
    navigate: (PodcastRoute) -> Unit,
    files: EpisodeFiles,
    own: OwnTranscripts,
    write: (Started) -> Unit,
    command: (Command) -> Unit,
) {
    val watch = rememberSavedWatch(files)
    val kept = remember(watch.beat) { files.kept() }
    var emptying by remember { mutableStateOf(false) }
    if (emptying) {
        AlertDialog(
            onDismissRequest = { emptying = false },
            title = { Text(stringResource(R.string.delete_downloads_question)) },
            text = { Text(stringResource(R.string.cannot_undo)) },
            confirmButton = {
                TextButton(onClick = { kept.forEach { files.remove(it.podcast, it.episode) }; watch.changed(); emptying = false }, modifier = Modifier.testTag("confirmDeleteDownloads")) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { emptying = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    var typed by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    val country = LocalConfiguration.current.locales[0].country
    val searching = asked.isNotBlank()
    val answer = if (searching) loaded(asked to country, attempt) { catalog.search(asked, country) } else loaded(country, attempt) { catalog.top(country) }
    LazyColumn(Modifier.fillMaxSize().testTag("podcastList"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = typed, onValueChange = { typed = it; if (it.isBlank()) asked = "" }, singleLine = true,
                placeholder = { Text(stringResource(R.string.podcast_search)) },
                trailingIcon = {
                    IconButton(onClick = { asked = typed.trim() }, modifier = Modifier.testTag("podcastSearch")) {
                        Icon(Icons.Default.Search, stringResource(R.string.podcasts_discover))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { asked = typed.trim() }),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).testTag("podcastQuery"),
            )
        }
        if (!searching && kept.isNotEmpty()) {
            // What is on the device comes first: it is what still plays in a tunnel or on a plane.
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionTitle(R.string.downloaded)
                        val megabytes = remember(watch.beat) { files.bytes() / 1_000_000 }
                        Text(
                            stringResource(R.string.downloads_summary, kept.size, megabytes), Modifier.padding(horizontal = 8.dp).testTag("downloadsSummary"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { emptying = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("deleteDownloads")) {
                        Text(stringResource(R.string.delete_downloads))
                    }
                }
            }
            itemsIndexed(kept, key = { _, it -> "kept-${it.podcast.id}|${it.episode.id}" }) { index, entry ->
                KeptRow(index, entry, watch, files, own, write, command)
            }
        }
        if (!searching && library.subscriptions.isNotEmpty()) {
            item { SectionTitle(R.string.podcast_following) }
            items(library.subscriptions, key = { "followed-${it.podcast.id}" }) { ShowRow(it.podcast) { navigate(PodcastRoute.Show(it.podcast)) } }
        }
        item { SectionTitle(if (searching) R.string.results else R.string.podcast_top) }
        when (answer) {
            Loaded.Busy -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) }
            Loaded.Failed -> item {
                Column(Modifier.padding(horizontal = 8.dp)) {
                    Notice(R.string.podcast_unavailable, true)
                    TextButton(onClick = { attempt++ }, modifier = Modifier.heightIn(min = 48.dp).testTag("podcastRetry")) { Text(stringResource(R.string.retry_search)) }
                }
            }
            is Loaded.Ready -> {
                if (answer.value.isEmpty()) item { Box(Modifier.padding(horizontal = 8.dp)) { Notice(R.string.podcast_none) } }
                items(answer.value, key = { "found-${it.id}" }) { show -> ShowRow(show) { navigate(PodcastRoute.Show(show)) } }
            }
        }
        item {
            Text(
                stringResource(R.string.catalog_credit), Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionTitle(title: Int) {
    Text(stringResource(title), Modifier.padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ShowRow(podcast: Podcast, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open)
            .heightIn(min = 72.dp).padding(horizontal = 8.dp, vertical = 8.dp).testTag("show-${podcast.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodcastArt(podcast, 56.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(podcast.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (podcast.author.isNotBlank()) {
                Text(podcast.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ShowPage(podcast: Podcast, catalog: PodcastCatalog, playback: Playback, command: (Command) -> Unit, files: EpisodeFiles, own: OwnTranscripts, write: (Started) -> Unit) {
    val watch = rememberSavedWatch(files)
    var attempt by remember(podcast.id) { mutableStateOf(0) }
    val answer = loaded(podcast.id, attempt) { catalog.episodes(podcast) }
    val library = playback.podcasts
    val following = library.follows(podcast.id)
    val episodes = (answer as? Loaded.Ready)?.value.orEmpty()
    val newest = episodes.maxOfOrNull { it.publishedAt ?: 0 } ?: 0
    // What was new when the page opened stays marked while it is open; opening it is what makes it seen.
    var fresh by remember(podcast.id) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(podcast.id, episodes) {
        if (episodes.isEmpty()) return@LaunchedEffect
        if (fresh == null) {
            val seenAt = library.subscriptions.firstOrNull { it.podcast.id == podcast.id }?.seenAt
            fresh = if (seenAt == null) emptySet() else episodes.filter { (it.publishedAt ?: 0) > seenAt }.map { it.id }.toSet()
        }
        if (following) command(Command.SeenEpisodes(podcast.id, newest))
    }
    val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LazyColumn(Modifier.fillMaxSize().testTag("episodeList"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PodcastArt(podcast, 96.dp, 20.dp)
                Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (podcast.author.isNotBlank()) {
                        Text(podcast.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (following) {
                        OutlinedButton(onClick = { command(Command.Unfollow(podcast.id)) }, modifier = Modifier.testTag("follow")) {
                            Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.following), Modifier.padding(start = 6.dp), maxLines = 1)
                        }
                    } else {
                        Button(onClick = { command(Command.Follow(podcast, newest)) }, modifier = Modifier.testTag("follow")) {
                            Text(stringResource(R.string.follow), maxLines = 1)
                        }
                    }
                    val context = LocalContext.current
                    TextButton(onClick = { context.shareText(shareLine(podcast)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("sharePodcast")) {
                        Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.share), Modifier.padding(start = 6.dp), maxLines = 1)
                    }
                    fresh?.size?.takeIf { it > 0 }?.let {
                        Text(stringResource(R.string.episodes_new, it), Modifier.testTag("newEpisodes"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        when (answer) {
            Loaded.Busy -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) }
            Loaded.Failed -> item {
                Column(Modifier.padding(horizontal = 8.dp)) {
                    Notice(R.string.podcast_feed_unavailable, true)
                    TextButton(onClick = { attempt++ }, modifier = Modifier.heightIn(min = 48.dp).testTag("podcastRetry")) { Text(stringResource(R.string.retry_search)) }
                }
            }.also {
                // Without a connection the list cannot be fetched, but what was saved from this show still plays.
                val here = files.kept().filter { it.podcast.id == podcast.id }
                if (here.isNotEmpty()) {
                    item { SectionTitle(R.string.downloaded) }
                    itemsIndexed(here, key = { _, it -> "kept-${it.episode.id}" }) { index, entry -> KeptRow(index, entry, watch, files, own, write, command) }
                }
            }
            is Loaded.Ready -> {
                if (episodes.isEmpty()) item { Box(Modifier.padding(horizontal = 8.dp)) { Notice(R.string.podcast_no_episodes) } }
                itemsIndexed(episodes, key = { _, episode -> episode.id }) { index, episode ->
                    val progress = library.progressOf(podcast, episode)
                    val onAir = playback.episode?.let { it.podcast.id == podcast.id && it.episode.id == episode.id } == true
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(if (onAir) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.play)) { command(Command.PlayEpisode(podcast, episode)) }
                            .padding(start = 8.dp, top = 10.dp, bottom = 10.dp).testTag("episode-$index"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (fresh?.contains(episode.id) == true) {
                                    Box(Modifier.padding(end = 8.dp).size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                                }
                                Text(episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            val facts = listOfNotNull(
                                episode.publishedAt?.let { day.format(Date(it)) }, leftOf(progress, episode),
                                stringResource(R.string.queue_waiting).takeIf { library.queued(podcast, episode) },
                            )
                            Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            if (episode.summary.isNotBlank()) {
                                Text(episode.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            progress?.share?.takeIf { it > 0f && it < 1f }?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
                        }
                        SaveButton(podcast, episode, watch, files, "download-$index")
                        EpisodeMore(index, podcast, episode, progress?.done == true, library.queued(podcast, episode), command)
                    }
                }
            }
        }
    }
}

/** The less frequent choices for one episode: line it up to play next, or say that it has been heard. */
@Composable
private fun EpisodeMore(index: Int, podcast: Podcast, episode: Episode, done: Boolean, queued: Boolean, command: (Command) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val notices = LocalNotices.current
    val lined = stringResource(R.string.queue_added)
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("episodeMore-$index")) {
            // A heard episode keeps its check mark in sight; otherwise the three dots.
            if (done) Icon(Icons.Default.Check, stringResource(R.string.episode_more), tint = MaterialTheme.colorScheme.primary)
            else Icon(Icons.Default.MoreVert, stringResource(R.string.episode_more), tint = MaterialTheme.colorScheme.outline)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (queued) R.string.queue_remove else R.string.queue_add), Modifier.padding(vertical = 6.dp)) },
                onClick = {
                    open = false
                    if (queued) command(Command.Dequeue(podcast, episode)) else { command(Command.Enqueue(podcast, episode)); notices.show(Notice(lined)) }
                },
                modifier = Modifier.testTag("queueEpisode-$index"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (done) R.string.mark_unheard else R.string.mark_heard), Modifier.padding(vertical = 6.dp)) },
                onClick = { open = false; command(Command.MarkEpisode(podcast, episode, !done)) },
                modifier = Modifier.testTag("markEpisode-$index"),
            )
        }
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
private fun rememberSavedWatch(files: EpisodeFiles): SavedWatch {
    val watch = remember(files) { SavedWatch() }
    LaunchedEffect(watch, watch.loading) {
        while (watch.loading) {
            kotlinx.coroutines.delay(1000)
            watch.loading = false
            watch.changed()
        }
    }
    return watch
}

/** One control for the whole life of a saved episode: fetch it, stop fetching, or take it off the device again. */
@Composable
private fun SaveButton(podcast: Podcast, episode: Episode, watch: SavedWatch, files: EpisodeFiles, tag: String) {
    val state = remember(watch.beat, podcast.id, episode.id) { files.state(podcast, episode) }
    if (state == Saved.LOADING) SideEffect { watch.loading = true }
    val notices = LocalNotices.current
    val refused = stringResource(R.string.download_refused)
    val removed = stringResource(R.string.download_removed)
    val started = stringResource(R.string.download_started)
    IconButton(
        onClick = {
            when (state) {
                Saved.NO, Saved.FAILED -> notices.show(Notice(if (files.save(podcast, episode)) started else refused))
                Saved.LOADING, Saved.YES -> { files.remove(podcast, episode); notices.show(Notice(removed)) }
            }
            watch.changed()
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
            Saved.YES -> Icon(painterResource(R.drawable.downloaded), stringResource(R.string.remove_download), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A saved episode outside its show's list: enough to recognise it, play it and take it off the device. */
@Composable
private fun KeptRow(index: Int, entry: Started, watch: SavedWatch, files: EpisodeFiles, own: OwnTranscripts, write: (Started) -> Unit, command: (Command) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.play)) { command(Command.PlayEpisode(entry.podcast, entry.episode)) }
            .heightIn(min = 64.dp).padding(start = 8.dp, top = 6.dp, bottom = 6.dp).testTag("kept-$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodcastArt(entry.podcast, 48.dp, 12.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(entry.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(entry.podcast.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // A show's own text is read in the player; here is the way to one the phone writes.
        if (entry.episode.transcripts.isEmpty() && remember(watch.beat, entry.episode.id) { own.offered(entry.podcast, entry.episode) }) {
            IconButton(onClick = { write(entry) }, modifier = Modifier.testTag("keptTranscript-$index")) {
                Icon(painterResource(R.drawable.transcript), stringResource(R.string.transcript), tint = MaterialTheme.colorScheme.outline)
            }
        }
        SaveButton(entry.podcast, entry.episode, watch, files, "keptState-$index")
    }
}
