package dev.sputnik.radio

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import android.net.Uri
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** The song as text for any app, and a direct search in each music app that is installed. */
@Composable
private fun ShareItems(track: Track, close: () -> Unit) {
    val context = LocalContext.current
    val apps = remember { MusicService.entries.filter { context.hasApp(it.appId) } }
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        // The second step: which of the installed music apps should look the song up.
        apps.forEach { service ->
            DropdownMenuItem(
                text = { Text(service.label) },
                onClick = { close(); context.openIn(service, track) }, modifier = Modifier.testTag("openIn-${service.name}"),
            )
        }
        return
    }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.share_as_text)) },
        onClick = { close(); context.shareText(track.label) }, modifier = Modifier.testTag("shareAsText"),
    )
    // One entry for all music apps; with a single app installed there is nothing to choose.
    when (apps.size) {
        0 -> Unit
        1 -> DropdownMenuItem(
            text = { Text(stringResource(R.string.find_in, apps.single().label)) },
            onClick = { close(); context.openIn(apps.single(), track) }, modifier = Modifier.testTag("openIn-${apps.single().name}"),
        )
        else -> DropdownMenuItem(
            text = { Text(stringResource(R.string.find_in_app)) },
            onClick = { choosing = true }, modifier = Modifier.testTag("findInApp"),
        )
    }
}

/**
 * A song from the history. A double tap opens what can be done with it; a long press does the same,
 * which is also how screen readers reach it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayedRow(index: Int, played: Played, time: String, saved: Boolean, command: (Command) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("played-$index")
                .combinedClickable(
                    onClick = {}, onDoubleClick = { open = true },
                    onLongClick = { open = true }, onLongClickLabel = stringResource(R.string.song_options),
                ),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(played.track.label)
            Text(played.stationName + " · " + time, style = MaterialTheme.typography.bodySmall)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.copy)) },
                onClick = { open = false; context.copy(played.track.label) }, modifier = Modifier.testTag("playedCopy"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (saved) R.string.unlike else R.string.like)) },
                onClick = { open = false; command(Command.SaveSong(played.track)) }, modifier = Modifier.testTag("playedLike"),
            )
            ShareItems(played.track) { open = false }
        }
    }
}

private fun Context.hasApp(id: String): Boolean = runCatching { packageManager.getPackageInfo(id, 0) }.isSuccess

/** Opens the song's search page inside the chosen music app. */
private fun Context.openIn(service: MusicService, track: Track) {
    val open = Intent(Intent.ACTION_VIEW, Uri.parse(service.searchLink(track))).setPackage(service.appId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(open) }
}

private fun Context.searchWeb(track: Track) {
    val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, searchQuery(track))
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No search app is installed; the title stays visible for manual use.
    }
}

/** Hands plain text to whichever app the listener picks; nothing is sent by Sputnik itself. */
internal fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Sputnik", text))
}

/** The song that is on: its title over two lines if need be, who plays it, and the heart that keeps it. */
@Composable
internal fun SongTitle(track: Track, saved: Boolean, command: (Command) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(track.title, Modifier.testTag("playerSong"), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            track.artist?.let { Text(it, Modifier.testTag("playerArtist"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        SongHeart(track, saved, command)
    }
}

/** What can be done with a song besides keeping it, as rows of the "More" page. */
@Composable
internal fun SongChoices(track: Track, close: () -> Unit) {
    val context = LocalContext.current
    val apps = remember { MusicService.entries.filter { context.hasApp(it.appId) } }
    MoreRow(R.drawable.copy, stringResource(R.string.copy_title), "copySong") { close(); context.copy(track.label) }
    MoreRow(R.drawable.share, stringResource(R.string.share_title), "shareSong") { close(); context.shareText(track.label) }
    apps.forEach { service -> MoreRow(R.drawable.music_note, stringResource(R.string.find_in, service.label), "openIn-${service.name}") { close(); context.openIn(service, track) } }
    MoreRow(R.drawable.place_search, stringResource(R.string.web_title), "findSong") { close(); context.searchWeb(track) }
}

/** A song in a list with the actions that need no audio file: save the title, copy it or look it up. */
@Composable
internal fun SongRow(track: Track, saved: Boolean, command: (Command) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            track.label, Modifier.weight(1f, fill = false).then(if (LocalCalm.current) Modifier else Modifier.basicMarquee()),
            style = MaterialTheme.typography.titleMedium, maxLines = 1,
        )
        SongActions(track, saved, command)
    }
}

@Composable
private fun SongHeart(track: Track, saved: Boolean, command: (Command) -> Unit) {
    val notices = LocalNotices.current
    val kept = stringResource(R.string.song_saved)
    val dropped = stringResource(R.string.song_removed)
    val undo = stringResource(R.string.undo)
    Hinted(stringResource(if (saved) R.string.hint_unsave else R.string.hint_save)) { IconButton(
        onClick = {
            command(Command.SaveSong(track))
            // Saving says where the song went; removing can be taken back.
            notices.show(if (saved) Notice(dropped, undo) { command(Command.SaveSong(track)) } else Notice(kept))
        },
        modifier = Modifier.testTag("saveSong"),
    ) {
        Icon(
            if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            stringResource(if (saved) R.string.remove_song else R.string.save_song, track.label),
        )
    } }
}

@Composable
private fun SongActions(track: Track, saved: Boolean, command: (Command) -> Unit) {
    val context = LocalContext.current
    run {
        SongHeart(track, saved, command)
        Hinted(stringResource(R.string.hint_copy)) {
            IconButton(onClick = { context.copy(track.label) }, modifier = Modifier.testTag("copySong")) {
                Icon(painterResource(R.drawable.copy), stringResource(R.string.copy_song, track.label))
            }
        }
        var sharing by remember { mutableStateOf(false) }
        Box {
            Hinted(stringResource(R.string.share)) {
                IconButton(onClick = { sharing = true }, modifier = Modifier.testTag("shareSong")) {
                    Icon(Icons.Default.Share, stringResource(R.string.share_song, track.label))
                }
            }
            DropdownMenu(expanded = sharing, onDismissRequest = { sharing = false }) { ShareItems(track) { sharing = false } }
        }
        Hinted(stringResource(R.string.hint_web)) {
            IconButton(onClick = { context.searchWeb(track) }, modifier = Modifier.testTag("findSong")) {
                Icon(Icons.Default.Search, stringResource(R.string.find_song, track.label))
            }
        }
    }
}

@Composable
internal fun TracksDialog(playback: Playback, command: (Command) -> Unit, dismiss: () -> Unit) {
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.tracks)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.saved_songs), fontWeight = FontWeight.Bold)
                if (playback.songs.items.isEmpty()) Text(stringResource(R.string.no_tracks))
                playback.songs.items.forEach { SongRow(it, saved = true, command) }
                HorizontalDivider()
                Text(stringResource(R.string.played), fontWeight = FontWeight.Bold)
                if (playback.history.entries.isEmpty()) Text(stringResource(R.string.no_tracks))
                if (playback.history.entries.isNotEmpty()) {
                    Text(stringResource(R.string.played_hint), style = MaterialTheme.typography.bodySmall)
                }
                playback.history.entries.take(MAX_SHOWN).forEachIndexed { index, played ->
                    PlayedRow(index, played, time.format(Date(played.at)), playback.songs.contains(played.track), command)
                }
                if (playback.history.entries.isNotEmpty()) {
                    TextButton(onClick = { command(Command.ClearTracks) }, modifier = Modifier.testTag("clearTracks")) {
                        Text(stringResource(R.string.clear_history))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}

private const val MAX_SHOWN = 50

private fun Connection?.describe() = when {
    this == null -> "none"
    else -> listOfNotNull(if (wifi) "wifi" else "mobile", "metered".takeIf { metered }, "roaming".takeIf { roaming })
        .joinToString(" ")
}

private fun Context.report(playback: Playback) = Report(
    app = "Sputnik " + packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
    android = Build.VERSION.RELEASE.orEmpty(),
    locale = Locale.getDefault().toLanguageTag(),
    network = playback.connection.describe(),
    failure = playback.failure,
    codec = playback.stream?.codec,
    kbps = playback.stream?.kbps,
    stream = playback.stream?.url,
    technical = if (playback.station == null) Technical() else playback.technical,
)

/** The user reads the exact text first. Nothing is sent anywhere; copying is an explicit action. */
@Composable
internal fun DiagnosticsDialog(playback: Playback, dismiss: () -> Unit) {
    val context = LocalContext.current
    val text = context.report(playback).text()
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.diagnostics)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.diagnostics_info), style = MaterialTheme.typography.bodySmall)
                Text(text, Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    context.copy(text)
                    dismiss()
                },
                modifier = Modifier.testTag("copyDiagnostics"),
            ) { Text(stringResource(R.string.copy)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}
