package dev.sputnik.radio

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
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

@Composable
internal fun QueryBox(state: RadioState, onQuery: (String) -> Unit, search: () -> Unit) {
    OutlinedTextField(
        value = state.filters.query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().testTag("query"),
        placeholder = { OneLine(stringResource(R.string.search_everything)) },
        leadingIcon = {
            IconButton(onClick = search, enabled = !state.searching) { Icon(Icons.Default.Search, stringResource(R.string.search_online)) }
        },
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
            if (state.filters.query.isNotEmpty() || state.online) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Clear, stringResource(R.string.clear)) }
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

/** One choice out of a few as a row of pills, which scrolls sideways when the screen is narrow: label, tag and whether it is the chosen one. */
@Composable
internal fun Pills(options: List<Triple<String, String, Boolean>>, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, (label, tag, chosen) -> AreaPill(label, chosen, tag) { choose(index) } }
    }
}

@Composable
internal fun AreaPill(label: String, chosen: Boolean, tag: String, trailing: (@Composable (Modifier) -> Unit)? = null, choose: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(
        onClick = choose,
        shape = Pill,
        color = if (chosen) colours.primary else colours.surfaceVariant,
        contentColor = if (chosen) colours.onPrimary else colours.onSurfaceVariant,
        modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 3.dp).testTag(tag).semantics { selected = chosen; role = Role.Tab },
    ) {
        Row(Modifier.padding(start = 17.dp, end = if (trailing == null) 17.dp else 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, maxLines = 1, softWrap = false, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            trailing?.invoke(Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/** Opens the conditions; the ring says that some are set. */
@Composable
internal fun FilterButton(state: RadioState, open: () -> Unit) {
    val filtered = state.filters.conditions().isNotEmpty()
    val colours = MaterialTheme.colorScheme
    IconButton(onClick = open, modifier = Modifier.testTag("filters").then(if (filtered) Modifier.border(2.dp, colours.primary, CircleShape) else Modifier)) {
        Icon(painterResource(R.drawable.tune), stringResource(R.string.filter_button), Modifier.size(22.dp))
    }
}

@Composable
internal fun SortMenu(sort: Sort, choose: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = sort != Sort.RELEVANCE
    Box {
        val colours = MaterialTheme.colorScheme
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("sort").then(if (active) Modifier.border(2.dp, colours.primary, CircleShape) else Modifier)) {
            val label = stringResource(R.string.sort) + if (active) ": " + stringResource(sort.label) else ""
            Icon(painterResource(R.drawable.sort), label, Modifier.size(22.dp))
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.searched_lately), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = clear, modifier = Modifier.heightIn(min = 48.dp).testTag("clearRecents")) { Text(stringResource(R.string.clear_recents), maxLines = 1) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        recents.items.forEach { query ->
            SuggestionChip(
                onClick = { search(query) },
                label = { OneLine(query) },
                icon = { Icon(painterResource(R.drawable.history), null, Modifier.size(18.dp)) },
                modifier = Modifier.testTag("recent-$query"),
            )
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
        StationShelf(stations, "continue", onSelect, onForget)
    }
}

/** Stations side by side as pictures. */
@Composable
internal fun StationShelf(stations: List<Station>, group: String, onSelect: (Station) -> Unit, onForget: ((Station) -> Unit)? = null) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(stations.take(RECENT_TILES), key = { it.id }) { station ->
            PickTile(station, group, onForget = onForget?.let { forget -> { forget(station) } }) { onSelect(station) }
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
        // The picture is the tile; the name sits under it, as on a shelf.
        Modifier.width(118.dp)
            .combinedClickable(onClick = onSelect, onLongClick = if (onForget == null) null else ({ menu = true }))
            .testTag("$group-${station.id}")
            // The list below names the station; the tile speaks as one action so screen readers do not hear it twice.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onSelect(); true }
                if (onForget != null) onLongClick(forgetLabel) { menu = true; true }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.shadow(6.dp, RoundedCornerShape(18.dp))) {
            StationAvatar(station, 118.dp, RoundedCornerShape(18.dp), MaterialTheme.typography.headlineMedium)
        }
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(
                station.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                station.tags.take(2).joinToString(", ").ifBlank { station.country },
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    /** What the station says about itself, shown instead of the genre. */
    about: String = "",
    /** Among the favorites every station has the star, so there it would say nothing. */
    star: Boolean = true,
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(station.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current) SoundBars()
            }
            // What a station plays tells stations apart; how it is transmitted is shown on request and in its card.
            val genre = station.tags.take(2).joinToString(", ")
            val details = when {
                !streamDetails -> ""
                station.streams.size == 1 -> streamLabel(station.streams.single())
                else -> variantsLabel(station)
            }
            Text(
                when {
                    troubled -> stringResource(R.string.troubled)
                    current -> stringResource(R.string.on_air_now)
                    about.isNotBlank() && details.isBlank() -> about
                    else -> listOf(genre.replaceFirstChar(Char::uppercase), station.place.ifBlank { station.country }, details).filter(String::isNotBlank).joinToString(", ")
                },
                style = MaterialTheme.typography.bodySmall, color = if (troubled) colors.error else colors.onSurfaceVariant,
                maxLines = if (about.isNotBlank() && !compact) 2 else 1, overflow = TextOverflow.Ellipsis,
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
        if (star) FavoriteStar(saved, stringResource(if (saved) R.string.remove else R.string.save, station.name), onSave)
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

