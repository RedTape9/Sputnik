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

interface RecentQueries {
    fun load(): List<String>
    fun save(queries: List<String>)
}

private object ForgottenQueries : RecentQueries {
    override fun load() = emptyList<String>()
    override fun save(queries: List<String>) = Unit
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
) {
    private val source = if (favoritesOnly) saved else stations
    val facets = facets(source)
    val visible = sortStations(selectStations(source, filters), sort)
}

class RadioModel(
    private val catalog: StationCatalog,
    private val favorites: Favorites,
    private val seed: List<Station>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val queries: RecentQueries = ForgottenQueries,
) : ViewModel() {
    private val current = MutableStateFlow(
        RadioState(seed, favorites.load(), recents = Recents(queries.load())),
    )
    val state = current.asStateFlow()
    private var request: Job? = null

    fun setQuery(query: String) {
        request?.cancel()
        current.update {
            it.copy(
                stations = seed, filters = it.filters.copy(query = query),
                failed = false, online = false, searching = false,
            )
        }
    }

    fun setFilters(filters: Filters) {
        current.update { it.copy(filters = filters) }
    }

    fun setSort(sort: Sort) {
        current.update { it.copy(sort = sort) }
    }

    fun clearRecents() = remember(state.value.recents.clear())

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
        favorites.save(updated)
        current.value = state.copy(saved = updated)
    }

    fun showFavorites(only: Boolean) {
        current.update { it.copy(favoritesOnly = only) }
    }
}
