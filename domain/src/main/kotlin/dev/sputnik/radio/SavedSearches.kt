package dev.sputnik.radio

/** A set of search conditions under a name the listener chose, for example "Jazz from 192 kbit/s". */
data class SavedSearch(val name: String, val filters: Filters)

data class SavedSearches(val items: List<SavedSearch> = emptyList()) {
    /** A search without any condition is not worth a name; saving under an existing name replaces that search. */
    fun save(name: String, filters: Filters): SavedSearches {
        val wanted = name.trim()
        if (wanted.isEmpty() || filters == Filters()) return this
        return copy(items = items.filterNot { it.name.equals(wanted, ignoreCase = true) } + SavedSearch(wanted, filters))
    }

    fun remove(name: String): SavedSearches = copy(items = items.filterNot { it.name == name })
}

/** A name to offer when saving: the query and the active conditions, as the listener sees them on screen. */
fun Filters.suggestedName(): String =
    (listOf(query.trim()) + conditions().map { it.label }).filter(String::isNotEmpty).joinToString(" · ")
