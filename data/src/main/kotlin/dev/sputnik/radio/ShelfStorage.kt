package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for collections and pins. Damaged entries are dropped on their own. */
object ShelfStorage {
    private val gson = Gson()

    private class Saved(val folders: List<Item?>?, val pinned: List<String?>?)

    private class Item(val id: Int?, val name: String?, val stations: List<String?>?)

    fun encode(shelves: Shelves): String =
        gson.toJson(Saved(shelves.folders.map { Item(it.id, it.name, it.stationIds) }, shelves.pinned))

    fun decode(text: String): Shelves = runCatching {
        val saved = gson.fromJson(text, Saved::class.java) ?: return Shelves()
        val folders = saved.folders.orEmpty().mapNotNull { item ->
            val name = item?.name?.trim().orEmpty()
            if (item?.id == null || item.id <= 0 || name.isEmpty()) null
            else Folder(item.id, name, item.stations.orEmpty().filterNotNull().distinct())
        }.distinctBy { it.id }
        Shelves(folders, saved.pinned.orEmpty().filterNotNull().distinct())
    }.getOrDefault(Shelves())
}
