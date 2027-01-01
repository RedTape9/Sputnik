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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Add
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

/** Stations at the top of the start page. */
private const val QUICK = 6
private const val STAGE = 5
private const val BEST = 12
private const val FOR_YOU = 6

/** How many stations of the radio page tell what they are about. */
private const val DESCRIBED = 6

@Composable
fun RadioScreen(
    model: RadioModel,
    playback: Playback,
    onPlay: (Station, Stream?) -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onLanguage: (String) -> Unit,
    command: (Command) -> Unit = {},
    files: FileAccess? = null,
    alarms: AlarmCenter = rememberAlarmCenter(),
    recognizer: Recognizer = rememberRecognizer(),
    podcasts: PodcastCatalog = NoPodcasts,
    episodeFiles: EpisodeFiles = NoEpisodeFiles,
    ownTranscripts: OwnTranscripts = NoOwnTranscripts,
    live: LiveCaptions = NoLiveCaptions,
    pages: StationPages = NoStationPages,
    newestEpisodes: NewestEpisodes = NoNewest,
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
    val notices = remember { Notices() }
    // Registered here and not where a file is asked for: the answer must not depend on what is still open.
    val access = files ?: rememberFileAccess(notices)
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
    var carOpen by remember { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var startView by rememberSaveable { mutableStateOf(StartView.ALL) }
    var shelf by rememberSaveable { mutableStateOf(Shelf.STATIONS) }
    var showsAs by rememberSaveable { mutableStateOf(ShowsAs.SHOWS) }
    var kind by rememberSaveable { mutableStateOf(ResultKind.ALL) }
    // A search or a filter in effect is a search, wherever it was begun.
    val searching = searchOpen || state.filters != Filters() || state.online
    val place = when {
        state.favoritesOnly -> Place.LIBRARY
        searching -> Place.SEARCH
        else -> Place.START
    }
    val go: (Place) -> Unit = { to ->
        podcastsOpen = null
        settingsOpen = false
        // A search belongs to its page; elsewhere it would hide stations without a word.
        if (to != Place.SEARCH || place != Place.SEARCH) {
            model.setQuery("")
            model.setFilters(Filters())
        }
        searchOpen = to == Place.SEARCH
        model.showFavorites(to == Place.LIBRARY)
    }
    BackHandler(settingsOpen || place != Place.START || startView != StartView.ALL) {
        when {
            settingsOpen -> settingsOpen = false
            place == Place.SEARCH && (state.filters != Filters() || state.online) -> {
                searchOpen = true
                model.setQuery("")
                model.setFilters(Filters())
            }
            place != Place.START -> go(Place.START)
            else -> startView = StartView.ALL
        }
    }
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
    val narrow = LocalConfiguration.current.screenWidthDp < 600
    val columns = if (narrow) 2 else 3
    val locale = LocalConfiguration.current.locales[0]
    val country = locale.country
    val countryName = remember(country, locale) { if (country.length == 2) java.util.Locale("", country).getDisplayCountry(locale) else "" }
    // The chart is asked for when podcasts are looked at for the first time and stays while the app is open.
    var chartWanted by remember { mutableStateOf(false) }
    var chartAttempt by remember { mutableIntStateOf(0) }
    if (startView == StartView.PODCASTS) SideEffect { chartWanted = true }
    val browsing = rememberPodcastBrowsing()
    val spoken = browsing.language
    val chart = if (chartWanted) loaded(country to spoken, chartAttempt) {
        browsing.answer(browsing.chartQuestion(country, null)) { browsing.chart(podcasts, country, null) }.spokenIn(spoken)
    } else null
    var mix by rememberSaveable { mutableIntStateOf(0) }
    // Podcasts are searched together with the stations, once the listener sends the search off.
    val asked = state.filters.query.trim().takeIf { place == Place.SEARCH && it.isNotEmpty() && (state.online || state.searching || state.failed) }
    val shows = if (asked != null) loaded(asked to country, 0) { podcasts.search(asked, country) } else null
    val foundShows = (shows as? Loaded.Ready)?.value.orEmpty()
    LaunchedEffect(asked) { kind = ResultKind.ALL }
    val library = playback.podcasts
    val newest by newestEpisodes.state.collectAsStateWithLifecycle()
    val connection = playback.connection
    LaunchedEffect(library.subscriptions.map { it.podcast.id }, connection, place) {
        if (connection == null || library.subscriptions.isEmpty() || playback.profiles.wifiOnly && !connection.wifi) return@LaunchedEffect
        withContext(podcastLoading) { newestEpisodes.refresh(library, connection.wifi && !connection.metered) }
    }
    val openShow: (Podcast) -> Unit = { podcastsOpen = PodcastRoute.Show(it) }
    val playNewest = rememberNewestPlayer(podcasts, command, openShow)
    val follow: (Podcast) -> Unit = { show ->
        command(if (library.follows(show.id)) Command.Unfollow(show.id) else Command.Follow(show.copy(about = ""), System.currentTimeMillis()))
    }
    val playEpisode: (Started) -> Unit = { command(Command.PlayEpisode(it.podcast, it.episode)) }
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
        CompositionLocalProvider(LocalNotices provides notices, LocalFiles provides access) {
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
                    val heardNow = last.value.station
                    MiniPlayer(last.value, onToggle, heardNow != null && state.saved.any { it.id == heardNow.id }, { heardNow?.let(::star) }) { expanded = true }
                }
                PlaceBar(place.takeIf { !settingsOpen }, go)
                }
            },
        ) { padding ->
            val width = Modifier.widthIn(max = ContentWidth).fillMaxWidth()
            val popular = remember(state.stations, state.saved) { state.stations.filter { one -> state.saved.none { it.id == one.id } } }
            val overview: LazyListScope.() -> Unit = {
                when (place) {
                    Place.START -> {
                        item(key = "head") {
                            Column(width, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                StartHeader(startView, { startView = it }, { settingsOpen = true })
                                WarningBanner(warnings, Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { warningsOpen = true }
                                if (!playback.connected) Box(Modifier.padding(horizontal = 20.dp)) { Notice(R.string.unavailable, true) }
                            }
                        }
                        if (startView == StartView.ALL) {
                            // The listener's own stations first, filled up with what was heard lately; a new listener finds popular ones.
                            val quick = (state.saved + heard).distinctBy { it.id }.ifEmpty { state.stations }.take(QUICK)
                            if (quick.isNotEmpty()) item(key = "quick") { QuickStations(quick, playback.stationId, select, width.padding(top = 8.dp)) }
                            item(key = "go on") { ContinueCard(library, width.padding(top = 10.dp), playEpisode) }
                            item(key = "followed") {
                                if (library.subscriptions.isEmpty()) PodcastInvite(width.padding(top = 10.dp)) { startView = StartView.PODCASTS }
                                else FollowedShelf(library, newest, { shelf = Shelf.PODCASTS; go(Place.LIBRARY) }, width.padding(top = 10.dp), openShow)
                            }
                            if (heard.isNotEmpty()) item(key = "heard") {
                                RecentlyHeard(heard, select, width.padding(top = 14.dp), onForget = { command(Command.ForgetStation(it.id)) })
                            }
                        }
                        if (startView == StartView.RADIO) {
                            val shown = popular.filter { it.logo.isNotBlank() }.ifEmpty { popular }.take(STAGE)
                            if (shown.isNotEmpty()) item(key = "stations stage") {
                                Stage(shown.size, "stationStage", Modifier.padding(top = 8.dp)) { index ->
                                    val station = shown[index]
                                    StationBanner(index, station, rememberPage(pages, station), { model.showCard(station) }) { select(station) }
                                }
                            }
                            if (state.saved.isNotEmpty()) item(key = "own") {
                                Column(width.padding(top = 10.dp)) {
                                    ShelfTitle(stringResource(R.string.your_favorites), stringResource(R.string.show_all), "allFavorites") { shelf = Shelf.STATIONS; go(Place.LIBRARY) }
                                    StationShelf(state.saved, "favorite", select)
                                }
                            }
                        }
                        if (startView == StartView.PODCASTS) {
                            val ranked = (chart as? Loaded.Ready)?.value.orEmpty()
                            when (chart) {
                                null, Loaded.Busy -> item(key = "chart busy") { LinearProgressIndicator(width.padding(horizontal = 20.dp, vertical = 14.dp)) }
                                Loaded.Failed -> item(key = "chart failed") {
                                    Column(width.padding(horizontal = 20.dp)) {
                                        Notice(R.string.podcast_unavailable, true)
                                        TextButton(onClick = { chartAttempt++ }, modifier = Modifier.heightIn(min = 48.dp).testTag("chartRetry")) { Text(stringResource(R.string.retry_search)) }
                                    }
                                }
                                is Loaded.Ready -> if (ranked.isNotEmpty()) item(key = "podcast stage") {
                                    Stage(minOf(STAGE, ranked.size), "podcastStage", Modifier.padding(top = 8.dp)) { index ->
                                        val show = ranked[index]
                                        PodcastBanner(index, show, playNewest.busy == show.id, { playNewest.play(show) }) { openShow(show) }
                                    }
                                }
                            }
                            item(key = "go on") { ContinueCard(library, width.padding(top = 10.dp), playEpisode) }
                            item(key = "followed") { FollowedShelf(library, newest, { shelf = Shelf.PODCASTS; go(Place.LIBRARY) }, width.padding(top = 10.dp), openShow) }
                        }
                    }
                    Place.LIBRARY -> item(key = "library") {
                        Column(width, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PageTitle(stringResource(R.string.place_library)) {
                                if (shelf == Shelf.STATIONS && state.saved.size > 1) SortMenu(state.sort, model::setSort)
                                IconButton(onClick = { addOpen = true }, modifier = Modifier.testTag("addStation")) { Icon(Icons.Default.Add, stringResource(R.string.add_station)) }
                            }
                            val kept = remember(podcastsOpen == null) { episodeFiles.kept().size }
                            ShelfTiles(
                                shelf, mapOf(Shelf.STATIONS to state.saved.size, Shelf.PODCASTS to library.subscriptions.size, Shelf.SAVED to kept, Shelf.SONGS to playback.songs.items.size),
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            ) { chosen ->
                                when (chosen) {
                                    Shelf.SAVED -> podcastsOpen = PodcastRoute.Downloads
                                    Shelf.SONGS -> songsOpen = true
                                    else -> shelf = chosen
                                }
                            }
                            if (shelf == Shelf.PODCASTS) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShowsAs.entries.forEach { one ->
                                    FilterChip(selected = one == showsAs, onClick = { showsAs = one }, label = { Text(stringResource(one.label), maxLines = 1) }, modifier = Modifier.heightIn(min = 48.dp).testTag(one.tag))
                                }
                                // Texts are read and searched on a page of their own.
                                AssistChip(onClick = { podcastsOpen = PodcastRoute.Transcripts }, label = { Text(stringResource(R.string.transcripts), maxLines = 1) }, modifier = Modifier.heightIn(min = 48.dp).testTag("libraryTranscripts"))
                            }
                            if (shelf == Shelf.STATIONS && state.saved.isNotEmpty()) Column(Modifier.padding(horizontal = 20.dp)) { FolderBar(state.shelves, state.folder, model) }
                            if (!playback.connected) Box(Modifier.padding(horizontal = 20.dp)) { Notice(R.string.unavailable, true) }
                        }
                    }
                    Place.SEARCH -> item(key = "search") {
                        Column(width, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PageTitle(stringResource(R.string.place_search)) {
                                SortMenu(state.sort, model::setSort)
                                FilterButton(state) {
                                    focus.clearFocus()
                                    filtersOpen = true
                                }
                            }
                            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                QueryBox(state, model::setQuery) {
                                    focus.clearFocus()
                                    model.findOnline()
                                }
                                ActiveConditions(state.filters, model::setFilters, model::saveSearch)
                                if (state.filters == Filters()) SavedSearchChips(state.searches, model::applySearch, model::removeSearch)
                                if (state.filters.query.isEmpty()) RecentSearches(state.recents, model::setQuery, model::clearRecents)
                                if (state.filters == Filters() && !state.online) BrowseTiles(
                                    countryName,
                                    topic = { term ->
                                        focus.clearFocus()
                                        model.setQuery(term)
                                        model.findOnline()
                                    },
                                    home = { model.setFilters(Filters(countries = setOf(country))) },
                                    charts = { startView = StartView.PODCASTS; go(Place.START) },
                                )
                                if (!playback.connected) Notice(R.string.unavailable, true)
                            }
                            if (asked != null && foundShows.isNotEmpty()) ResultPills(kind, state.visible.size, foundShows.size) { kind = it }
                        }
                    }
                }
            }
            val list: LazyListScope.() -> Unit = {
                val mixed = asked != null && kind == ResultKind.ALL && foundShows.isNotEmpty()
                val stationsHere = when (place) {
                    Place.START -> startView != StartView.PODCASTS
                    Place.LIBRARY -> shelf == Shelf.STATIONS
                    // Without a single station the podcasts alone are the answer.
                    Place.SEARCH -> asked == null || foundShows.isEmpty() || kind != ResultKind.PODCASTS && !(mixed && state.online && state.visible.isEmpty())
                }
                if (place == Place.START && startView == StartView.PODCASTS) {
                    val ranked = (chart as? Loaded.Ready)?.value.orEmpty()
                    // A genre opens the page that is made for looking around; the start page stays as it is.
                    item(key = "genres") { PodcastFilterRow(browsing, width.padding(top = 18.dp), genre = null) { browsing.enter(it); podcastsOpen = PodcastRoute.Browse } }
                    item(key = "best") { CoverShelf(stringResource(R.string.best_podcasts), (if (ranked.size > STAGE) ranked.drop(STAGE) else ranked).take(BEST), { browsing.enter(); podcastsOpen = PodcastRoute.Browse }, width.padding(top = 2.dp), openShow) }
                    // Drawn from the chart and new with every mixing; what is followed already is left out.
                    val rest = ranked.drop(STAGE).filterNot { library.follows(it.id) }.shuffled(kotlin.random.Random(mix)).take(FOR_YOU)
                    if (rest.isNotEmpty()) item(key = "for you") {
                        ShelfTitle(stringResource(R.string.for_you), stringResource(R.string.shuffle_again), "mixAgain", width.padding(top = 6.dp)) { mix++ }
                    }
                    items(rest, key = { "you-${it.id}" }) { show -> ShowLine(show, false, { follow(show) }, "you-${show.id}", width.padding(horizontal = 12.dp)) { openShow(show) } }
                }
                if (place == Place.LIBRARY && shelf == Shelf.PODCASTS) followedShows(library, newest, showsAs, if (narrow) 3 else 5, playEpisode, openShow)
                if (stationsHere) {
                item(key = "list head") {
                    Column(width.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                        if (!state.favoritesOnly) {
                            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (state.failed) {
                                Notice(R.string.connection_error, true)
                                TextButton(onClick = model::findOnline, modifier = Modifier.heightIn(min = 48.dp).testTag("retrySearch")) {
                                    Text(stringResource(R.string.retry_search))
                                }
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                val title = when {
                                    state.online -> stringResource(R.string.results)
                                    place == Place.START && countryName.isNotEmpty() -> stringResource(R.string.popular_in, countryName)
                                    place == Place.START -> stringResource(R.string.popular)
                                    else -> stringResource(R.string.all_stations)
                                }
                                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    pluralStringResource(R.plurals.station_count, state.visible.size, state.visible.size),
                                    Modifier.padding(start = 12.dp), maxLines = 1,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        // A search that could not be made has its own explanation above; "no matches" would contradict it.
                        if (state.visible.isEmpty() && !state.searching && !(state.failed && !state.favoritesOnly)) {
                            Notice(if (state.favoritesOnly && state.saved.isEmpty()) R.string.no_saved else R.string.no_results)
                        }
                    }
                }
                val stations = if (mixed) state.visible.take(FIRST_RESULTS) else state.visible
                // Tiles are for browsing the directory; favorites keep their rows, where the tools for them live.
                if (state.view.grid && !state.favoritesOnly) {
                    items(tileRows(stations, columns), key = { it.first().id }) { row ->
                        Row(
                            width.padding(horizontal = 16.dp, vertical = 4.dp),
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
                    itemsIndexed(stations, key = { _, it -> it.id }) { index, station ->
                        // Only the first few of the radio page are asked for: scrolling must not call on hundreds of websites.
                        val about = if (place == Place.START && startView == StartView.RADIO && index < DESCRIBED) rememberPage(pages, station)?.about.orEmpty() else ""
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
                                FavoriteActions(station, state.shelves, model, rename = { renaming = station }, remove = { star(station) }, close = close)
                            },
                            compact = state.view.compact, streamDetails = state.view.streamDetails,
                            about = about, star = !state.favoritesOnly,
                            // Sorting, filtering and saving move the rows that stay instead of swapping the whole list.
                            modifier = (if (LocalCalm.current) Modifier else Modifier.animateItem())
                                .then(width).padding(horizontal = 12.dp),
                        )
                    }
                }
                if (stations.size < state.visible.size) item(key = "more stations") {
                    MoreResults(stringResource(R.string.all_results, state.visible.size), "moreStations", width) { kind = ResultKind.STATIONS }
                }
                if (place == Place.LIBRARY) item(key = "heard entry") { HeardEntry(width.padding(horizontal = 12.dp, vertical = 6.dp)) { historyOpen = true } }
                }
                if (foundShows.isNotEmpty() && kind != ResultKind.STATIONS) {
                    val shown = if (mixed) foundShows.take(FIRST_RESULTS) else foundShows
                    if (mixed) item(key = "shows head") { ShelfTitle(stringResource(R.string.podcasts), modifier = width.padding(top = 6.dp)) }
                    items(shown, key = { "show-${it.id}" }) { show -> ShowLine(show, library.follows(show.id), { follow(show) }, "result-${show.id}", width.padding(horizontal = 12.dp)) { openShow(show) } }
                    if (shown.size < foundShows.size) item(key = "more shows") { MoreResults(stringResource(R.string.all_podcast_results, foundShows.size), "morePodcasts", width) { kind = ResultKind.PODCASTS } }
                }
            }
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            val calm = LocalCalm.current
            val farDown by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
            LaunchedEffect(place, startView, shelf) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
            if (settingsOpen) {
                val due = alarms.alarms.collectAsState().value.let { alarms.next() }
                var sites by remember { mutableStateOf(pages.asking) }
                SettingsPage(
                    modifier = Modifier.fillMaxSize().padding(padding), back = { settingsOpen = false }, onLanguage = onLanguage,
                    values = settingValues(playback, state, due, episodeNews, warnings),
                    switches = mapOf(
                        Setting.EVEN to Turn(playback.evenSound) { command(Command.EvenSound(it)) },
                        Setting.THEME to Turn(dark) { model.setDark(it) },
                        Setting.SITES to Turn(sites) { pages.asking = it; sites = it },
                    ),
                    open = { setting ->
                        when (setting) {
                            Setting.NETWORK -> networkOpen = true
                            Setting.NEWS -> soundOpen = true
                            Setting.ALARMS -> alarmsOpen = true
                            Setting.CAR -> carOpen = true
                            Setting.HISTORY -> historyOpen = true
                            Setting.TRANSFER -> transferOpen = true
                            Setting.PODCASTS -> podcastSettingsOpen = true
                            Setting.VIEW -> viewOpen = true
                            Setting.SECURITY -> securityOpen = true
                            Setting.WARNINGS -> warningsOpen = true
                            Setting.PRIVACY -> privacyOpen = true
                            Setting.HELP -> helpOpen = true
                            Setting.EVEN, Setting.THEME, Setting.SITES, Setting.LANGUAGE -> Unit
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
                playback, command, onToggle, onStop, about = rememberPage(pages, station)?.about.orEmpty(),
                favorite = state.saved.any { it.id == station.id },
                onFavorite = { star(station) },
                recognizer = recognizer,
                onDetails = { model.showCard(station) },
                transcript = podcasts::transcript,
                ownTranscripts = ownTranscripts,
                files = episodeFiles,
                live = live,
                onDismiss = { expanded = false },
            )
        }
        podcastsOpen?.let { route ->
            PodcastScreen(route, podcasts, playback, command, navigate = { podcastsOpen = it }, mini = { MiniPlayer(playback, onToggle, playback.station?.let { on -> state.saved.any { it.id == on.id } } == true, { playback.station?.let(::star) }) { expanded = true } }, files = episodeFiles, ownTranscripts = ownTranscripts, browsing = browsing, places = { PlaceBar(null, go) }) { podcastsOpen = null; browsing.enter() }
        }
        if (carOpen) CarDialog { carOpen = false }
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
                playing = playback.active && playback.stationId == station.id, about = rememberPage(pages, station)?.about.orEmpty(),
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
        if (transferOpen) TransferDialog(model, playback, access, command, ownTranscripts) { transferOpen = false }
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
