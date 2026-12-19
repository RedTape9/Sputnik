package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalDiscovery(context: Context) : DiscoveryBook {
    private val preferences = context.getSharedPreferences("discovery", Context.MODE_PRIVATE)

    override var hidden: List<Station>
        get() = StationStorage.decode(preferences.getString("hidden", null) ?: "[]")
        set(value) = preferences.edit { putString("hidden", StationStorage.encode(value)) }

    override var personal: Boolean
        get() = preferences.getBoolean("personal", true)
        set(value) = preferences.edit { putBoolean("personal", value) }
}
