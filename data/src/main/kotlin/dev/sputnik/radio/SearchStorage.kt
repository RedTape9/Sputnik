package dev.sputnik.radio

import com.google.gson.Gson

/** JSON for saved searches. Entries without a name or without any condition are dropped. */
object SearchStorage {
    private val gson = Gson()

    private class Item(
        val name: String?, val query: String?, val countries: List<String?>?, val languages: List<String?>?, val tags: List<String?>?,
        val codecs: List<String?>?, val minimum: Int?, val maximum: Int?, val includeUnknown: Boolean?, val hls: Boolean?, val checkedOnly: Boolean?,
    )

    private fun List<String?>?.clean() = orEmpty().filterNotNull().toSet()

    fun encode(searches: SavedSearches): String = gson.toJson(
        searches.items.map { (name, f) ->
            Item(
                name, f.query, f.countries.toList(), f.languages.toList(), f.tags.toList(), f.codecs.toList(),
                f.minimum, f.maximum, f.includeUnknown, f.hls, f.checkedOnly,
            )
        },
    )

    fun decode(text: String): SavedSearches = runCatching {
        gson.fromJson(text, Array<Item?>::class.java).orEmpty().fold(SavedSearches()) { all, item ->
            if (item == null) return@fold all
            val filters = Filters(
                item.query.orEmpty(), item.countries.clean(), item.languages.clean(), item.tags.clean(), item.codecs.clean(),
                item.minimum?.takeIf { it > 0 }, item.maximum?.takeIf { it > 0 }, item.includeUnknown == true, item.hls, item.checkedOnly == true,
            )
            all.save(item.name.orEmpty(), filters)
        }
    }.getOrDefault(SavedSearches())
}
