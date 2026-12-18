package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalFavorites(context: Context) : Favorites {
    private val preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    override fun load(): List<Station> =
        StationStorage.decode(preferences.getString("stations", null) ?: "[]")

    override fun save(stations: List<Station>) {
        preferences.edit { putString("stations", StationStorage.encode(stations)) }
    }
}
