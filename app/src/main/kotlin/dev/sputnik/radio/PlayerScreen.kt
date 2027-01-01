package dev.sputnik.radio

import androidx.compose.ui.unit.Dp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun statusText(playback: Playback): String = playback.status.let { status ->
    if (status.argument == null) stringResource(status.text) else stringResource(status.text, status.argument)
}

/** The red lamp and the word that say: this is on the air now. */
@Composable
private fun LiveMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).background(OnAirRed, CircleShape))
        Text(stringResource(R.string.live), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Floating bar above the places; it stays visible while the lists scroll underneath. A tap opens the player. */
@Composable
internal fun MiniPlayer(playback: Playback, toggle: () -> Unit, favorite: Boolean, onFavorite: () -> Unit, expand: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val station = playback.station
    val episode = playback.episode
    Surface(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // An episode shows its show's picture, never letters made from the episode's title.
            if (episode != null) PodcastArt(episode.podcast, 46.dp, 10.dp) else if (station != null) StationAvatar(station, 46.dp, RoundedCornerShape(10.dp))
            Column(
                Modifier.weight(1f).heightIn(min = 50.dp).padding(start = 11.dp, end = 6.dp).testTag("expandPlayer")
                    .clickable(onClickLabel = stringResource(R.string.open_player), onClick = expand),
                verticalArrangement = Arrangement.Center,
            ) {
                // A title longer than the bar scrolls through instead of being cut off.
                val calm = LocalCalm.current
                AnimatedContent(playback.track?.label ?: playback.title, transitionSpec = { lineChange(calm) }, label = "mini title") { line ->
                    TravellingText(line, fontWeight = FontWeight.Bold)
                }
                val quiet = playback.failed || playback.buffering || !playback.active || playback.dataWarning
                // Below the song stands who plays it; without a song the station's name is above already.
                val below = listOfNotNull(
                    when {
                        episode != null && !playback.failed && !playback.buffering -> clock(episode.positionMs) + (episode.durationMs?.let { " / " + clock(it) } ?: "") + ", " + episode.podcast.title
                        quiet -> statusText(playback)
                        playback.track != null -> station?.name
                        else -> station?.inShort()?.ifBlank { null }
                    },
                    playback.remainingMs?.let { countdownLabel(it) },
                ).joinToString(", ")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (episode == null && !quiet) LiveMark()
                    Text(below, color = if (playback.failed) colors.error else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The star keeps stations; a show is followed on its own page.
            if (episode == null && station != null) Box(Modifier.testTag("miniFavorite")) {
                FavoriteStar(favorite, stringResource(if (favorite) R.string.remove else R.string.save, station.name), onFavorite)
            }
            if (playback.blocked == null) PlayButton(playback, toggle, Modifier.size(50.dp), plain = true)
            else IconButton(onClick = expand) { Icon(painterResource(R.drawable.network), stringResource(R.string.network)) }
        }
    }
}

@Composable
private fun PlayButton(playback: Playback, toggle: () -> Unit, modifier: Modifier = Modifier, shape: Shape = CircleShape, plain: Boolean = false) {
    val colours = if (plain) IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) else IconButtonDefaults.filledIconButtonColors()
    FilledIconButton(onClick = toggle, modifier = modifier, enabled = playback.blocked == null, shape = shape, colors = colours) {
        val calm = LocalCalm.current
        AnimatedContent(playback.active, transitionSpec = { signSwap(calm) }, label = "play or pause") { active ->
            if (active) Icon(painterResource(R.drawable.pause), stringResource(R.string.pause), Modifier.size(if (plain) 30.dp else 40.dp))
            else Icon(Icons.Default.PlayArrow, stringResource(R.string.play), Modifier.size(if (plain) 32.dp else 44.dp))
        }
    }
}

@Composable
internal fun PlayerScreen(
    playback: Playback,
    command: (Command) -> Unit,
    toggle: () -> Unit,
    stop: () -> Unit,
    favorite: Boolean,
    onFavorite: () -> Unit,
    recognizer: Recognizer,
    onDetails: () -> Unit = {},
    transcript: (Episode) -> Transcript = { Transcript() },
    ownTranscripts: OwnTranscripts = NoOwnTranscripts,
    files: EpisodeFiles = NoEpisodeFiles,
    live: LiveCaptions = NoLiveCaptions,
    /** What the station says about itself. */
    about: String = "",
    onDismiss: () -> Unit,
) {
    val station = playback.station ?: return
    val episode = playback.episode
    var timer by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val said by live.state.collectAsState()
    // The phone hears only what it plays itself, not what a cast device plays.
    val captioned = said.on && playback.castDevice == null
    // The player rises from where the small bar sits and sinks back there; leaving is quicker than arriving.
    val calm = LocalCalm.current
    val shown = remember { MutableTransitionState(calm).apply { targetState = true } }
    val close = { if (calm) onDismiss() else shown.targetState = false }
    LaunchedEffect(shown.currentState, shown.targetState) { if (!shown.currentState && !shown.targetState) onDismiss() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInVertically(tween(OPEN_MS, easing = Arrive)) { it / 5 } + fadeIn(tween(OPEN_MS / 2)),
            exit = slideOutVertically(tween(CLOSE_MS)) { it / 5 } + fadeOut(tween(CLOSE_MS)),
        ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // The page takes a breath of the colour of what is playing.
            val glow = tintFor(episode?.podcast?.title ?: station.name).container
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to glow.copy(alpha = .5f), .55f to Color.Transparent)))
            val colors = MaterialTheme.colorScheme
            val announced = Modifier.testTag("playerStatus").semantics { liveRegion = LiveRegionMode.Polite }
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.collapse), Modifier.size(28.dp)) }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        // A name too long for the line travels across it; with reduced motion it is cut short instead.
                        TravellingText(episode?.podcast?.title ?: station.name, Modifier.testTag("playerStation"), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            // A short word beside the name; a block of its own would push the controls down with every pause.
                            if (playback.resting) Text(statusText(playback), announced, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant, maxLines = 1)
                            else if (episode == null && playback.onAir && !playback.dataWarning) {
                                LiveMark(announced)
                                station.inShort().takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            } else if (episode != null || playback.onAir) Text(stringResource(R.string.now_playing), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    Box(Modifier.size(48.dp), Alignment.Center) { CastButton() }
                }
            }
            // The picture carries the page; everything around it stays quiet.
            val picture: @Composable (Dp) -> Unit = { size ->
                if (captioned) LiveCard(said, live, Modifier.widthIn(max = 540.dp).fillMaxWidth().height(size.coerceAtLeast(180.dp)))
                else Surface(Modifier.size(size), shape = RoundedCornerShape(24.dp), color = colors.surface, shadowElevation = 14.dp) {
                    if (episode != null) PodcastArt(episode.podcast, size, 24.dp)
                    else StationAvatar(station, size, RoundedCornerShape(24.dp), MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.ExtraBold))
                }
            }
            val details: @Composable ColumnScope.() -> Unit = {
                val track = playback.track
                if (episode != null) {
                    Column {
                        Text(episode.episode.title, Modifier.testTag("playerEpisode"), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(episode.podcast.title, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    EpisodeSeek(episode, command)
                } else if (track != null) {
                    AnimatedContent(track, transitionSpec = { lineChange(calm) }, contentKey = { it.label }, label = "song") { song -> SongTitle(song, playback.songs.contains(song), command) }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(station.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val words = about.ifBlank { station.inShort() }
                        if (words.isNotBlank()) Text(words, Modifier.testTag("playerAbout"), color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                playback.newsHome?.let { home -> NewsCard(home, playback.newsLeftMs ?: 0, command) }
                playback.castDevice?.let { device ->
                    Text(
                        if (device.isEmpty()) stringResource(R.string.casting) else stringResource(R.string.casting_to, device),
                        Modifier.testTag("castDevice"), color = colors.primary, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                // Offered only while the station names no song and the recognition app is there to ask.
                if (episode == null && track == null && playback.active && !playback.buffering && recognizer.available) {
                    RecognizeButton(recognizer)
                }
                // "On the air" stands at the top; only what needs the listener's attention gets a block of its own.
                if (!playback.resting && (!playback.onAir || playback.dataWarning)) {
                    Surface(
                        // A fixed corner, so a five-line explanation stays a block instead of swelling into an oval that clips its text.
                        shape = RoundedCornerShape(22.dp),
                        color = if (playback.failed) colors.errorContainer else colors.secondaryContainer,
                        contentColor = if (playback.failed) colors.onErrorContainer else colors.onSecondaryContainer,
                        modifier = announced.fillMaxWidth(),
                    ) {
                        Text(
                            statusText(playback), Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        )
                    }
                }
                PlaybackControls(playback, command, toggle)
                val captionable = (captionsPossible || live.languages.isNotEmpty()) && playback.castDevice == null
                // The show's own text, or one the phone can write from the saved episode.
                val readable = episode != null && (episode.episode.transcripts.isNotEmpty() || remember(episode.episode.id, reading) { ownTranscripts.offered(episode.podcast, episode.episode) })
                Row(Modifier.widthIn(max = 540.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    if (episode == null) QuickAction(
                        stringResource(R.string.favorite_short), if (favorite) R.drawable.star_filled else R.drawable.star_outline, "playerFavorite",
                        stringResource(if (favorite) R.string.remove else R.string.save, station.name), if (favorite) Gold else null, onFavorite,
                    ) else QuickAction(stringResource(R.string.speed, speedLabel(episode.speed)), R.drawable.speed, "episodeSpeed") { command(Command.Speed(nextSpeed(episode.speed))) }
                    QuickAction(playback.remainingMs?.let(::countdownLabel) ?: stringResource(R.string.timer_short), R.drawable.dark_mode, "timer", stringResource(R.string.sleep)) { timer = true }
                    if (readable) QuickAction(stringResource(R.string.transcript), R.drawable.transcript, "transcript") { reading = true }
                    // The phone captions what it plays itself, so not what a cast device plays.
                    else if (captionable) QuickAction(stringResource(if (playback.captions || live.languages.isNotEmpty()) R.string.captions else R.string.captions_off), R.drawable.captions, "captions") { captions = true }
                    QuickAction(stringResource(R.string.more), R.drawable.more, "playerMore") { more = true }
                }
                if (episode != null && playback.podcasts.queue.isNotEmpty()) EpisodeQueue(playback.podcasts.queue, command)
                if (more) MoreSheet({ more = false }) { away ->
                    val context = LocalContext.current
                    if (track != null && episode == null) {
                        MoreHeading(R.string.this_song)
                        SongChoices(track, away)
                    }
                    MoreHeading(if (episode == null) R.string.this_station else R.string.this_episode)
                    if (episode == null) {
                        val last = playback.history.entries.firstOrNull { it.stationName == station.name && it.track != track }?.track?.label
                        MoreRow(R.drawable.history, stringResource(R.string.what_was_on), "tracks", last) { away(); tracks = true }
                        MoreRow(R.drawable.sound_bars, stringResource(R.string.sound_quality), "quality", playback.stream?.let { streamLabel(it) }) { away(); quality = true }
                        MoreRow(R.drawable.info, stringResource(R.string.about_station), "aboutStation", stringResource(R.string.about_info)) { away(); onDetails() }
                        shareText(station)?.let { text -> MoreRow(R.drawable.share, stringResource(R.string.share_station), "shareStation") { away(); context.shareText(text) } }
                    } else {
                        SaveRow(Started(episode.podcast, episode.episode), files, away) { deleting = true }
                        MoreRow(R.drawable.share, stringResource(R.string.share), "shareEpisode") { away(); context.shareText(shareLine(episode.podcast, episode.episode)) }
                        if (readable && captionable) MoreRow(R.drawable.captions, stringResource(R.string.captions), "captions") { away(); captions = true }
                    }
                    if (playback.failed) MoreRow(R.drawable.warning, stringResource(R.string.diagnostics), "diagnostics") { away(); diagnostics = true }
                    MoreRow(R.drawable.stop_circle, stringResource(R.string.end_playback), "playerStop") { away(); stop(); onDismiss() }
                }
                // What went wrong is explained where it is noticed, not only behind "More".
                if (playback.failed) TextButton(onClick = { diagnostics = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("diagnosticsHere")) { Text(stringResource(R.string.diagnostics)) }
            }
            // In a low, wide window the station sits beside the controls, so play and pause need no scrolling.
            BoxWithConstraints(Modifier.safeDrawingPadding()) {
                // Over the picture, below the name: at the bottom it would cover the buttons that were just used.
                NoticeBar(LocalNotices.current, Modifier.align(Alignment.TopCenter).padding(top = 60.dp).zIndex(1f))
                if (maxWidth > maxHeight && maxHeight < 600.dp) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        header()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(0.34f), Alignment.Center) { picture(minOf(this@BoxWithConstraints.maxHeight * 0.55f, this@BoxWithConstraints.maxWidth * 0.28f)) }
                            Column(
                                Modifier.weight(0.66f).verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                content = details,
                            )
                        }
                    }
                } else {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        header()
                        // On a low phone the picture gives way, so that play stays on the first page.
                        picture(minOf(this@BoxWithConstraints.maxWidth - 64.dp, this@BoxWithConstraints.maxHeight * 0.4f, 360.dp))
                        Spacer(Modifier.height(2.dp))
                        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), content = details)
                    }
                }
            }
        }
        }
        if (deleting && episode != null) {
            val notices = LocalNotices.current
            val removed = stringResource(R.string.download_removed)
            DeleteEpisodesDialog(listOf(Started(episode.podcast, episode.episode)), remember { files.bytes(episode.podcast, episode.episode) }, { deleting = false }) {
                files.remove(episode.podcast, episode.episode)
                notices.show(Notice(removed))
            }
        }
        if (timer) SleepDialog(playback.remainingMs, { command(it); timer = false }, { timer = false })
        if (tracks) TracksDialog(playback, command) { tracks = false }
        if (quality) QualityDialog(playback, station, command) { quality = false }
        if (diagnostics) DiagnosticsDialog(playback) { diagnostics = false }
        if (captions) CaptionsDialog(
            playback.captions, { command(Command.Captions(it)) }, live,
            if (episode != null) guessSpoken(episode.podcast, episode.episode) else spokenOn(station),
        ) { captions = false }
        if (reading && episode != null) {
            if (episode.episode.transcripts.isNotEmpty()) TranscriptScreen(episode, { ownTranscripts.published(episode.podcast, it) { transcript(it) } }, command) { reading = false }
            else OwnTranscriptPage(episode, ownTranscripts, command) { reading = false }
        }
    }
}

/** What plays after this episode, in order. A tap starts an entry now; the cross takes it out of the line. */
@Composable
private fun EpisodeQueue(queue: List<Started>, command: (Command) -> Unit) {
    Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().testTag("episodeQueue"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.queue_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        queue.forEachIndexed { index, entry ->
            Surface(
                onClick = { command(Command.PlayEpisode(entry.podcast, entry.episode)) },
                modifier = Modifier.fillMaxWidth().testTag("queued-$index"), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
            ) {
                Row(Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PodcastArt(entry.podcast, 40.dp, 10.dp)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        Text(entry.episode.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.podcast.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { command(Command.Dequeue(entry.podcast, entry.episode)) }, modifier = Modifier.testTag("unqueue-$index")) {
                        Icon(Icons.Default.Close, stringResource(R.string.queue_remove))
                    }
                }
            }
        }
    }
}

/** One of the four things most often wanted next, as a round button with its name below. */
@Composable
private fun RowScope.QuickAction(label: String, icon: Int, tag: String, spoken: String = label, tint: Color? = null, act: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = act).padding(vertical = 4.dp).testTag(tag).semantics(mergeDescendants = true) { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(shape = CircleShape, color = colours.surface, border = BorderStroke(1.dp, colours.outlineVariant)) {
            Box(Modifier.size(54.dp), Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint ?: colours.onSurface) }
        }
        Text(label, Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** What is wanted less often, sorted by whether it is about the song or the station. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(dismiss: () -> Unit, content: @Composable ColumnScope.(away: () -> Unit) -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp).testTag("moreSheet")) { content(dismiss) }
    }
}

@Composable
private fun MoreHeading(label: Int) =
    Text(stringResource(label), Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Keeps the playing episode on the phone, stops that, or asks to take it off again. */
@Composable
private fun SaveRow(entry: Started, files: EpisodeFiles, away: () -> Unit, delete: () -> Unit) {
    val watch = rememberSavedWatch(files)
    val state = remember(watch.beat, entry.key) { files.state(entry.podcast, entry.episode) }
    if (state == Saved.LOADING) SideEffect { watch.loading = true }
    val notices = LocalNotices.current
    val started = stringResource(R.string.download_started)
    val refused = stringResource(R.string.download_refused)
    val removed = stringResource(R.string.download_removed)
    val label = when (state) {
        Saved.NO -> R.string.download
        Saved.LOADING -> R.string.downloading
        Saved.FAILED -> R.string.download_failed
        Saved.YES -> R.string.remove_download
    }
    MoreRow(if (state == Saved.YES) R.drawable.downloaded else R.drawable.download, stringResource(label), "playerDownload") {
        away()
        when (state) {
            Saved.NO, Saved.FAILED -> notices.show(Notice(if (files.save(entry.podcast, entry.episode)) started else refused))
            Saved.LOADING -> { files.remove(entry.podcast, entry.episode); notices.show(Notice(removed)) }
            Saved.YES -> delete()
        }
    }
}

@Composable
internal fun MoreRow(icon: Int, label: String, tag: String, note: String? = null, act: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = act).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            if (!note.isNullOrBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaybackControls(playback: Playback, command: (Command) -> Unit, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (playback.episode != null) {
            JumpButton("−15", R.string.jump_back, "jumpBack") { command(Command.Jump(-15_000)) }
        } else {
            IconButton(
                onClick = { command(Command.Skip(-1)) }, enabled = playback.canSkip, modifier = Modifier.size(56.dp).testTag("previous"),
            ) { Icon(painterResource(R.drawable.previous), stringResource(R.string.previous), Modifier.size(34.dp)) }
        }
        PlayButton(playback, toggle, Modifier.size(84.dp), CircleShape)
        if (playback.episode != null) {
            JumpButton("+30", R.string.jump_forward, "jumpForward") { command(Command.Jump(30_000)) }
        } else {
            IconButton(
                onClick = { command(Command.Skip(1)) }, enabled = playback.canSkip, modifier = Modifier.size(56.dp).testTag("next"),
            ) { Icon(painterResource(R.drawable.next), stringResource(R.string.next), Modifier.size(34.dp)) }
        }
    }
}

/** A step within an episode, labelled with its size the way podcast players do. */
@Composable
private fun JumpButton(label: String, description: Int, tag: String, onClick: () -> Unit) {
    val spoken = stringResource(description)
    IconButton(onClick = onClick, modifier = Modifier.size(56.dp).testTag(tag).semantics { contentDescription = spoken }) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

internal fun speedLabel(speed: Float): String = if (speed % 1f == 0f) speed.toInt().toString() else "%.1f".format(speed)

/** Where the listener is in the episode; dragging moves there once the finger lifts, so the sound does not stutter along. */
@Composable
private fun EpisodeSeek(episode: EpisodeOnAir, command: (Command) -> Unit) {
    val length = episode.durationMs?.takeIf { it > 0 }
    var dragged by remember { mutableStateOf<Float?>(null) }
    val position = dragged?.let { (it * (length ?: 0)).toLong() } ?: episode.positionMs
    val spoken = stringResource(R.string.episode_position)
    Column(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
        Slider(
            value = dragged ?: if (length == null) 0f else (episode.positionMs.toFloat() / length).coerceIn(0f, 1f),
            onValueChange = { dragged = it },
            onValueChangeFinished = { dragged?.let { share -> length?.let { command(Command.Seek((share * it).toLong())) } }; dragged = null },
            enabled = length != null,
            modifier = Modifier.testTag("episodeSeek").semantics { contentDescription = spoken },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(clock(position), Modifier.weight(1f).testTag("episodeAt"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (length != null) Text("−" + clock((length - position).coerceAtLeast(0)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What is heard right now, and the station's other streams. */
@Composable
private fun QualityDialog(playback: Playback, station: Station, command: (Command) -> Unit, dismiss: () -> Unit) {
    val profile = playback.connection?.let(playback.profiles::forNetwork)
    val mode = if (playback.pinned) R.string.manual else profile?.mode?.label ?: R.string.auto
    val current = playback.stream
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.sound_quality)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(mode), fontWeight = FontWeight.Bold)
                if (current != null) Text(stringResource(R.string.listed) + ": " + streamLabel(current), style = MaterialTheme.typography.bodySmall)
                // What the decoder measures is an estimate and may differ from the listing, for example with variable bitrate.
                if (playback.active && !playback.buffering && current != null) {
                    val measured = playback.detectedKbps?.let { "≈ " + stringResource(R.string.bitrate, it) } ?: stringResource(R.string.unknown_value)
                    Text(stringResource(R.string.detected) + ": " + measured, Modifier.testTag("detected"), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { command(Command.Choose(null)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("networkChoice")) { Text(stringResource(R.string.network_choice)) }
                station.streams.forEach { stream ->
                    val allowed = profile?.permits(stream) ?: false
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = allowed) { command(Command.Choose(stream)) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = stream == current, onClick = null, enabled = allowed)
                        Text(streamLabel(stream), Modifier.padding(start = 10.dp), color = LocalContentColor.current.copy(alpha = if (allowed) 1f else .5f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("qualityClose")) { Text(stringResource(R.string.close)) } },
    )
}

private val OnAirRed = Color(0xFFD9364A)
private val ShazamBlue = Color(0xFF0088FF)

/** Hands over to the recognition app and says how the title finds its way back. */
@Composable
private fun RecognizeButton(recognizer: Recognizer) {
    var started by remember { mutableStateOf(false) }
    // Shazam's own blue makes the button recognizable; its logo is theirs and is not drawn here.
    Button(
        onClick = { recognizer.start(); started = true },
        modifier = Modifier.heightIn(min = 48.dp).testTag("recognize"),
        colors = ButtonDefaults.buttonColors(containerColor = ShazamBlue, contentColor = Color.White),
    ) {
        Icon(painterResource(R.drawable.music_note), null, Modifier.size(18.dp))
        Text(stringResource(R.string.recognize), Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (started) {
        Text(
            stringResource(R.string.recognize_opened),
            Modifier.testTag("recognizeHint"), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
        )
    }
}
