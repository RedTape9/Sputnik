package dev.sputnik.radio

import androidx.compose.ui.semantics.onLongClick
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pill = RoundedCornerShape(50)

/** Labels never break into a second line; text that does not fit ends in an ellipsis. */
@Composable
internal fun OneLine(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

@Composable
private fun RoundButton(icon: @Composable () -> Unit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick, modifier = modifier.size(44.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) { icon() }
}

/** The app name keeps its room: every tool sits behind the one settings button. */
@Composable
internal fun Header(
    dark: Boolean,
    onTheme: () -> Unit,
    onLanguage: (String) -> Unit,
    add: () -> Unit,
    network: () -> Unit,
    history: () -> Unit,
    privacy: () -> Unit,
    help: () -> Unit,
    transfer: () -> Unit,
    alarms: () -> Unit = {},
    view: () -> Unit = {},
    security: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    var languages by remember { mutableStateOf(false) }
    fun close(action: () -> Unit): () -> Unit = { open = false; action() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_radio), null, Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)), tint = Color.Unspecified)
        Text(
            stringResource(R.string.app_name), Modifier.padding(start = 10.dp).weight(1f),
            style = MaterialTheme.typography.headlineSmall, maxLines = 1,
        )
        Box {
            RoundButton({ Icon(Icons.Default.Settings, stringResource(R.string.settings)) }, Modifier.testTag("settings")) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                // Grouped by what they are about, so the eye finds its section first.
                MenuSection(R.string.settings_playback, first = true)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.network), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.network), null) },
                    onClick = close(network), modifier = Modifier.testTag("network"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.alarms), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.alarm), null) },
                    onClick = close(alarms), modifier = Modifier.testTag("alarms"),
                )
                MenuSection(R.string.settings_stations)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_station), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(Icons.Default.Add, null) },
                    onClick = close(add), modifier = Modifier.testTag("addStation"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.history), null) },
                    onClick = close(history), modifier = Modifier.testTag("history"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.transfer), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.transfer), null) },
                    onClick = close(transfer), modifier = Modifier.testTag("transfer"),
                )
                MenuSection(R.string.settings_look)
                DropdownMenuItem(
                    text = { Text(stringResource(if (dark) R.string.theme_light else R.string.theme_dark), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(if (dark) R.drawable.light_mode else R.drawable.dark_mode), null) },
                    onClick = close(onTheme),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.view_options), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.tune), null) },
                    onClick = close(view), modifier = Modifier.testTag("viewOptions"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.language), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.language), null) },
                    onClick = close({ languages = true }), modifier = Modifier.testTag("language"),
                )
                MenuSection(R.string.settings_security)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plain_streams), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(Icons.Default.Lock, null) },
                    onClick = close(security), modifier = Modifier.testTag("security"),
                )
                MenuSection(R.string.settings_about)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.privacy), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(painterResource(R.drawable.shield), null) },
                    onClick = close(privacy), modifier = Modifier.testTag("privacy"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.help), Modifier.padding(vertical = 6.dp)) },
                    leadingIcon = { Icon(Icons.Default.Info, null) },
                    onClick = close(help), modifier = Modifier.testTag("help"),
                )
            }
        }
    }
    if (languages) {
        val choices = listOf("" to stringResource(R.string.system), "ru" to "Русский", "en" to "English", "de" to "Deutsch")
        AlertDialog(
            onDismissRequest = { languages = false },
            title = { Text(stringResource(R.string.language)) },
            text = {
                Column {
                    choices.forEach { (tag, label) ->
                        TextButton(
                            onClick = { languages = false; onLanguage(tag) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("language-$tag"),
                        ) { Text(label, Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { languages = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun MenuSection(title: Int, first: Boolean = false) {
    if (!first) HorizontalDivider()
    Text(
        stringResource(title), Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun QueryBox(state: RadioState, onQuery: (String) -> Unit, search: () -> Unit) {
    OutlinedTextField(
        value = state.filters.query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().testTag("query"),
        placeholder = { OneLine(stringResource(R.string.hint)) },
        shape = Pill,
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
        trailingIcon = {
            Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.filters.query.isNotEmpty() || state.online) {
                    IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Clear, stringResource(R.string.clear)) }
                }
                FilledIconButton(onClick = search, enabled = !state.searching) {
                    Icon(Icons.Default.Search, stringResource(R.string.search_online))
                }
            }
        },
    )
}

/** Two-way switch drawn as one pill; the chosen side is filled with the accent colour. */
@Composable
internal fun Segments(left: String, right: String, rightChosen: Boolean, tags: Pair<String, String>? = null, choose: (Boolean) -> Unit) =
    PillSwitch(listOf(left to tags?.first, right to tags?.second), if (rightChosen) 1 else 0, null) { choose(it == 1) }

/** One choice out of a few, drawn as one pill. Each option is a label and, for tests, a tag. */
@Composable
internal fun PillSwitch(options: List<Pair<String, String?>>, chosenIndex: Int, modifier: Modifier? = null, choose: (Int) -> Unit) {
    // Given a width, the options share it equally and long labels shrink to fit.
    // Left to itself, the switch is as wide as its labels and scrolls sideways when the screen is narrower.
    val fill = modifier != null
    Row(
        (modifier ?: Modifier).clip(Pill).background(MaterialTheme.colorScheme.surface)
            .then(if (fill) Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(4.dp),
    ) {
        options.forEachIndexed { index, (label, tag) ->
            val chosen = index == chosenIndex
            val colours = MaterialTheme.colorScheme
            Surface(
                onClick = { choose(index) },
                shape = Pill,
                color = if (chosen) colours.primary else Color.Transparent,
                contentColor = if (chosen) colours.onPrimary else colours.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 40.dp).then(if (fill) Modifier.weight(1f) else Modifier)
                    .then(if (tag == null) Modifier else Modifier.testTag(tag)),
            ) {
                Box(Modifier.padding(horizontal = if (fill) 8.dp else 14.dp), Alignment.Center) {
                    Text(
                        label, maxLines = 1, softWrap = false, fontSize = 13.sp, overflow = TextOverflow.Ellipsis,
                        autoSize = if (fill) TextAutoSize.StepBased(minFontSize = shrinkFloor(), maxFontSize = 13.sp, stepSize = 0.5.sp) else null,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

private val Sort.label get() = when (this) {
    Sort.RELEVANCE -> R.string.sort_relevance
    Sort.NAME -> R.string.sort_name
    Sort.POPULARITY -> R.string.sort_popularity
    Sort.BITRATE -> R.string.sort_bitrate
    Sort.CHECKED -> R.string.sort_checked
}

/** Tabs and tools are two groups: on a narrow screen the tools move below as a whole instead of breaking labels. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListControls(state: RadioState, showFavorites: (Boolean) -> Unit, setSort: (Sort) -> Unit, openFilters: () -> Unit) {
    // Always one row, on every screen and in every language: the switch takes the room that is left and
    // shrinks its lettering if it must; sorting and filter are round buttons of a fixed size.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillSwitch(
            listOf(stringResource(R.string.directory) to "showDirectory", stringResource(R.string.favorites) to "showFavorites"),
            if (state.favoritesOnly) 1 else 0, Modifier.weight(1f).testTag("listSwitch"),
        ) { showFavorites(it == 1) }
        SortMenu(state.sort, setSort)
        val filtered = state.filters.conditions().isNotEmpty()
        val colours = MaterialTheme.colorScheme
        OutlinedIconButton(
            onClick = openFilters,
            modifier = Modifier.size(48.dp).testTag("filters"),
            border = BorderStroke(1.dp, if (filtered) colours.primary else colours.outlineVariant),
            colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = if (filtered) colours.primary else colours.onSurface),
        ) {
            Icon(painterResource(R.drawable.tune), stringResource(R.string.filter_button), Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SortMenu(sort: Sort, choose: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = sort != Sort.RELEVANCE
    Box {
        OutlinedIconButton(
            onClick = { open = true },
            modifier = Modifier.size(48.dp).testTag("sort"),
            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            colors = IconButtonDefaults.outlinedIconButtonColors(
                contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            val label = stringResource(R.string.sort) + if (active) ": " + stringResource(sort.label) else ""
            Icon(painterResource(R.drawable.sort), label, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Sort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    onClick = { open = false; choose(option) },
                    trailingIcon = { if (option == sort) Icon(Icons.Default.Check, null) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActiveConditions(filters: Filters, update: (Filters) -> Unit, save: (String) -> Unit = {}) {
    val conditions = filters.conditions()
    if (conditions.isEmpty()) return
    var naming by remember { mutableStateOf(false) }
    if (naming) RenameDialog(filters.suggestedName(), { save(it); naming = false }, R.string.save_search) { naming = false }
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
        TextButton(onClick = { naming = true }, modifier = Modifier.testTag("saveSearch")) { Text(stringResource(R.string.save_search)) }
    }
}

/** Saved searches: a tap applies one, the cross forgets it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedSearchChips(searches: SavedSearches, apply: (SavedSearch) -> Unit, remove: (String) -> Unit) {
    if (searches.items.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        searches.items.forEach { search ->
            InputChip(
                selected = false,
                onClick = { apply(search) },
                label = { OneLine(search.name) },
                trailingIcon = {
                    // The cross is small to look at but as large to touch as any other control.
                    Box(
                        Modifier.minimumInteractiveComponentSize().clickable { remove(search.name) }.testTag("removeSearch-${search.name}"),
                        Alignment.Center,
                    ) { Icon(Icons.Default.Clear, stringResource(R.string.remove_search, search.name), Modifier.size(18.dp)) }
                },
                modifier = Modifier.testTag("search-${search.name}"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecentSearches(recents: Recents, search: (String) -> Unit, clear: () -> Unit) {
    if (recents.items.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
        recents.items.forEach { query ->
            SuggestionChip(
                onClick = { search(query) },
                label = { OneLine(query) },
                modifier = Modifier.testTag("recent-$query"),
            )
        }
        TextButton(onClick = clear, modifier = Modifier.testTag("clearRecents")) {
            Text(stringResource(R.string.clear_recents))
        }
    }
}

@Composable
internal fun Notice(message: Int, error: Boolean = false) {
    Text(
        stringResource(message), Modifier.padding(vertical = 12.dp),
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The kinds of suggestions on the start screen. */
internal enum class Pick(val label: Int, val tag: String) {
    Popular(R.string.others_like, "recommend-others"),
    ForYou(R.string.for_you, "recommend-personal"),
    New(R.string.pick_new, "recommend-new"),
    Random(R.string.pick_random, "recommend-random"),
}

/** What others listen to, or what resembles the listener's favorites; both lists scroll sideways. */
@Composable
internal fun Recommendations(
    state: RadioState,
    pick: Pick,
    seed: Int,
    onPick: (Pick) -> Unit,
    onShuffle: () -> Unit,
    onSelect: (Station) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Without permission to use the listener's own taste, that choice is not offered at all.
    val kinds = Pick.entries.filter { it != Pick.ForYou || state.personal }
    val shown = pick.takeIf { it in kinds } ?: Pick.Popular
    val stations = when (shown) {
        Pick.Popular -> state.othersLike
        Pick.ForYou -> state.forYou
        Pick.New -> state.fresh
        Pick.Random -> state.surprise(seed)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.recommendation), style = MaterialTheme.typography.titleMedium)
            PillSwitch(kinds.map { stringResource(it.label) to it.tag }, kinds.indexOf(shown), null) { onPick(kinds[it]) }
            if (shown == Pick.Random) {
                TextButton(onClick = onShuffle, modifier = Modifier.testTag("shuffle")) { Text(stringResource(R.string.shuffle)) }
            }
            if (stations.isEmpty()) Notice(if (shown == Pick.ForYou) R.string.for_you_empty else R.string.no_picks)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(stations, key = { it.id }) { station -> PickTile(station, "pick") { onSelect(station) } }
        }
    }
}

/** Stations heard before, the last one first, so listening continues with one tap. */
@Composable
internal fun RecentlyHeard(
    stations: List<Station>,
    onSelect: (Station) -> Unit,
    modifier: Modifier = Modifier,
    onForget: (Station) -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.recently_heard), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(stations.take(RECENT_TILES), key = { it.id }) { station ->
                PickTile(station, "continue", onForget = { onForget(station) }) { onSelect(station) }
            }
        }
    }
}

private const val RECENT_TILES = 10

@Composable
private fun PickTile(station: Station, group: String, onForget: (() -> Unit)? = null, onSelect: () -> Unit) {
    val colours = tintOf(station)
    val description = stringResource(R.string.play_station, station.name)
    val forgetLabel = stringResource(R.string.forget_recent)
    var menu by remember { mutableStateOf(false) }
    // Holding a recently heard station offers to take it out of that list.
    if (onForget != null) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(forgetLabel) },
                onClick = { menu = false; onForget() }, modifier = Modifier.testTag("forgetRecent"),
            )
        }
    }
    Column(
        // Wide enough for a name, and growing in height with the listener's font size.
        Modifier.width(132.dp).heightIn(min = 132.dp).clip(RoundedCornerShape(24.dp)).background(colours.container)
            .combinedClickable(onClick = onSelect, onLongClick = if (onForget == null) null else ({ menu = true }))
            .testTag("$group-${station.id}")
            // The list below names the station; the tile speaks as one action so screen readers do not hear it twice.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onSelect(); true }
                if (onForget != null) onLongClick(forgetLabel) { menu = true; true }
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (station.logo.isEmpty()) {
            Text(monogram(station.name), color = colours.content, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        } else {
            StationAvatar(station, 48.dp, RoundedCornerShape(14.dp))
        }
        Column {
            Text(
                station.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                station.tags.take(2).joinToString(", ").ifBlank { station.country },
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .8f),
            )
        }
    }
}

@Composable
internal fun StationRow(
    station: Station,
    saved: Boolean,
    current: Boolean,
    onSave: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    actions: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    troubled: Boolean = false,
    compact: Boolean = false,
    streamDetails: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(if (current) colors.secondaryContainer else Color.Transparent)
            .combinedClickable(
                onClickLabel = stringResource(R.string.play), onClick = onSelect,
                onLongClickLabel = stringResource(R.string.details), onLongClick = onDetails,
            )
            .heightIn(min = if (compact) 52.dp else 68.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) StationAvatar(station, 36.dp, RoundedCornerShape(12.dp), MaterialTheme.typography.labelLarge)
        else StationAvatar(station, 48.dp, RoundedCornerShape(16.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(station.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // What a station plays tells stations apart; how it is transmitted is shown on request and in its card.
            val genre = station.tags.take(2).joinToString(", ")
            val details = when {
                !streamDetails -> ""
                station.streams.size == 1 -> streamLabel(station.streams.single())
                else -> variantsLabel(station)
            }
            Text(
                if (troubled) stringResource(R.string.troubled) else listOf(station.country, genre, details).filter(String::isNotBlank).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = if (troubled) colors.error else colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (pinned) Icon(painterResource(R.drawable.push_pin), stringResource(R.string.pinned), Modifier.size(18.dp), tint = colors.primary)
        if (actions != null) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }, modifier = Modifier.testTag("more-${station.id}")) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.station_options, station.name))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) { actions { open = false } }
            }
        }
        FavoriteStar(saved, stringResource(if (saved) R.string.remove else R.string.save, station.name), onSave)
    }
}

@Composable
internal fun RenameDialog(current: String, rename: (String) -> Unit, title: Int = R.string.rename, dismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(stringResource(R.string.station_name)) },
                modifier = Modifier.fillMaxWidth().testTag("stationName"),
            )
        },
        confirmButton = {
            Button(onClick = { rename(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("confirmRename")) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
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

