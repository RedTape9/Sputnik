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
    onPlay: (Station, Stream?) -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onLanguage: (String) -> Unit,
    command: (Command) -> Unit = {},
) {
    val state by model.state.collectAsStateWithLifecycle()
    var networkOpen by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var chooseStream by remember { mutableStateOf<Station?>(null) }
    val focus = LocalFocusManager.current
    LaunchedEffect(playback.stationId) {
        if (playback.stationId == null) expanded = false
    }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day) {
        Scaffold(
            bottomBar = {
                if (playback.stationId != null) {
                    MiniPlayer(playback, onToggle, onStop) { expanded = true }
                }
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
                        Header(onLanguage, add = { addOpen = true }) { networkOpen = true }
                        QueryBox(state, model::setQuery) {
                            focus.clearFocus()
                            model.findOnline()
                        }
                        // Tabs and chips are two groups: on a narrow screen the chips move below as a whole
                        // instead of breaking their labels in the middle of a word.
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row {
                                TextButton(onClick = { model.showFavorites(false) }) {
                                    TabText(R.string.directory, !state.favoritesOnly)
                                }
                                TextButton(onClick = { model.showFavorites(true) }) {
                                    TabText(R.string.favorites, state.favoritesOnly)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SortMenu(state.sort, model::setSort)
                                FilterChip(
                                    selected = state.filters.conditions().isNotEmpty(),
                                    onClick = { focus.clearFocus(); filtersOpen = true },
                                    label = { OneLine(stringResource(R.string.quality)) },
                                    modifier = Modifier.testTag("filters"),
                                )
                            }
                        }
                        ActiveConditions(state.filters, model::setFilters)
                        if (state.filters.query.isEmpty()) {
                            RecentSearches(state.recents, model::setQuery, model::clearRecents)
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
        if (networkOpen) {
            NetworkDialog(playback.profiles, {
                command(Command.Network(it))
                networkOpen = false
            }, { networkOpen = false })
        }
        if (expanded && playback.station != null) {
            PlayerScreen(playback, command, onToggle, onStop, onDismiss = { expanded = false })
        }
        if (addOpen) {
            AddStationDialog(state.adding, model::addStation) {
                addOpen = false
                model.finishAdding()
            }
        }
        if (filtersOpen) {
            FilterDialog(state.filters, state.facets, { model.setFilters(it); filtersOpen = false }, { filtersOpen = false })
        }
        chooseStream?.let { station ->
            AlertDialog(
                onDismissRequest = { chooseStream = null },
                title = { Text(stringResource(R.string.variants)) },
                text = {
                    Column {
                        TextButton(onClick = { onPlay(station, null); chooseStream = null }) {
                            Text(stringResource(R.string.network_choice))
                        }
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
private fun Header(onLanguage: (String) -> Unit, add: () -> Unit, network: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_radio), null, Modifier.size(44.dp), tint = Color.Unspecified)
        Text(
            stringResource(R.string.app_name),
            Modifier.padding(start = 10.dp).weight(1f),
            fontSize = 29.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp,
        )
        IconButton(onClick = add, modifier = Modifier.testTag("addStation")) {
            Icon(Icons.Default.Add, stringResource(R.string.add_station))
        }
        IconButton(onClick = network, modifier = Modifier.testTag("network")) {
            Icon(painterResource(R.drawable.network), stringResource(R.string.network))
        }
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

private val Sort.label get() = when (this) {
    Sort.RELEVANCE -> R.string.sort_relevance
    Sort.NAME -> R.string.sort_name
    Sort.POPULARITY -> R.string.sort_popularity
    Sort.BITRATE -> R.string.sort_bitrate
    Sort.CHECKED -> R.string.sort_checked
}

@Composable
private fun SortMenu(sort: Sort, choose: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(end = 6.dp)) {
        FilterChip(
            selected = sort != Sort.RELEVANCE,
            onClick = { open = true },
            label = { OneLine(stringResource(if (sort == Sort.RELEVANCE) R.string.sort else sort.label)) },
            modifier = Modifier.testTag("sort"),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Sort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    onClick = { open = false; choose(option) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveConditions(filters: Filters, update: (Filters) -> Unit) {
    val conditions = filters.conditions()
    if (conditions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        conditions.forEach { condition ->
            InputChip(
                selected = true,
                onClick = { update(condition.without) },
                label = { OneLine(condition.label) },
                trailingIcon = {
                    Icon(Icons.Default.Clear, stringResource(R.string.remove_condition, condition.label), Modifier.size(18.dp))
                },
            )
        }
        if (conditions.size > 1) {
            TextButton(onClick = { update(filters.cleared()) }) { Text(stringResource(R.string.reset)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(recents: Recents, search: (String) -> Unit, clear: () -> Unit) {
    if (recents.items.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
        recents.items.forEach { query ->
            SuggestionChip(
                onClick = { search(query) },
                label = { Text(query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("recent-$query"),
            )
        }
        TextButton(onClick = clear, modifier = Modifier.testTag("clearRecents")) {
            Text(stringResource(R.string.clear_recents))
        }
    }
}

/** Labels never break into a second line; text that does not fit ends in an ellipsis. */
@Composable
private fun OneLine(text: String) = Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

@Composable
private fun TabText(label: Int, active: Boolean) {
    Text(
        stringResource(label), maxLines = 1, softWrap = false,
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
                Text(station.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val details = if (station.streams.size == 1) streamLabel(station.streams.single()) else variantsLabel(station)
                Text(
                    listOf(station.country, details).filter(String::isNotBlank).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            FavoriteStar(saved, stringResource(if (saved) R.string.remove else R.string.save, station.name), onSave)
        }
    }
}

/** Several streams in one line: the codecs on offer and the best listed bitrate. */
@Composable
private fun variantsLabel(station: Station): String = listOfNotNull(
    station.streams.map { it.codec }.filter(String::isNotBlank).distinct().joinToString(" / ").ifEmpty { null },
    station.bestKbps?.let { stringResource(R.string.up_to, stringResource(R.string.bitrate, it)) },
).joinToString(" · ")

@Composable
internal fun streamLabel(stream: Stream): String = listOfNotNull(
    stream.codec.ifBlank { "—" },
    stream.kbps?.let { stringResource(R.string.bitrate, it) } ?: stringResource(R.string.unknown_rate),
    stream.megabytesPerHour?.let { stringResource(R.string.traffic, it) },
).joinToString(" · ")
