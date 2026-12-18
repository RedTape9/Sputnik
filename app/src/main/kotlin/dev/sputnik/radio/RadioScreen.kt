package dev.sputnik.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val Night = darkColorScheme(
    background = Color(0xFF0D1323),
    surface = Color(0xFF151D30),
    surfaceContainer = Color(0xFF1E293F),
    primary = Color(0xFF67F3CB),
    onPrimary = Color(0xFF062E2A),
    secondaryContainer = Color(0xFF144E49),
    onSecondaryContainer = Color(0xFF96FFE2),
    surfaceVariant = Color(0xFF28334A),
)
private val Day = lightColorScheme(
    background = Color(0xFFF4F6FC),
    surface = Color.White,
    primary = Color(0xFF006958),
    secondaryContainer = Color(0xFFB6F9E4),
    onSecondaryContainer = Color(0xFF003B34),
    surfaceVariant = Color(0xFFEBEEF5),
)

@Composable
fun RadioScreen(
    model: RadioModel,
    playback: Playback,
    onPlay: (Station, Stream) -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onLanguage: (String) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    var filtersOpen by remember { mutableStateOf(false) }
    var chooseStream by remember { mutableStateOf<Station?>(null) }
    val focus = LocalFocusManager.current
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day) {
        Scaffold(
            bottomBar = {
                if (playback.stationId != null) MiniPlayer(playback, onToggle, onStop)
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                        Header(onLanguage)
                        QueryBox(state, model::setQuery) {
                            focus.clearFocus()
                            model.findOnline()
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { model.showFavorites(false) }) {
                                TabText(R.string.directory, !state.favoritesOnly)
                            }
                            TextButton(onClick = { model.showFavorites(true) }) {
                                TabText(R.string.favorites, state.favoritesOnly)
                            }
                            Spacer(Modifier.weight(1f))
                            val filtered = state.filters.copy(query = "") != Filters()
                            FilterChip(
                                selected = filtered,
                                onClick = { focus.clearFocus(); filtersOpen = true },
                                label = { Text(stringResource(R.string.quality)) },
                                modifier = Modifier.testTag("filters"),
                            )
                        }
                        if (!state.favoritesOnly) {
                            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (state.failed) Notice(R.string.connection_error, true)
                            Text(
                                stringResource(if (state.online) R.string.results else R.string.picked),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        if (!playback.connected) Notice(R.string.unavailable, true)
                        if (state.visible.isEmpty() && !state.searching) {
                            Notice(if (state.favoritesOnly && state.saved.isEmpty()) R.string.no_saved else R.string.no_results)
                        }
                    }
                }
                items(state.visible, key = { it.id }) { station ->
                    StationRow(
                        station = station,
                        saved = state.saved.any { it.id == station.id },
                        current = station.id == playback.stationId,
                        onSave = { model.toggleFavorite(station) },
                        onSelect = {
                            focus.clearFocus()
                            if (station.streams.size > 1) chooseStream = station
                            else onPlay(station, station.streams.single())
                        },
                    )
                }
            }
        }
        if (filtersOpen) {
            FilterDialog(state.filters, { model.setFilters(it); filtersOpen = false }, { filtersOpen = false })
        }
        chooseStream?.let { station ->
            AlertDialog(
                onDismissRequest = { chooseStream = null },
                title = { Text(stringResource(R.string.variants)) },
                text = {
                    Column {
                        station.streams.forEach { stream ->
                            TextButton(onClick = { onPlay(station, stream); chooseStream = null }) {
                                Text(streamLabel(stream))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { chooseStream = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
}

@Composable
private fun Header(onLanguage: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_radio), null, Modifier.size(44.dp), tint = Color.Unspecified)
        Text(
            stringResource(R.string.app_name),
            Modifier.padding(start = 10.dp).weight(1f),
            fontSize = 29.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp,
        )
        Box {
            IconButton(onClick = { open = true }, modifier = Modifier.testTag("language")) {
                Icon(Icons.Default.Settings, stringResource(R.string.language))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val choices = listOf("" to stringResource(R.string.system), "ru" to "Русский", "en" to "English", "de" to "Deutsch")
                choices.forEach { (tag, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onLanguage(tag) })
                }
            }
        }
    }
}

@Composable
private fun QueryBox(state: RadioState, onQuery: (String) -> Unit, search: () -> Unit) {
    OutlinedTextField(
        value = state.filters.query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().testTag("query"),
        placeholder = { Text(stringResource(R.string.hint), maxLines = 1) },
        shape = RoundedCornerShape(20.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.filters.query.isNotEmpty() || state.online) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Default.Clear, stringResource(R.string.clear))
                    }
                }
                FilledIconButton(onClick = search, enabled = !state.searching) {
                    Icon(Icons.Default.Search, stringResource(R.string.search_online))
                }
            }
        },
    )
}

@Composable
private fun TabText(label: Int, active: Boolean) {
    Text(
        stringResource(label),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
    )
}

@Composable
private fun Notice(message: Int, error: Boolean = false) {
    Text(
        stringResource(message), Modifier.padding(vertical = 12.dp),
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun StationRow(station: Station, saved: Boolean, current: Boolean, onSave: () -> Unit, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (current) colors.secondaryContainer else colors.surface,
    ) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.play), onClick = onSelect)
                .padding(start = 14.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp).background(if (current) colors.primary else colors.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = if (current) colors.onPrimary else colors.primary)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(station.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val details = if (station.streams.size == 1) streamLabel(station.streams.single())
                else station.streams.joinToString(" / ") { it.codec }
                Text(
                    listOf(station.country, details).filter(String::isNotBlank).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onSave) {
                Icon(
                    if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    stringResource(if (saved) R.string.remove else R.string.save, station.name),
                    tint = if (saved) Color(0xFFEA5966) else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun streamLabel(stream: Stream): String = listOfNotNull(
    stream.codec.ifBlank { "—" },
    stream.kbps?.let { stringResource(R.string.bitrate, it) },
    stream.megabytesPerHour?.let { stringResource(R.string.traffic, it) },
).joinToString(" · ")

@Composable
private fun MiniPlayer(playback: Playback, toggle: () -> Unit, stop: () -> Unit) {
    val status = when {
        playback.error -> R.string.error
        !playback.active -> R.string.paused
        playback.buffering -> R.string.buffering
        else -> R.string.live
    }
    Surface(color = Color(0xFF111932), contentColor = Color.White) {
        Row(
            Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(status), color = Color(0xFF67F3CB), style = MaterialTheme.typography.labelMedium)
                Text(playback.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FilledIconButton(onClick = toggle) {
                if (playback.active) Icon(painterResource(R.drawable.pause), stringResource(R.string.pause))
                else Icon(Icons.Default.PlayArrow, stringResource(R.string.play))
            }
            IconButton(onClick = stop) { Icon(Icons.Default.Close, stringResource(R.string.stop)) }
        }
    }
}
