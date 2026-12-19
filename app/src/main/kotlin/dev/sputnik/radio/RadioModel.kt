package dev.sputnik.radio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface Favorites {
    fun load(): List<Station>
    fun save(stations: List<Station>)
}

interface ShelfBook {
    fun load(): Shelves
    fun save(shelves: Shelves)
}

private class RememberedShelves : ShelfBook {
    private var kept = Shelves()
    override fun load() = kept
    override fun save(shelves: Shelves) { kept = shelves }
}

/** Whether suggestions may use the listener's own listening. */
interface DiscoveryBook {
    var personal: Boolean
}

private class RememberedDiscovery : DiscoveryBook {
    override var personal: Boolean = true
}

interface SearchBook {
    fun load(): SavedSearches
    fun save(searches: SavedSearches)
}

private class RememberedSearches : SearchBook {
    private var kept = SavedSearches()
    override fun load() = kept
    override fun save(searches: SavedSearches) { kept = searches }
}

interface RecentQueries {
    fun load(): List<String>
    fun save(queries: List<String>)
}

/** Start list kept on the device so that the next launch needs no network. */
interface CatalogCache {
    fun load(): List<Station>
    fun save(stations: List<Station>)
}

private object NoCache : CatalogCache {
    override fun load() = emptyList<Station>()
    override fun save(stations: List<Station>) = Unit
}

/** The listener's choice of light or dark; null follows the system. */
interface Appearance {
    var dark: Boolean?
    var view: ViewOptions
        get() = ViewOptions()
        set(_) = Unit
}

private object SystemAppearance : Appearance {
    override var dark: Boolean? = null
    override var view: ViewOptions = ViewOptions()
}

private object ForgottenQueries : RecentQueries {
    override fun load() = emptyList<String>()
    override fun save(queries: List<String>) = Unit
}

sealed interface Adding {
    data object Idle : Adding
    data object Checking : Adding
    data object Done : Adding
    data class Failed(val reason: Rejection) : Adding
}

data class RadioState(
    val stations: List<Station>,
    val saved: List<Station>,
    val filters: Filters = Filters(),
    val favoritesOnly: Boolean = false,
    val searching: Boolean = false,
    val online: Boolean = false,
    val failed: Boolean = false,
    val sort: Sort = Sort.RELEVANCE,
    val recents: Recents = Recents(),
    val adding: Adding = Adding.Idle,
    val dark: Boolean? = null,
    val listened: List<Station> = emptyList(),
    val shelves: Shelves = Shelves(),
    val folder: Int? = null,
    val card: Station? = null,
    val sharedMissing: Boolean = false,
    val troubled: Set<String> = emptySet(),
    val searches: SavedSearches = SavedSearches(),
    val personal: Boolean = true,
    val view: ViewOptions = ViewOptions(),
    val plainStreams: Boolean = false,
) {
    private val source = if (favoritesOnly) shelves.arrange(saved, folder) else stations
    val facets = facets(source)
    val visible = sortStations(selectStations(source, filters, troubled), sort)

    /** Recommendations belong to the start list; they step aside for a search and for the favorites. */
    val recommending = !favoritesOnly && !online && filters.query.isBlank()

    /** Suggestions respect the active filters. */
    val candidates = if (recommending) selectStations(stations, filters, troubled) else emptyList()
    val othersLike = mostListened(candidates, PICKS)
    val forYou = if (personal) recommend(candidates, saved + listened, PICKS) else emptyList()
    val fresh = newest(candidates, PICKS)

    fun surprise(seed: Int) = randomPicks(candidates, seed, PICKS)
}

private const val SAVED_LOOKUPS = 40
private const val PICKS = 12

class RadioModel(
    private val catalog: StationCatalog,
    private val favorites: Favorites,
    private val seed: List<Station>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val queries: RecentQueries = ForgottenQueries,
    private val resolve: (String) -> Resolution = { Resolution.Rejected(Rejection.UNREACHABLE) },
    private val popular: PopularStations = PopularStations { emptyList() },
    private val cache: CatalogCache = NoCache,
    private val country: String = "",
    private val appearance: Appearance = SystemAppearance,
    private val shelves: ShelfBook = RememberedShelves(),
    private val lookup: StationLookup = StationLookup { null },
    private val searches: SearchBook = RememberedSearches(),
    private val discovery: DiscoveryBook = RememberedDiscovery(),
    private val policy: StreamPolicy = RememberedPolicy(),
) : ViewModel() {
    private var home = cache.load().ifEmpty { seed }.permitted(policy.plain)
    private val current = MutableStateFlow(
        RadioState(home, favorites.load(), recents = Recents(queries.load()), dark = appearance.dark, shelves = shelves.load(), searches = searches.load(),
            personal = discovery.personal, view = appearance.view, plainStreams = policy.plain,
        ),
    )
    val state = current.asStateFlow()
    private var request: Job? = null

    init {
        refreshHome()
    }

    /** The user's country comes first, then the world, each led by well-described stations. A failed or empty answer keeps the list already shown. */
    private fun refreshHome() = viewModelScope.launch {
        val fresh = withContext(dispatcher) {
            val regions = listOf(country.ifBlank { null }, null).distinct()
            val stations = mergeVariants(regions.flatMap { rankByQuality(mergeVariants(popularOrNothing(it))) })
            stations.also { if (it.isNotEmpty()) cache.save(it) }
        }
        refreshSavedDetails(fresh)
        if (fresh.isEmpty()) return@launch
        refreshFavorites(fresh)
        home = fresh
        current.update { if (it.online || it.searching) it else it.copy(stations = fresh) }
    }

    /** Favorites saved long ago gain logos and new stream addresses whenever the directory shows them again. */
    /**
     * Favorites that the start list does not contain are asked from the directory one by one,
     * so they also get a logo, a website or new addresses that appeared after they were saved.
     */
    private suspend fun refreshSavedDetails(fresh: List<Station>) {
        val known = fresh.map { it.id }.toSet()
        val wanted = current.value.saved.filter { !it.isCustom && it.id !in known }.take(SAVED_LOOKUPS)
        if (wanted.isEmpty()) return
        val found = withContext(dispatcher) { wanted.mapNotNull { runCatching { lookup.byId(it.id) }.getOrNull() } }
        if (found.isNotEmpty()) refreshFavorites(found)
    }

    private fun refreshFavorites(directory: List<Station>) {
        val updated = refreshSaved(current.value.saved, directory)
        if (updated == current.value.saved) return
        favorites.save(updated)
        current.update { it.copy(saved = updated) }
    }

    private fun popularOrNothing(region: String?): List<Station> =
        try {
            popular.popular(region)
        } catch (_: IOException) {
            emptyList()
        }

    fun setQuery(query: String) {
        request?.cancel()
        current.update {
            it.copy(
                stations = home, filters = it.filters.copy(query = query),
                failed = false, online = false, searching = false,
            )
        }
    }

    fun setFilters(filters: Filters) {
        current.update { it.copy(filters = filters) }
    }

    fun setPersonal(allowed: Boolean) {
        discovery.personal = allowed
        current.update { it.copy(personal = allowed) }
    }

    private fun keepSearches(changed: SavedSearches) {
        if (changed == current.value.searches) return
        searches.save(changed)
        current.update { it.copy(searches = changed) }
    }

    /** Keeps the conditions on screen under a name. */
    fun saveSearch(name: String) = keepSearches(current.value.searches.save(name, current.value.filters))

    fun removeSearch(name: String) = keepSearches(current.value.searches.remove(name))

    /** One tap brings the conditions back; a saved query is also asked from the directory again. */
    fun applySearch(search: SavedSearch) {
        setQuery(search.filters.query)
        setFilters(search.filters)
        if (search.filters.query.isNotBlank()) findOnline()
    }

    /** What was heard counts as taste next to the favorites. */
    fun setListened(stations: List<Station>) {
        current.update { if (it.listened == stations) it else it.copy(listened = stations) }
    }

    /** Stations that could not be played on this device lately. */
    fun setTroubled(ids: Set<String>) {
        current.update { if (it.troubled == ids) it else it.copy(troubled = ids) }
    }

    fun setDark(dark: Boolean) {
        appearance.dark = dark
        current.update { it.copy(dark = dark) }
    }

    fun setView(view: ViewOptions) {
        appearance.view = view
        current.update { it.copy(view = view) }
    }

    fun setSort(sort: Sort) {
        current.update { it.copy(sort = sort) }
    }

    fun clearRecents() = remember(state.value.recents.clear())

    /** Removes the stored copy of the start list; the list on screen stays until the next start. */
    fun clearCache() = cache.save(emptyList())

    /** Adds imported stations; ones already saved stay untouched. */
    fun addStations(stations: List<Station>) = saveFavorites((current.value.saved + stations).distinctBy { it.id })

    fun rename(id: String, name: String) = saveFavorites(renameStation(current.value.saved, id, name))

    fun preview(list: String): ImportPreview? = previewImport(list, current.value.saved, policy.plain)

    /**
     * Switching unencrypted streams off takes them out of the list at once; either way the directories are asked again,
     * because they answer differently. Saved stations stay: the player refuses their plain streams while the switch is off.
     */
    fun allowPlainStreams(allowed: Boolean) {
        if (allowed == policy.plain) return
        policy.plain = allowed
        home = home.permitted(allowed)
        current.update { it.copy(plainStreams = allowed, stations = it.stations.permitted(allowed)) }
        refreshHome()
    }

    fun exportFavorites(): Export = exportM3u(current.value.saved)

    fun backup(history: ListeningHistory?, profiles: Profiles): String =
        BackupStorage.encode(Backup(current.value.saved, history, profiles, current.value.dark, current.value.shelves))

    /** Applies a backup file to favorites and appearance. Null means the file is no backup and nothing changed. */
    fun restore(file: String, replace: Boolean, history: ListeningHistory, profiles: Profiles): Backup? {
        val backup = BackupStorage.decode(file) ?: return null
        val restored = Backup(current.value.saved, history, profiles, current.value.dark, current.value.shelves).restore(backup, replace)
        saveFavorites(restored.favorites)
        restored.shelves?.let { kept -> arrange { kept.prune(restored.favorites) } }
        restored.dark?.let(::setDark)
        return restored
    }

    /** Puts the favorites, their order and their collections back exactly as they were, to take a removal back. */
    fun restoreFavorites(stations: List<Station>, kept: Shelves) {
        favorites.save(stations)
        current.update { it.copy(saved = stations) }
        arrange { kept }
    }

    private fun saveFavorites(stations: List<Station>) {
        favorites.save(stations)
        current.update { it.copy(saved = stations) }
        arrange { it.prune(stations) }
    }

    private fun arrange(change: (Shelves) -> Shelves) {
        val changed = change(current.value.shelves)
        if (changed == current.value.shelves) return
        shelves.save(changed)
        current.update { state -> state.copy(shelves = changed, folder = state.folder?.takeIf { id -> changed.folders.any { it.id == id } }) }
    }

    fun showCard(station: Station) = current.update { it.copy(card = station) }

    fun closeCard() = current.update { it.copy(card = null, sharedMissing = false) }

    /** Opens the card of a station from a shared text. Known stations open at once, others are asked from the directory. */
    fun openShared(text: String) {
        val id = sharedStationId(text) ?: return current.update { it.copy(sharedMissing = true) }
        val known = with(current.value) { (saved + stations).find { it.id == id } }
        if (known != null) return showCard(known)
        viewModelScope.launch {
            val found = withContext(dispatcher) { runCatching { lookup.byId(id) }.getOrNull() }
            current.update { if (found != null) it.copy(card = found) else it.copy(sharedMissing = true) }
        }
    }

    fun showFolder(id: Int?) = current.update { it.copy(folder = id) }
    fun createFolder(name: String) = arrange { it.create(name) }
    fun renameFolder(id: Int, name: String) = arrange { it.rename(id, name) }
    fun deleteFolder(id: Int) = arrange { it.delete(id) }
    fun moveFolder(id: Int, by: Int) = arrange { it.moveFolder(id, by) }
    fun toggleInFolder(folderId: Int, stationId: String) = arrange { it.toggle(folderId, stationId) }
    fun pin(stationId: String) = arrange { it.pin(stationId) }

    /** Pinned stations move among the pinned ones, the others among themselves. */
    fun moveFavorite(stationId: String, by: Int) {
        val state = current.value
        if (stationId in state.shelves.pinned) arrange { it.movePinned(stationId, by) }
        else saveFavorites(moveStation(state.saved, state.shelves.pinned, stationId, by))
    }

    fun clearFavorites() {
        saveFavorites(emptyList())
    }

    private fun remember(recents: Recents) {
        queries.save(recents.items)
        current.update { it.copy(recents = recents) }
    }

    fun findOnline() {
        request?.cancel()
        val query = state.value.filters.query
        remember(state.value.recents.add(query))
        current.update { it.copy(searching = true, failed = false, favoritesOnly = false) }
        request = viewModelScope.launch {
            try {
                val results = withContext(dispatcher) { catalog.search(query) }
                refreshFavorites(results)
                current.update { it.copy(stations = results, online = true, searching = false) }
            } catch (_: IOException) {
                current.update { it.copy(failed = true, searching = false) }
            }
        }
    }

    fun toggleFavorite(station: Station) {
        val state = current.value
        val updated = if (state.saved.any { it.id == station.id }) {
            state.saved.filterNot { it.id == station.id }
        } else {
            // Save the complete station even when only one variant matches the filter.
            state.saved + (state.stations.firstOrNull { it.id == station.id } ?: station)
        }
        saveFavorites(updated)
    }

    /** Checks the address off the main thread and saves the stream as a station of its own. */
    fun addStation(address: String) {
        current.update { it.copy(adding = Adding.Checking) }
        viewModelScope.launch {
            when (val result = withContext(dispatcher) { resolve(address) }) {
                is Resolution.Rejected -> current.update { it.copy(adding = Adding.Failed(result.reason)) }
                is Resolution.Audio -> {
                    val station = customStation(result)
                    val updated = current.value.saved.filterNot { it.id == station.id } + station
                    favorites.save(updated)
                    current.update { it.copy(saved = updated, favoritesOnly = true, adding = Adding.Done) }
                }
            }
        }
    }

    fun finishAdding() {
        current.update { it.copy(adding = Adding.Idle) }
    }

    fun showFavorites(only: Boolean) {
        current.update { it.copy(favoritesOnly = only) }
    }
}
