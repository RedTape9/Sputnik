package dev.sputnik.radio

/** Recent search queries, newest first, one entry per spelling-insensitive query. */
data class Recents(val items: List<String> = emptyList(), val limit: Int = 10) {
    fun add(query: String): Recents {
        val text = query.trim()
        if (text.isEmpty()) return this
        val others = items.filterNot { it.searchKey() == text.searchKey() }
        return copy(items = (listOf(text) + others).take(limit))
    }

    fun clear() = copy(items = emptyList())
}
