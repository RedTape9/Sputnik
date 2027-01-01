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
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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

/** Where the podcast pages are: the way in with search and chart, what is on the device, or one show with its episodes. */
internal sealed interface PodcastRoute {
    data object Browse : PodcastRoute
    data object Downloads : PodcastRoute
    data object Transcripts : PodcastRoute
    data class Show(val podcast: Podcast, val cameFrom: PodcastRoute = Browse) : PodcastRoute
}

/** A catalog that knows nothing, for previews and for tests that are not about podcasts. */
internal object NoPodcasts : PodcastCatalog {
    override fun search(term: String, country: String) = emptyList<Podcast>()
    override fun top(country: String) = emptyList<Podcast>()
    override fun episodes(podcast: Podcast) = emptyList<Episode>()
}

/** The catalog is asked off the main thread. Tests replace this so that answers arrive at once. */
internal var podcastLoading: CoroutineDispatcher = Dispatchers.IO

internal sealed interface Loaded<out T> {
    data object Busy : Loaded<Nothing>
    data object Failed : Loaded<Nothing>
    data class Ready<T>(val value: T) : Loaded<T>
}

@Composable
internal fun <T> loaded(key: Any?, attempt: Int, ask: () -> T): Loaded<T> =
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

@Composable
internal fun leftOf(progress: Progress?, episode: Episode): String? {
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
    /** The small player, as on the main pages. */
    mini: @Composable () -> Unit = {},
    files: EpisodeFiles = NoEpisodeFiles,
    ownTranscripts: OwnTranscripts = NoOwnTranscripts,
    browsing: PodcastBrowsing = rememberPodcastBrowsing(),
    /** The bar with the places of the app. */
    places: @Composable () -> Unit = {},
    dismiss: () -> Unit,
) {
    var writing by remember { mutableStateOf<Started?>(null) }
    val picking = remember(route) { Picking() }
    val first = remember { route }
    val back = {
        when {
            picking.active -> picking.end()
            route == PodcastRoute.Browse && browsing.genre != null -> browsing.choose(null)
            // Back leads out of the page that was opened first, wherever it was opened from.
            route == first -> dismiss()
            route is PodcastRoute.Show -> navigate(route.cameFrom)
            route == PodcastRoute.Downloads || route == PodcastRoute.Transcripts -> navigate(PodcastRoute.Browse)
            else -> dismiss()
        }
    }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, modifier = Modifier.testTag("podcastBack")) {
                        if (picking.active) Icon(Icons.Default.Close, stringResource(R.string.pick_end))
                        else Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.podcast_back))
                    }
                    Text(
                        when {
                            picking.active -> stringResource(R.string.picked, picking.picked.size)
                            // The page of a show carries its name large, right below.
                            route is PodcastRoute.Show -> ""
                            route == PodcastRoute.Downloads -> stringResource(R.string.downloaded)
                            route == PodcastRoute.Transcripts -> stringResource(R.string.transcripts)
                            else -> stringResource(R.string.podcasts)
                        },
                        Modifier.padding(start = 4.dp).weight(1f).testTag("podcastTitle"),
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (route is PodcastRoute.Show && !picking.active) {
                        val context = LocalContext.current
                        IconButton(onClick = { context.shareText(shareLine(route.podcast)) }, modifier = Modifier.testTag("sharePodcast")) { Icon(painterResource(R.drawable.share), stringResource(R.string.share)) }
                    }
                    if (picking.possible && !picking.active) PickButton(picking)
                }
                Box(Modifier.weight(1f)) {
                    when (route) {
                        PodcastRoute.Browse -> BrowsePodcasts(catalog, browsing, playback.podcasts, navigate, files, ownTranscripts, command)
                        PodcastRoute.Downloads -> DownloadsPage(
                            playback, files, ownTranscripts, picking, { writing = it }, { navigate(PodcastRoute.Show(it, PodcastRoute.Downloads)) }, command,
                        )
                        PodcastRoute.Transcripts -> TranscriptsPage(ownTranscripts, writing, { writing = it }) { entry, at ->
                            if (playback.episode?.let { Started(it.podcast, it.episode).key } != entry.key) command(Command.PlayEpisode(entry.podcast, entry.episode))
                            command(Command.Seek(at))
                        }
                        is PodcastRoute.Show -> ShowPage(route.podcast, catalog, playback, command, files, ownTranscripts, picking) { writing = it }
                    }
                    // While picking, the message moves up: the buttons below must stay in reach.
                    NoticeBar(LocalNotices.current, Modifier.align(Alignment.BottomCenter).padding(bottom = if (picking.active) 64.dp else 0.dp))
                }
                writing?.let { entry ->
                    val live = playback.episode?.takeIf { it.podcast.id == entry.podcast.id && it.episode.id == entry.episode.id }
                    val place = playback.podcasts.progressOf(entry.podcast, entry.episode)
                    val shown = live ?: EpisodeOnAir(entry.podcast, entry.episode, place?.positionMs ?: 0, entry.episode.durationMs, 1f)
                    val act: (Command) -> Unit = { asked ->
                        // Another episode may be playing: the tapped passage belongs to this one, so this one starts first.
                        if (asked is Command.Seek && live == null) command(Command.PlayEpisode(entry.podcast, entry.episode))
                        command(asked)
                    }
                    if (entry.episode.transcripts.isEmpty()) OwnTranscriptPage(shown, ownTranscripts, act) { writing = null }
                    else TranscriptScreen(shown, { ownTranscripts.published(entry.podcast, it) { catalog.transcript(it) } }, act) { writing = null }
                }
                if (playback.stationId != null) {
                    mini()
                }
                if (!picking.active) places()
            }
        }
    }
}

@Composable
private fun BrowsePodcasts(
    catalog: PodcastCatalog,
    browsing: PodcastBrowsing,
    library: PodcastLibrary,
    navigate: (PodcastRoute) -> Unit,
    files: EpisodeFiles,
    own: OwnTranscripts,
    command: (Command) -> Unit,
) {
    var attempt by remember { mutableStateOf(0) }
    val home = LocalConfiguration.current.locales[0].country
    val country = browsing.country(home)
    val asked = browsing.asked
    val searching = asked.isNotBlank()
    val genre = browsing.genre
    val question: Any = if (searching) asked to country else browsing.chartQuestion(home)
    // Coming back from a show finds the list as it was left, without asking again.
    val known = browsing.known(question)
    val answer = if (known != null) Loaded.Ready(known) else loaded(question, attempt) {
        browsing.answer(question) { if (searching) catalog.search(asked, country) else browsing.chart(catalog, home) }
    }
    val fitting = remember(answer, browsing.language) { (answer as? Loaded.Ready)?.value.orEmpty().spokenIn(browsing.language) }
    val shown = if (searching && genre != null) fitting.filter { it.isAbout(genre) } else fitting
    LazyColumn(Modifier.fillMaxSize().testTag("podcastList"), state = browsing.list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = browsing.typed, onValueChange = { browsing.typed = it; if (it.isBlank()) browsing.asked = "" }, singleLine = true,
                placeholder = { Text(stringResource(R.string.podcast_search)) },
                trailingIcon = {
                    IconButton(onClick = { browsing.asked = browsing.typed.trim() }, modifier = Modifier.testTag("podcastSearch")) {
                        Icon(Icons.Default.Search, stringResource(R.string.podcasts_discover))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { browsing.asked = browsing.typed.trim() }),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).testTag("podcastQuery"),
            )
        }
        item(key = "filter") { PodcastFilterRow(browsing, Modifier.padding(bottom = 4.dp).layout { row, limits ->
            // The row runs to the edges of the screen, past the margin of the list.
            val placed = row.measure(limits.copy(maxWidth = limits.maxWidth + 24.dp.roundToPx()))
            layout(limits.maxWidth, placed.height) { placed.place(-12.dp.roundToPx(), 0) }
        }, counts = genresOf(fitting).takeIf { searching }) }
        // With a genre chosen the page is about that genre alone.
        if (!searching && genre == null) item {
            Column {
            // What is on the device comes first: it is what still plays in a tunnel or on a plane.
            val (count, bytes) = produceState(0 to 0L, files) { value = withContext(podcastLoading) { files.kept().size to files.bytes() } }.value
            DownloadsEntry(count, bytes, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { navigate(PodcastRoute.Downloads) }
            val texts = produceState(-1, own) { value = withContext(podcastLoading) { own.all().size } }.value
            if (texts > 0 || texts == 0 && own.languages.isNotEmpty()) TranscriptsEntry(texts, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { navigate(PodcastRoute.Transcripts) }
            }
        }
        val chart = shown.takeIf { !searching && genre == null }.orEmpty()
        if (chart.isNotEmpty()) item(key = "stage") {
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("podcastStage")) {
                itemsIndexed(chart.take(STAGE), key = { _, it -> "stage-${it.id}" }) { index, show -> StageCard(index, show) { navigate(PodcastRoute.Show(show)) } }
            }
        }
        if (!searching && genre == null && library.subscriptions.isNotEmpty()) {
            item { SectionTitle(R.string.podcast_following) }
            item(key = "followed") {
                LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(library.subscriptions, key = { it.podcast.id }) { followed ->
                        Column(
                            Modifier.width(112.dp).testTag("following-${followed.podcast.id}").clickable(role = Role.Button) { navigate(PodcastRoute.Show(followed.podcast)) },
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PodcastArt(followed.podcast, 112.dp, 18.dp)
                            Text(followed.podcast.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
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
                if (shown.isEmpty()) item {
                    Column(Modifier.padding(horizontal = 8.dp)) {
                        val narrowed = answer.value.isNotEmpty() || genre != null
                        Notice(if (narrowed) R.string.genre_none else R.string.podcast_none)
                        if (narrowed) TextButton(onClick = { if (genre != null) browsing.choose(null) else browsing.language = null }, modifier = Modifier.heightIn(min = 48.dp).testTag("genreAll")) { Text(stringResource(R.string.genre_all)) }
                    }
                }
                items(shown, key = { "found-${it.id}" }) { show ->
                    val following = library.follows(show.id)
                    ShowRow(show, following, { command(if (following) Command.Unfollow(show.id) else Command.Follow(show, System.currentTimeMillis())) }) { navigate(PodcastRoute.Show(show)) }
                }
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

private const val STAGE = 6

/** One of the most heard shows, large: its own picture, darkened below so that the name can be read on any of them. */
@Composable
private fun StageCard(index: Int, podcast: Podcast, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.width(300.dp).height(168.dp).testTag("stage-$index"), shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp) {
        Box {
            PodcastArt(podcast, 300.dp, 0.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to Color(0x33161A2E), 1f to Color(0xE6161A2E))))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.podcast_place, index + 1), color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text(podcast.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ShowRow(podcast: Podcast, following: Boolean, follow: () -> Unit, open: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open)
                .heightIn(min = 92.dp).padding(start = 8.dp, top = 10.dp, bottom = 10.dp).testTag("show-${podcast.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodcastArt(podcast, 72.dp, 14.dp)
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(podcast.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (podcast.author.isNotBlank()) {
                    Text(podcast.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = follow, modifier = Modifier.testTag("followRow-${podcast.id}")) {
                if (following) Icon(Icons.Default.Check, stringResource(R.string.podcast_unfollow_named, podcast.title), tint = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Default.Add, stringResource(R.string.podcast_follow_named, podcast.title))
            }
        }
        HorizontalDivider(Modifier.padding(start = 94.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private enum class Which { ALL, NEW, SAVED }

/** The picture of the show on a soft ground of its own colours, and what it says about itself. */
@Composable
private fun ShowHead(podcast: Podcast, about: String, fresh: Int) {
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
            SoftPicture(podcast.artwork, tintFor(podcast.title).container, Modifier.matchParentSize())
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PodcastArt(podcast, 112.dp, 16.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(podcast.title, Modifier.testTag("showTitle"), color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (podcast.author.isNotBlank()) Text(podcast.author, color = Color(0xFFE3E5EC), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (fresh > 0) Text(stringResource(R.string.episodes_new, fresh), Modifier.testTag("newEpisodes"), style = MaterialTheme.typography.labelLarge, color = Fresh)
                }
            }
        }
        if (about.isNotBlank()) {
            var whole by rememberSaveable(podcast.id) { mutableStateOf(false) }
            var longer by remember(about) { mutableStateOf(false) }
            Column(Modifier.clickable(enabled = longer || whole, onClickLabel = stringResource(if (whole) R.string.read_less else R.string.read_more)) { whole = !whole }.testTag("showAbout")) {
                Text(about, style = MaterialTheme.typography.bodyMedium, maxLines = if (whole) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) longer = it.hasVisualOverflow })
                if (longer || whole) Text(stringResource(if (whole) R.string.read_less else R.string.read_more), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ShowPage(podcast: Podcast, catalog: PodcastCatalog, playback: Playback, command: (Command) -> Unit, files: EpisodeFiles, own: OwnTranscripts, picking: Picking, write: (Started) -> Unit) {
    val watch = rememberSavedWatch(files)
    var attempt by remember(podcast.id) { mutableStateOf(0) }
    val answer = loaded(podcast.id, attempt) { catalog.feed(podcast) }
    val library = playback.podcasts
    val following = library.follows(podcast.id)
    val feed = (answer as? Loaded.Ready)?.value
    val episodes = feed?.episodes.orEmpty()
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
    SideEffect { picking.possible = episodes.isNotEmpty() }
    val here = remember(watch.beat, podcast.id) { files.kept().filter { it.podcast.id == podcast.id } }
    var which by rememberSaveable(podcast.id) { mutableStateOf(Which.ALL) }
    val listed = when (which) {
        Which.ALL -> episodes
        Which.NEW -> episodes.filter { fresh?.contains(it.id) == true }
        Which.SAVED -> episodes.filter { one -> here.any { it.episode.id == one.id } }
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("episodeList"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item(key = "about") {
                ShowHead(podcast, feed?.about.orEmpty().ifEmpty { podcast.about }, fresh?.size ?: 0)
            }
            item(key = "main buttons") {
                val going = library.unfinished.firstOrNull { it.podcast.id == podcast.id }?.episode
                val lead = going ?: episodes.maxByOrNull { it.publishedAt ?: 0 }
                Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { lead?.let { command(Command.PlayEpisode(podcast, it)) } }, enabled = lead != null,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("playShow"),
                    ) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(22.dp))
                        Text(stringResource(if (going != null) R.string.play_on else R.string.play_newest), Modifier.padding(start = 6.dp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (following) OutlinedButton(onClick = { command(Command.Unfollow(podcast.id)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("follow")) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.following), Modifier.padding(start = 6.dp), maxLines = 1)
                    } else OutlinedButton(onClick = { command(Command.Follow(podcast, newest)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("follow")) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.follow), Modifier.padding(start = 6.dp), maxLines = 1)
                    }
                }
            }
            if (episodes.isNotEmpty()) item(key = "which") {
                Pills(
                    listOf(
                        Triple(stringResource(R.string.filter_all), "whichAll", which == Which.ALL),
                        Triple(stringResource(R.string.filter_new, fresh?.size ?: 0), "whichNew", which == Which.NEW),
                        Triple(stringResource(R.string.filter_saved, here.size), "whichSaved", which == Which.SAVED),
                    ), Modifier.offset(x = (-12).dp),
                ) { which = Which.entries[it] }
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
                    if (here.isNotEmpty()) {
                        item { SectionTitle(R.string.downloaded) }
                        itemsIndexed(here, key = { _, it -> "kept-${it.episode.id}" }) { index, entry ->
                            val kept = remember(watch.beat, entry) { files.look(entry) }
                            if (kept.state == Saved.LOADING) SideEffect { watch.loading = true }
                            if (kept.state != Saved.NO) KeptRow(index, kept, library, watch, files, own, picking, write, command)
                        }
                    }
                }
                is Loaded.Ready -> {
                    if (listed.isEmpty()) item { Box(Modifier.padding(horizontal = 8.dp)) { Notice(R.string.podcast_no_episodes) } }
                    itemsIndexed(listed, key = { _, episode -> episode.id }) { index, episode ->
                        val progress = library.progressOf(podcast, episode)
                        val onAir = playback.episode?.let { it.podcast.id == podcast.id && it.episode.id == episode.id } == true
                        val more = episode.summary.isNotBlank()
                        var open by rememberSaveable(episode.id) { mutableStateOf(false) }
                        val play = { command(Command.PlayEpisode(podcast, episode)) }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(if (onAir) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                // The round button plays; the text tells more about the episode, if there is more.
                                .playOrPick(picking, Started(podcast, episode).key, stringResource(if (more) R.string.details else R.string.play)) { if (more) open = !open else play() }
                                .padding(start = 8.dp, top = 10.dp, bottom = 10.dp).testTag("episode-$index"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (picking.active) Checkbox(Started(podcast, episode).key in picking.picked, null, Modifier.padding(end = 12.dp))
                            else PlayRound(index, episode, begun = progress?.share?.let { it > 0f && it < 1f } == true, play)
                            Column(Modifier.padding(start = if (picking.active) 0.dp else 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val facts = listOfNotNull(
                                    episode.publishedAt?.let { day.format(Date(it)) }, leftOf(progress, episode),
                                    stringResource(R.string.queue_waiting).takeIf { library.queued(podcast, episode) },
                                    // While picking, the button that tells it is not there.
                                    stringResource(R.string.downloaded).takeIf { picking.active && here.any { it.episode.id == episode.id } },
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (fresh?.contains(episode.id) == true) NewMark()
                                    Text(facts.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (open) Text(episode.summary, Modifier.padding(top = 4.dp).testTag("episodeAbout-$index"), style = MaterialTheme.typography.bodyMedium)
                                progress?.share?.takeIf { it > 0f && it < 1f }?.let { ThinBar(it, Modifier.fillMaxWidth().padding(top = 4.dp)) }
                            }
                            if (!picking.active) {
                                SaveButton(podcast, episode, watch, files, "download-$index")
                                val text = if (episode.transcripts.isNotEmpty()) true else if (own.offered(podcast, episode)) own.has(podcast, episode) else null
                                EpisodeMore(index, podcast, episode, progress?.done == true, library.queued(podcast, episode), text, { write(Started(podcast, episode)) }, command)
                            }
                        }
                    }
                }
            }
        }
        if (picking.active) {
            val shown = if (answer == Loaded.Failed) here else listed.map { Started(podcast, it) }
            val (saved, open) = shown.filter { it.key in picking.picked }.partition { one -> here.any { it.key == one.key } }
            PickingBar(picking, shown.map { it.key }, open, saved, files, watch)
        }
    }
}

@Composable
private fun PlayRound(index: Int, episode: Episode, begun: Boolean, play: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    FilledIconButton(
        onClick = play, modifier = Modifier.size(48.dp).padding(2.dp).testTag("playEpisode-$index"),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (begun) colours.primary else colours.surfaceVariant, contentColor = if (begun) colours.onPrimary else colours.onSurface),
    ) { Icon(Icons.Default.PlayArrow, stringResource(R.string.play_episode, episode.title)) }
}

/** The less frequent choices for one episode: line it up to play next, or say that it has been heard. */
@Composable
private fun EpisodeMore(
    index: Int, podcast: Podcast, episode: Episode, done: Boolean, queued: Boolean,
    /** Whether there is a text to read, or one can only be written; null when neither. */
    text: Boolean?, read: () -> Unit, command: (Command) -> Unit,
) {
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
            if (text != null) DropdownMenuItem(
                text = { Text(stringResource(if (text) R.string.transcript else R.string.own_transcript_make), Modifier.padding(vertical = 6.dp)) },
                onClick = { open = false; read() },
                modifier = Modifier.testTag("writeEpisode-$index"),
            )
        }
    }
}
