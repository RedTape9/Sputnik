package dev.sputnik.radio

import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal val ContentWidth = 680.dp
private val WideLayout = 840.dp

@Composable
fun RadioScreen(
    model: RadioModel,
    playback: Playback,
    onPlay: (Station, Stream?) -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onLanguage: (String) -> Unit,
    command: (Command) -> Unit = {},
    files: FileAccess = rememberFileAccess(),
    alarms: AlarmCenter = rememberAlarmCenter(),
    recognizer: Recognizer = rememberRecognizer(),
    podcasts: PodcastCatalog = NoPodcasts,
    episodeFiles: EpisodeFiles = NoEpisodeFiles,
    ownTranscripts: OwnTranscripts = NoOwnTranscripts,
    live: LiveCaptions = NoLiveCaptions,
    downloadPlace: DownloadPlace = remember { AppFolderOnly() },
    episodeNews: NewsSwitch = remember { RememberedNews() },
    showPodcast: Podcast? = null,
    podcastShown: () -> Unit = {},
    warnings: WarningState = WarningState(),
    chooseDistrict: (District?) -> Unit = {},
    warningText: (String, String) -> WarningText = { _, _ -> WarningText("", "") },
    showWarnings: Boolean = false,
    warningsShown: () -> Unit = {},
) {
    val state by model.state.collectAsStateWithLifecycle()
    var networkOpen by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var chooseStream by remember { mutableStateOf<Station?>(null) }
    var podcastsOpen by remember { mutableStateOf<PodcastRoute?>(null) }
    var historyOpen by remember { mutableStateOf(false) }
    var privacyOpen by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    var transferOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Station?>(null) }
    var alarmsOpen by remember { mutableStateOf(false) }
    var viewOpen by remember { mutableStateOf(false) }
    var securityOpen by remember { mutableStateOf(false) }
    var podcastSettingsOpen by remember { mutableStateOf(false) }
    var warningsOpen by remember { mutableStateOf(false) }
    var soundOpen by remember { mutableStateOf(false) }
    var songsOpen by remember { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // A search or a filter in effect is a search, wherever it was begun.
    val searching = searchOpen || state.filters != Filters() || state.online
    val here = when {
        settingsOpen -> Place.SETTINGS
        state.favoritesOnly -> Place.LIBRARY
        searching -> Place.SEARCH
        else -> Place.START
    }
    val go: (Place) -> Unit = { place ->
        podcastsOpen = null
        settingsOpen = place == Place.SETTINGS
        if (place != Place.SETTINGS) {
            searchOpen = place == Place.SEARCH
            if (place == Place.START) {
                model.setQuery("")
                model.setFilters(Filters())
            }
            model.showFavorites(place == Place.LIBRARY)
        }
    }
    BackHandler(here != Place.START) { go(Place.START) }
    // A tap on the notification of a warning leads straight to its text.
    LaunchedEffect(showWarnings) {
        if (showWarnings) {
            warningsOpen = true
            warningsShown()
        }
    }
    // A tap on a "new episodes" notification leads straight to that show.
    LaunchedEffect(showPodcast) {
        if (showPodcast != null) {
            podcastsOpen = PodcastRoute.Show(showPodcast)
            podcastShown()
        }
    }
    // The playing station may come from an older copy; its picture follows what the lists know now.
    @Suppress("NAME_SHADOWING")
    val playback = playback.station?.let { playing ->
        val known = (state.saved + state.stations).find { it.id == playing.id }
        if (known == null || (known.logo == playing.logo && known.homepage == playing.homepage)) playback
        else playback.copy(station = playing.copy(logo = known.logo.ifEmpty { playing.logo }, homepage = known.homepage.ifEmpty { playing.homepage }))
    } ?: playback
    val heard = playback.listened.stations
    LaunchedEffect(heard) { model.setListened(heard) }
    LaunchedEffect(playback.troubled) { model.setTroubled(playback.troubled) }
    val focus = LocalFocusManager.current
    val dark = state.dark ?: isSystemInDarkTheme()
    val limit = playback.connection?.let(playback.profiles::forNetwork)
    val select: (Station) -> Unit = { station ->
        focus.clearFocus()
        // A station that the limit of this network rules out is explained before anything starts.
        val conflict = limit != null && station.streams.none(limit::permits)
        if (station.streams.size > 1 || conflict) chooseStream = station else onPlay(station, station.streams.single())
    }
    LaunchedEffect(playback.stationId) {
        if (playback.stationId == null) expanded = false
    }
    val columns = if (LocalConfiguration.current.screenWidthDp < 600) 2 else 3
    val notices = remember { Notices() }
    val resources = LocalContext.current.resources
    // Taking a station out of the favorites also drops its place and its collections, so it can be taken back.
    fun star(station: Station) {
        val before = model.state.value
        model.toggleFavorite(station)
        if (before.saved.any { it.id == station.id }) {
            notices.show(Notice(resources.getString(R.string.favorite_removed, station.name), resources.getString(R.string.undo)) {
                model.restoreFavorites(before.saved, before.shelves)
            })
        }
    }
    SputnikTheme(dark, state.view.black, state.view.calm, state.view.wallpaper) {
        CompositionLocalProvider(LocalNotices provides notices) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { NoticeBar(notices) },
            bottomBar = {
                Column {
                // The bar grows into place when listening starts and folds away when it stops, so the list
                // underneath is never jolted. What it showed last stays readable while it leaves.
                val calm = LocalCalm.current
                val last = remember { mutableStateOf(playback) }
                if (playback.stationId != null) last.value = playback
                AnimatedVisibility(
                    visible = playback.stationId != null,
                    enter = if (calm) EnterTransition.None else expandVertically(tween(CHANGE_MS, easing = Arrive)) + fadeIn(tween(CHANGE_MS)),
                    exit = if (calm) ExitTransition.None else shrinkVertically(tween(CLOSE_MS)) + fadeOut(tween(CLOSE_MS)),
                ) {
                    MiniPlayer(last.value, onToggle, onStop) { expanded = true }
                }
                PlaceBar(here, go)
                }
            },
        ) { padding ->
            val overview: LazyListScope.() -> Unit = {
                item {
                    Column(
                        Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (here) {
                            Place.SEARCH -> Text(stringResource(R.string.place_search), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineSmall)
                            else -> AreaMenu(state, model::showFavorites, { podcastsOpen = PodcastRoute.Browse }, Modifier.fillMaxWidth())
                        }
                        WarningBanner(warnings, Modifier.fillMaxWidth()) { warningsOpen = true }
                        if (here == Place.LIBRARY) {
                            val texts = produceState(0, ownTranscripts, podcastsOpen == null) { value = withContext(podcastLoading) { ownTranscripts.all().size } }.value
                            LibraryEntries(
                                remember(podcastsOpen == null) { episodeFiles.kept().size }, texts, playback.songs.items.size,
                                open = { podcastsOpen = it }, showSongs = { songsOpen = true }, showHistory = { historyOpen = true },
                            )
                        }
                        // The start page is for looking around; whoever wants something particular goes to the search.
                        if (here == Place.SEARCH || here == Place.LIBRARY && state.saved.isNotEmpty()) SearchRow(
                            state, model::setQuery,
                            search = {
                                focus.clearFocus()
                                model.findOnline()
                            },
                            setSort = model::setSort,
                        ) {
                            focus.clearFocus()
                            filtersOpen = true
                        }
                        ActiveConditions(state.filters, model::setFilters, model::saveSearch)
                        if (here == Place.SEARCH && state.filters == Filters()) SavedSearchChips(state.searches, model::applySearch, model::removeSearch)
                        if (here == Place.SEARCH && state.filters.query.isEmpty()) {
                            RecentSearches(state.recents, model::setQuery, model::clearRecents)
                        }
                        if (!playback.connected) Notice(R.string.unavailable, true)
                    }
                }
                val heardBlock: LazyListScope.() -> Unit = {
                    if (state.recommending && heard.isNotEmpty()) {
                        item {
                            RecentlyHeard(
                                heard, select, Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(top = 14.dp),
                                onForget = { command(Command.ForgetStation(it.id)) },
                            )
                        }
                    }
                }
                val shelfBlock: LazyListScope.() -> Unit = {
                    if (state.recommending && state.saved.isNotEmpty()) {
                        item { FavoriteShelf(state.saved, select, Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(top = 14.dp)) }
                    }
                    if (state.recommending) {
                        item {
                            GenreShelf(Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(top = 14.dp)) { term ->
                                focus.clearFocus()
                                model.setQuery(term)
                                model.findOnline()
                            }
                        }
                    }
                }
                val picksBlock: LazyListScope.() -> Unit = {
                    // Podcasts live where the station suggestions used to be: what to continue, what is followed, and the way in.
                    if (state.recommending) {
                        item {
                            PodcastsBlock(
                                playback.podcasts, command, open = { podcastsOpen = it },
                                downloads = remember(podcastsOpen == null) { episodeFiles.kept().size },
                                modifier = Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(top = 14.dp),
                            )
                        }
                    }
                }
                if (here == Place.START) {
                    if (state.view.picksFirst) { picksBlock(); heardBlock() } else { heardBlock(); picksBlock() }
                    shelfBlock()
                }
            }
            val list: LazyListScope.() -> Unit = {
                item {
                    Column(Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                        if (!state.favoritesOnly) {
                            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (state.failed) {
                                Notice(R.string.connection_error, true)
                                TextButton(onClick = model::findOnline, modifier = Modifier.heightIn(min = 48.dp).testTag("retrySearch")) {
                                    Text(stringResource(R.string.retry_search))
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            val title = when {
                                state.favoritesOnly -> R.string.favorites
                                state.online -> R.string.results
                                else -> R.string.all_stations
                            }
                            Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(
                                pluralStringResource(R.plurals.station_count, state.visible.size, state.visible.size),
                                Modifier.padding(start = 12.dp), maxLines = 1,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.favoritesOnly && state.saved.isNotEmpty()) FolderBar(state.shelves, state.folder, model)
                        // A search that could not be made has its own explanation above; "no matches" would contradict it.
                        if (state.visible.isEmpty() && !state.searching && !(state.failed && !state.favoritesOnly)) {
                            Notice(if (state.favoritesOnly && state.saved.isEmpty()) R.string.no_saved else R.string.no_results)
                        }
                    }
                }
                // Tiles are for browsing the directory; favorites keep their rows, where the tools for them live.
                if (state.view.grid && !state.favoritesOnly) {
                    items(tileRows(state.visible, columns), key = { it.first().id }) { row ->
                        Row(
                            Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { station ->
                                StationTile(
                                    station = station,
                                    saved = state.saved.any { it.id == station.id },
                                    current = station.id == playback.stationId,
                                    onSave = { star(station) },
                                    onSelect = { select(station) },
                                    onDetails = { model.showCard(station) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(state.visible, key = { it.id }) { station ->
                        StationRow(
                            station = station,
                            saved = state.saved.any { it.id == station.id },
                            current = station.id == playback.stationId,
                            onSave = { star(station) },
                            onSelect = { select(station) },
                            onDetails = { model.showCard(station) },
                            troubled = station.id in state.troubled,
                            pinned = state.favoritesOnly && station.id in state.shelves.pinned,
                            actions = if (!state.favoritesOnly) null else { close ->
                                FavoriteActions(station, state.shelves, model, rename = { renaming = station }, close = close)
                            },
                            compact = state.view.compact, streamDetails = state.view.streamDetails,
                            // Sorting, filtering and saving move the rows that stay instead of swapping the whole list.
                            modifier = (if (LocalCalm.current) Modifier else Modifier.animateItem())
                                .widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = 12.dp),
                        )
                    }
                }
            }
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            val calm = LocalCalm.current
            val farDown by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
            LaunchedEffect(here) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
            if (here == Place.SETTINGS) {
                SettingsPage(
                    dark, onTheme = { model.setDark(!dark) }, onLanguage = onLanguage, modifier = Modifier.fillMaxSize().padding(padding),
                    open = { setting ->
                        when (setting) {
                            Setting.NETWORK -> networkOpen = true
                            Setting.SOUND -> soundOpen = true
                            Setting.ALARMS -> alarmsOpen = true
                            Setting.ADD -> {
                                // The new station lands among the favorites, so that is where to be afterwards.
                                go(Place.LIBRARY)
                                addOpen = true
                            }
                            Setting.HISTORY -> historyOpen = true
                            Setting.TRANSFER -> transferOpen = true
                            Setting.PODCASTS -> podcastSettingsOpen = true
                            Setting.VIEW -> viewOpen = true
                            Setting.SECURITY -> securityOpen = true
                            Setting.WARNINGS -> warningsOpen = true
                            Setting.PRIVACY -> privacyOpen = true
                            Setting.HELP -> helpOpen = true
                            Setting.THEME, Setting.LANGUAGE -> Unit
                        }
                    },
                )
            } else
            // A wide window shows search and suggestions next to the stations instead of above them.
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                if (maxWidth >= WideLayout) {
                    Row(Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier.weight(0.46f).fillMaxHeight().testTag("overview"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            content = overview,
                        )
                        LazyColumn(
                            modifier = Modifier.weight(0.54f).fillMaxHeight().testTag("stations"),
                            state = listState,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            content = list,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("stations"),
                            state = listState,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        overview()
                        list()
                    }
                }
                // Far down the list, one tap leads back to the search and the top of the stations.
                AnimatedVisibility(farDown, Modifier.align(Alignment.BottomEnd).padding(16.dp), enter = fadeIn(), exit = fadeOut()) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { if (calm) listState.scrollToItem(0) else listState.animateScrollToItem(0) } },
                        modifier = Modifier.size(48.dp).testTag("toTop"),
                        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.to_top)) }
                }
            }
        }
        if (networkOpen) {
            NetworkDialog(playback.profiles, playback.technical.buffer ?: BufferProfile.Normal, data = playback.data, command = command, save = { profiles, buffer ->
                command(Command.Network(profiles))
                command(Command.Buffer(buffer))
                networkOpen = false
            }, dismiss = { networkOpen = false })
        }
        if (expanded && playback.station != null) {
            val station = playback.station
            PlayerScreen(
                playback, command, onToggle, onStop,
                favorite = state.saved.any { it.id == station.id },
                onFavorite = { star(station) },
                recognizer = recognizer,
                onDetails = { model.showCard(station) },
                transcript = podcasts::transcript,
                ownTranscripts = ownTranscripts,
                live = live,
                onDismiss = { expanded = false },
            )
        }
        podcastsOpen?.let { route ->
            PodcastScreen(route, podcasts, playback, command, navigate = { podcastsOpen = it }, expandPlayer = { expanded = true }, files = episodeFiles, ownTranscripts = ownTranscripts, places = { PlaceBar(null, go) }) { podcastsOpen = null }
        }
        if (helpOpen) HelpDialog { helpOpen = false }
        if (viewOpen) ViewDialog(state.view, model::setView) { viewOpen = false }
        if (warningsOpen) {
            val resources = LocalContext.current.resources
            val districts = remember { parseDistricts(resources.openRawResource(R.raw.districts).bufferedReader().use { it.readText() }) }
            WarningScreen(warnings, districts, chooseDistrict, warningText) { warningsOpen = false }
        }
        if (podcastSettingsOpen) PodcastSettingsDialog(downloadPlace, episodeNews, ownTranscripts) { podcastSettingsOpen = false }
        if (songsOpen) TracksDialog(playback, command) { songsOpen = false }
        if (soundOpen) SoundDialog(playback, (state.saved + heard).distinctBy { it.id }, command) { soundOpen = false }
        if (securityOpen) SecurityDialog(state.plainStreams, model::allowPlainStreams) { securityOpen = false }
        if (alarmsOpen) AlarmDialog(alarms, (state.saved + heard).distinctBy { it.id }) { alarmsOpen = false }
        RingingDialog(alarms)
        state.card?.let { station ->
            StationCard(
                station, saved = state.saved.any { it.id == station.id }, troubled = station.id in state.troubled,
                play = { model.closeCard(); select(station) }, save = { model.toggleFavorite(station) },
                playing = playback.active && playback.stationId == station.id,
                dismiss = model::closeCard,
            )
        }
        if (state.sharedMissing) {
            AlertDialog(
                onDismissRequest = model::closeCard,
                text = { Text(stringResource(R.string.shared_missing)) },
                confirmButton = { TextButton(onClick = model::closeCard) { Text(stringResource(R.string.close)) } },
            )
        }
        renaming?.let { station ->
            RenameDialog(station.name, { model.rename(station.id, it); renaming = null }) { renaming = null }
        }
        if (transferOpen) TransferDialog(model, playback, files, command, ownTranscripts) { transferOpen = false }
        if (historyOpen) HistoryDialog(playback.listened, command) { historyOpen = false }
        if (privacyOpen) {
            PrivacyDialog(
                clearSearches = model::clearRecents, clearCatalog = model::clearCache,
                clearFavorites = model::clearFavorites, command = command,
            ) { privacyOpen = false }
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
            StreamChooser(
                station, limit, { stream -> onPlay(station, stream); chooseStream = null },
                settings = { chooseStream = null; networkOpen = true },
            ) { chooseStream = null }
        }
        }
    }
}

@Composable
private fun StreamChooser(station: Station, limit: Profile?, play: (Stream?) -> Unit, settings: () -> Unit, dismiss: () -> Unit) {
    val allowed = station.streams.filter { limit?.permits(it) ?: true }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.variants)) },
        text = {
            Column {
                if (allowed.size < station.streams.size) {
                    Text(
                        stringResource(if (allowed.isEmpty()) R.string.limit_conflict_all else R.string.limit_conflict_some, limit?.limit ?: 0),
                        Modifier.testTag("limitConflict"), color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = settings, modifier = Modifier.testTag("openLimit")) { Text(stringResource(R.string.network)) }
                }
                if (allowed.isNotEmpty()) TextButton(onClick = { play(null) }) { Text(stringResource(R.string.network_choice)) }
                station.streams.forEach { stream ->
                    TextButton(onClick = { play(stream) }, enabled = stream in allowed, modifier = Modifier.testTag("variant-${stream.kbps}")) {
                        Text(streamLabel(stream))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
