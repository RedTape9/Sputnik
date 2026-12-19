package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalDiscovery(context: Context) : DiscoveryBook {
    private val preferences = context.getSharedPreferences("discovery", Context.MODE_PRIVATE)

    init {
        // Hiding stations was removed; whatever an older version hid is shown again and its list is dropped.
        if (preferences.contains("hidden")) preferences.edit { remove("hidden") }
    }

    override var personal: Boolean
        get() = preferences.getBoolean("personal", true)
        set(value) = preferences.edit { putBoolean("personal", value) }
}
