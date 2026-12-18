package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val Failure.explanation get() = when (this) {
    Failure.OFFLINE -> R.string.offline
    Failure.TIMEOUT -> R.string.failure_timeout
    Failure.CERTIFICATE -> R.string.failure_certificate
    Failure.UNSUPPORTED -> R.string.failure_unsupported
    Failure.REFUSED -> R.string.failure_refused
    Failure.REGION -> R.string.failure_region
    Failure.UNKNOWN -> R.string.error
}

private val Playback.failed get() = blocked != null || failure != null || error

@Composable
private fun statusText(playback: Playback): String = with(playback) {
    val message = when (blocked) {
        Block.OFFLINE -> R.string.offline
        Block.WIFI_ONLY -> R.string.blocked_wifi
        Block.ROAMING -> R.string.blocked_roaming
        Block.LIMIT -> R.string.blocked_limit
        Block.MANUAL -> R.string.blocked_manual
        null -> when {
            retry != null -> return stringResource(R.string.reconnecting, retry)
            failure != null -> failure.explanation
            error -> R.string.error
            !active -> R.string.paused
            buffering -> R.string.buffering
            else -> R.string.live
        }
    }
    stringResource(message)
}

@Composable
internal fun MiniPlayer(playback: Playback, toggle: () -> Unit, stop: () -> Unit, expand: () -> Unit) {
    Surface(color = Color(0xFF111932), contentColor = Color.White) {
        Row(
            Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).heightIn(min = 52.dp).testTag("expandPlayer")
                    .clickable(onClickLabel = stringResource(R.string.open_player), onClick = expand),
                verticalArrangement = Arrangement.Center,
            ) {
                val timer = playback.remainingMs?.let { "  ·  " + countdownLabel(it) }.orEmpty()
                Text(
                    statusText(playback) + timer, color = Color(0xFF67F3CB),
                    style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    playback.track?.label ?: playback.title,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (playback.blocked == null) PlayButton(playback, toggle)
            else IconButton(onClick = expand) { Icon(painterResource(R.drawable.network), stringResource(R.string.network)) }
            IconButton(onClick = stop) { Icon(Icons.Default.Close, stringResource(R.string.stop)) }
        }
    }
}

@Composable
private fun PlayButton(playback: Playback, toggle: () -> Unit, modifier: Modifier = Modifier) {
    FilledIconButton(onClick = toggle, modifier = modifier, enabled = playback.blocked == null) {
        if (playback.active) Icon(painterResource(R.drawable.pause), stringResource(R.string.pause))
        else Icon(Icons.Default.PlayArrow, stringResource(R.string.play))
    }
}

@Composable
internal fun PlayerScreen(
    playback: Playback,
    command: (Command) -> Unit,
    toggle: () -> Unit,
    stop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val station = playback.station ?: return
    var timer by remember { mutableStateOf(false) }
    var network by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.collapse))
                    }
                    Text(stringResource(R.string.app_name), Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(onClick = { stop(); onDismiss() }) {
                        Icon(Icons.Default.Close, stringResource(R.string.stop))
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_radio), null,
                    Modifier.size(112.dp).clip(CircleShape), tint = Color.Unspecified,
                )
                Text(
                    station.name, style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                )
                playback.track?.let { SongRow(it, playback.songs.contains(it), command) }
                Text(
                    statusText(playback),
                    color = if (playback.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                PlaybackControls(playback, command, toggle)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { timer = true }, modifier = Modifier.testTag("timer")) {
                        Text(playback.remainingMs?.let(::countdownLabel) ?: stringResource(R.string.sleep))
                    }
                    IconButton(onClick = { network = true }) {
                        Icon(painterResource(R.drawable.network), stringResource(R.string.network))
                    }
                }
                StreamChoices(playback, station, command)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { tracks = true }, modifier = Modifier.testTag("tracks")) {
                        Text(stringResource(R.string.tracks))
                    }
                    if (playback.failed) {
                        TextButton(onClick = { diagnostics = true }, modifier = Modifier.testTag("diagnostics")) {
                            Text(stringResource(R.string.diagnostics))
                        }
                    }
                }
            }
        }
        if (timer) SleepDialog(playback.remainingMs, { command(it); timer = false }, { timer = false })
        if (tracks) TracksDialog(playback, command) { tracks = false }
        if (diagnostics) DiagnosticsDialog(playback) { diagnostics = false }
        if (network) NetworkDialog(playback.profiles, {
            command(Command.Network(it))
            network = false
        }, { network = false })
    }
}

@Composable
private fun PlaybackControls(playback: Playback, command: (Command) -> Unit, toggle: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { command(Command.Skip(-1)) }, enabled = playback.canSkip, modifier = Modifier.testTag("previous"),
        ) { Icon(painterResource(R.drawable.previous), stringResource(R.string.previous)) }
        PlayButton(playback, toggle, Modifier.size(72.dp))
        IconButton(
            onClick = { command(Command.Skip(1)) }, enabled = playback.canSkip, modifier = Modifier.testTag("next"),
        ) { Icon(painterResource(R.drawable.next), stringResource(R.string.next)) }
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
            playback.detectedKbps?.let {
                Text(
                    stringResource(R.string.detected) + " · " + stringResource(R.string.bitrate, it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { command(Command.Choose(null)) }) {
                Text(stringResource(R.string.network_choice))
            }
            station.streams.forEach { stream ->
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
