package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class LocalFavorites(context: Context) : Favorites {
    private val preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    override fun load(): List<Station> =
        StationStorage.decode(preferences.getString("stations", null) ?: "[]")

    override fun save(stations: List<Station>) {
        preferences.edit { putString("stations", StationStorage.encode(stations)) }
        changes.update { it + 1 }
    }

    companion object {
        /** Counts every change, so that the app and the car display notice what the other one did. */
        val changes = MutableStateFlow(0)
    }
}
