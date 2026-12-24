package dev.sputnik.radio

import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.unit.Dp
import android.content.Intent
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
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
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

/** Floating bar above the system navigation; it stays visible while the lists scroll underneath. */
@Composable
internal fun MiniPlayer(playback: Playback, toggle: () -> Unit, stop: () -> Unit, expand: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            playback.station?.let {
                Box {
                    // An episode shows its show's picture, never letters made from the episode's title.
                    playback.episode?.let { on -> PodcastArt(on.podcast, 48.dp, 10.dp) } ?: StationAvatar(it, 48.dp, RoundedCornerShape(10.dp))
                }
            }
            Column(
                Modifier.weight(1f).heightIn(min = 52.dp).padding(start = 12.dp, end = 10.dp).testTag("expandPlayer")
                    .clickable(onClickLabel = stringResource(R.string.open_player), onClick = expand),
                verticalArrangement = Arrangement.Center,
            ) {
                // A title longer than the bar scrolls through instead of being cut off.
                val calm = LocalCalm.current
                AnimatedContent(playback.track?.label ?: playback.title, transitionSpec = { lineChange(calm) }, label = "mini title") { line ->
                    TravellingText(line, fontWeight = FontWeight.SemiBold)
                }
                val timer = playback.remainingMs?.let { "  ·  " + countdownLabel(it) }.orEmpty()
                val place = playback.episode?.takeIf { !playback.failed && !playback.buffering }?.let { on ->
                    clock(on.positionMs) + (on.durationMs?.let { " / " + clock(it) } ?: "")
                }
                Text(
                    (place ?: statusText(playback)) + timer,
                    color = if (playback.failed) colors.error else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (playback.blocked == null) PlayButton(playback, toggle, Modifier.size(52.dp), plain = true)
            else IconButton(onClick = expand) { Icon(painterResource(R.drawable.network), stringResource(R.string.network)) }
            IconButton(onClick = stop, modifier = Modifier.testTag("miniStop")) { Icon(painterResource(R.drawable.stop), stringResource(R.string.stop)) }
        }
    }
}

@Composable
private fun PlayButton(playback: Playback, toggle: () -> Unit, modifier: Modifier = Modifier, shape: Shape = CircleShape, plain: Boolean = false) {
    val colours = if (plain) IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) else IconButtonDefaults.filledIconButtonColors()
    FilledIconButton(onClick = toggle, modifier = modifier, enabled = playback.blocked == null, shape = shape, colors = colours) {
        val calm = LocalCalm.current
        AnimatedContent(playback.active, transitionSpec = { signSwap(calm) }, label = "play or pause") { active ->
            if (active) Icon(painterResource(R.drawable.pause), stringResource(R.string.pause))
            else Icon(Icons.Default.PlayArrow, stringResource(R.string.play))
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
    live: LiveCaptions = NoLiveCaptions,
    onDismiss: () -> Unit,
) {
    val station = playback.station ?: return
    val episode = playback.episode
    var timer by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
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
            val colors = MaterialTheme.colorScheme
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.collapse), Modifier.size(28.dp)) }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            stringResource(R.string.now_playing), textAlign = TextAlign.Center, color = colors.onSurfaceVariant, maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = shrinkFloor(), maxFontSize = 13.sp, stepSize = 0.5.sp),
                        )
                        // A name too long for the line travels across it; with reduced motion it is cut short instead.
                        TravellingText(episode?.podcast?.title ?: station.name, Modifier.testTag("playerStation"), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                    }
                    // The star keeps stations; a show is followed on its own page.
                    if (episode == null) Box(Modifier.testTag("playerFavorite")) {
                        FavoriteStar(favorite, stringResource(if (favorite) R.string.remove else R.string.save, station.name), onFavorite)
                    } else Spacer(Modifier.size(48.dp))
                }
            }
            // The picture carries the page; everything around it stays quiet.
            val picture: @Composable (Dp) -> Unit = { size ->
                if (captioned) LiveCard(said, live, Modifier.widthIn(max = 540.dp).fillMaxWidth().height(size.coerceAtLeast(180.dp)))
                else Surface(Modifier.size(size), shape = RoundedCornerShape(20.dp), color = colors.surface, shadowElevation = 14.dp) {
                    if (episode != null) PodcastArt(episode.podcast, size, 20.dp)
                    else StationAvatar(station, size, RoundedCornerShape(20.dp), MaterialTheme.typography.displayMedium)
                }
            }
            val details: @Composable ColumnScope.() -> Unit = {
                if (episode != null) {
                    TravellingText(episode.episode.title, Modifier.testTag("playerEpisode"), style = MaterialTheme.typography.headlineSmall)
                    EpisodeSeek(episode, command)
                }
                playback.newsHome?.let { home -> NewsCard(home, playback.newsLeftMs ?: 0, command) }
                playback.castDevice?.let { device ->
                    Text(
                        if (device.isEmpty()) stringResource(R.string.casting) else stringResource(R.string.casting_to, device),
                        Modifier.testTag("castDevice"), color = colors.primary, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                playback.track?.let { current ->
                    AnimatedContent(current, transitionSpec = { lineChange(calm) }, contentKey = { it.label }, label = "song") { song ->
                        SongRow(song, playback.songs.contains(song), command, stacked = true)
                    }
                }
                // Offered only while the station names no song and the recognition app is there to ask.
                if (episode == null && playback.track == null && playback.active && !playback.buffering && recognizer.available) {
                    RecognizeButton(recognizer)
                }
                val announced = Modifier.testTag("playerStatus").semantics { liveRegion = LiveRegionMode.Polite }
                if (episode != null && playback.onAir) {
                    // The seek bar above already says that the episode is running and where.
                } else if (playback.onAir && !playback.dataWarning) {
                    // "On the air" is a state, not something to press: a lit dot and a word, no button shape.
                    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).background(OnAirRed, CircleShape))
                        Text(statusText(playback), announced, style = MaterialTheme.typography.labelLarge)
                        HorizontalDivider(Modifier.weight(1f).padding(horizontal = 4.dp), thickness = 3.dp, color = colors.surfaceVariant)
                        val about = station.tags.firstOrNull()?.replaceFirstChar(Char::uppercase)
                        if (episode == null && about != null) Text(about, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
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
                PlaybackControls(playback, command, toggle) { stop(); onDismiss() }
                Row(Modifier.widthIn(max = 540.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(
                        playback.remainingMs?.let(::countdownLabel) ?: stringResource(R.string.sleep),
                        R.drawable.dark_mode, Modifier.weight(1f).testTag("timer"),
                    ) { timer = true }
                    if (episode == null) {
                        ActionTile(stringResource(R.string.about_station), R.drawable.info, Modifier.weight(1f).testTag("aboutStation"), onDetails)
                        ActionTile(stringResource(R.string.tracks), R.drawable.history, Modifier.weight(1f).testTag("tracks")) { tracks = true }
                    } else {
                        ActionTile(stringResource(R.string.speed, speedLabel(episode.speed)), R.drawable.tune, Modifier.weight(1f).testTag("episodeSpeed")) {
                            command(Command.Speed(nextSpeed(episode.speed)))
                        }
                        // The show's own text, or one the phone can write from the saved episode.
                        if (episode.episode.transcripts.isNotEmpty() || remember(episode.episode.id, reading) { ownTranscripts.offered(episode.podcast, episode.episode) }) {
                            ActionTile(stringResource(R.string.transcript), R.drawable.transcript, Modifier.weight(1f).testTag("transcript")) { reading = true }
                        }
                    }
                }
                if (episode == null) StreamChoices(playback, station, command)
                if (episode != null && playback.podcasts.queue.isNotEmpty()) EpisodeQueue(playback.podcasts.queue, command)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    val context = LocalContext.current
                    if (episode != null) {
                        TextButton(
                            onClick = { context.shareText(shareLine(episode.podcast, episode.episode)) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("shareEpisode"),
                        ) {
                            Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.share), Modifier.padding(start = 6.dp))
                        }
                    }
                    if (episode == null) shareText(station)?.let { text ->
                        TextButton(onClick = { context.shareText(text) }, modifier = Modifier.heightIn(min = 48.dp).testTag("shareStation")) {
                            Text(stringResource(R.string.share_station))
                        }
                    }
                    // The phone captions what it plays itself, so not what a cast device plays.
                    if ((captionsPossible || live.languages.isNotEmpty()) && playback.castDevice == null) {
                        TextButton(onClick = { captions = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("captions")) {
                            Icon(painterResource(R.drawable.captions), null, Modifier.size(18.dp))
                            Text(stringResource(if (playback.captions || live.languages.isNotEmpty()) R.string.captions else R.string.captions_off), Modifier.padding(start = 6.dp))
                        }
                    }
                    if (playback.failed) {
                        TextButton(onClick = { diagnostics = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("diagnostics")) {
                            Text(stringResource(R.string.diagnostics))
                        }
                    }
                }
            }
            // In a low, wide window the station sits beside the controls, so play and pause need no scrolling.
            BoxWithConstraints(Modifier.safeDrawingPadding()) {
                NoticeBar(LocalNotices.current, Modifier.align(Alignment.BottomCenter).zIndex(1f))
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
                        picture(minOf(this@BoxWithConstraints.maxWidth - 90.dp, this@BoxWithConstraints.maxHeight * 0.36f, 340.dp))
                        Spacer(Modifier.height(4.dp))
                        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = details)
                    }
                }
            }
        }
        }
        if (timer) SleepDialog(playback.remainingMs, { command(it); timer = false }, { timer = false })
        if (tracks) TracksDialog(playback, command) { tracks = false }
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

@Composable
private fun ActionTile(label: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 64.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(
                label, style = MaterialTheme.typography.labelMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlaybackControls(playback: Playback, command: (Command) -> Unit, toggle: () -> Unit, stop: () -> Unit) {
    // Stop and cast frame the transport, so play stays in the middle; evenly spread, the five fit a 320 dp phone.
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = stop, modifier = Modifier.testTag("playerStop")) {
            Icon(painterResource(R.drawable.stop), stringResource(R.string.stop))
        }
        if (playback.episode != null) {
            JumpButton("−15", R.string.jump_back, "jumpBack") { command(Command.Jump(-15_000)) }
        } else {
            IconButton(
                onClick = { command(Command.Skip(-1)) }, enabled = playback.canSkip, modifier = Modifier.testTag("previous"),
            ) { Icon(painterResource(R.drawable.previous), stringResource(R.string.previous)) }
        }
        PlayButton(playback, toggle, Modifier.size(84.dp), CircleShape)
        if (playback.episode != null) {
            JumpButton("+30", R.string.jump_forward, "jumpForward") { command(Command.Jump(30_000)) }
        } else {
            IconButton(
                onClick = { command(Command.Skip(1)) }, enabled = playback.canSkip, modifier = Modifier.testTag("next"),
            ) { Icon(painterResource(R.drawable.next), stringResource(R.string.next)) }
        }
        Box(Modifier.size(48.dp), Alignment.Center) { CastButton() }
    }
}

/** A step within an episode, labelled with its size the way podcast players do. */
@Composable
private fun JumpButton(label: String, description: Int, tag: String, onClick: () -> Unit) {
    val spoken = stringResource(description)
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag).semantics { contentDescription = spoken }) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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

@Composable
private fun StreamChoices(playback: Playback, station: Station, command: (Command) -> Unit) {
    val profile = playback.connection?.let(playback.profiles::forNetwork)
    val mode = if (playback.pinned) R.string.manual else profile?.mode?.label ?: R.string.auto
    val current = playback.stream
    Card(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.quality) + " · " + stringResource(mode), fontWeight = FontWeight.Bold)
            if (current != null) {
                Text(stringResource(R.string.listed) + " · " + streamLabel(current), style = MaterialTheme.typography.bodySmall)
            }
            // What the decoder measures is an estimate and may differ from the listing, for example with variable bitrate.
            if (playback.active && !playback.buffering && current != null) {
                val measured = playback.detectedKbps?.let { "≈ " + stringResource(R.string.bitrate, it) } ?: stringResource(R.string.unknown_value)
                Text(
                    stringResource(R.string.detected) + " · " + measured,
                    Modifier.testTag("detected"), style = MaterialTheme.typography.bodySmall,
                )
            }
            // The choice of streams is for the few who want it; folded away, the player ends sooner.
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }, modifier = Modifier.testTag("qualityToggle")) {
                Text(stringResource(if (open) R.string.hide_streams else R.string.choose_stream))
            }
            if (open) TextButton(onClick = { command(Command.Choose(null)) }) {
                Text(stringResource(R.string.network_choice))
            }
            if (open) station.streams.forEach { stream ->
                val allowed = profile?.permits(stream) ?: false
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(enabled = allowed) { command(Command.Choose(stream)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = stream == current, onClick = null, enabled = allowed)
                    Text(
                        streamLabel(stream), Modifier.padding(start = 10.dp),
                        color = LocalContentColor.current.copy(alpha = if (allowed) 1f else .5f),
                    )
                }
            }
        }
    }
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
