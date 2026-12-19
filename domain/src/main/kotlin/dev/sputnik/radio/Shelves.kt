package dev.sputnik.radio

/** A named collection. It only points at favorites, so deleting it never removes a station anywhere else. */
data class Folder(val id: Int, val name: String, val stationIds: List<String> = emptyList())

/** How the listener arranged the favorites: collections, their order and the stations kept on top. */
data class Shelves(val folders: List<Folder> = emptyList(), val pinned: List<String> = emptyList()) {
    fun create(name: String): Shelves {
        val wanted = name.trim()
        if (wanted.isEmpty()) return this
        return copy(folders = folders + Folder((folders.maxOfOrNull { it.id } ?: 0) + 1, wanted))
    }

    fun rename(id: Int, name: String): Shelves {
        val wanted = name.trim()
        if (wanted.isEmpty()) return this
        return copy(folders = folders.map { if (it.id == id) it.copy(name = wanted) else it })
    }

    fun delete(id: Int): Shelves = copy(folders = folders.filterNot { it.id == id })

    fun moveFolder(id: Int, by: Int): Shelves = copy(folders = folders.moved({ it.id == id }, by))

    /** Puts the station into the collection or takes it out again. */
    fun toggle(folderId: Int, stationId: String): Shelves = copy(
        folders = folders.map {
            when {
                it.id != folderId -> it
                stationId in it.stationIds -> it.copy(stationIds = it.stationIds - stationId)
                else -> it.copy(stationIds = it.stationIds + stationId)
            }
        },
    )

    fun pin(stationId: String): Shelves =
        copy(pinned = if (stationId in pinned) pinned - stationId else pinned + stationId)

    /** Adds what another device had: collections with a new name come along, same-named ones gain its stations. */
    fun merge(other: Shelves): Shelves {
        val joined = other.folders.fold(this) { all, theirs ->
            val mine = all.folders.find { it.name.equals(theirs.name, ignoreCase = true) }
            if (mine == null) {
                val created = all.create(theirs.name)
                created.copy(folders = created.folders.dropLast(1) + created.folders.last().copy(stationIds = theirs.stationIds))
            } else {
                all.copy(folders = all.folders.map { if (it.id == mine.id) it.copy(stationIds = (it.stationIds + theirs.stationIds).distinct()) else it })
            }
        }
        return joined.copy(pinned = (pinned + other.pinned).distinct())
    }

    /** Forgets stations that are no longer favorites. */
    fun prune(saved: List<Station>): Shelves {
        val kept = saved.map { it.id }.toSet()
        return copy(folders = folders.map { it.copy(stationIds = it.stationIds.filter(kept::contains)) }, pinned = pinned.filter(kept::contains))
    }

    /** Favorites as shown: pinned ones first in the order they were pinned, then the rest in their own order. */
    fun arrange(saved: List<Station>, folderId: Int? = null): List<Station> {
        val members = folders.find { it.id == folderId }?.stationIds
        val shown = if (folderId == null || members == null) saved else saved.filter { it.id in members }
        val top = pinned.mapNotNull { id -> shown.find { it.id == id } }
        return top + shown.filterNot { it.id in pinned }
    }

    /** Moves a pinned station among the pinned ones; any other station is moved by [moveStation]. */
    fun movePinned(stationId: String, by: Int): Shelves = copy(pinned = pinned.moved({ it == stationId }, by))
}

private fun <T> List<T>.moved(which: (T) -> Boolean, by: Int): List<T> {
    val from = indexOfFirst(which)
    val to = from + by
    if (from < 0 || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

/** Moves a station one place among the favorites that are not pinned, skipping the pinned ones in between. */
fun moveStation(saved: List<Station>, pinned: List<String>, id: String, by: Int): List<Station> {
    val free = saved.filterNot { it.id in pinned }
    val from = free.indexOfFirst { it.id == id }
    val to = from + by
    if (from < 0 || to !in free.indices) return saved
    val a = saved.indexOf(free[from])
    val b = saved.indexOf(free[to])
    return saved.toMutableList().apply { this[a] = saved[b]; this[b] = saved[a] }
}
