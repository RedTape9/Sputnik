package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalSearches(context: Context) : SearchBook {
    private val preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    override fun load(): SavedSearches = SearchStorage.decode(preferences.getString("searches", null) ?: "null")

    override fun save(searches: SavedSearches) = preferences.edit { putString("searches", SearchStorage.encode(searches)) }
}
