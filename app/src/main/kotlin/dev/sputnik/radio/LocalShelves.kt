package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalShelves(context: Context) : ShelfBook {
    private val preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    override fun load(): Shelves = ShelfStorage.decode(preferences.getString("shelves", null) ?: "null")

    override fun save(shelves: Shelves) = preferences.edit { putString("shelves", ShelfStorage.encode(shelves)) }
}
