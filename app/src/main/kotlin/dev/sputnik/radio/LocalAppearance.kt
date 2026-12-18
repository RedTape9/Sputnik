package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalAppearance(context: Context) : Appearance {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    override var dark: Boolean?
        get() = if (preferences.contains("dark")) preferences.getBoolean("dark", false) else null
        set(value) = preferences.edit { if (value == null) remove("dark") else putBoolean("dark", value) }
}
