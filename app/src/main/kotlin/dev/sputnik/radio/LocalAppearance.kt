package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalAppearance(context: Context) : Appearance {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    override var dark: Boolean?
        get() = if (preferences.contains("dark")) preferences.getBoolean("dark", false) else null
        set(value) = preferences.edit { if (value == null) remove("dark") else putBoolean("dark", value) }

    override var view: ViewOptions
        get() = ViewOptions(
            grid = preferences.getBoolean("grid", false),
            compact = preferences.getBoolean("compact", false),
            // A new key: rows used to show the stream facts by default, and that old default must not stick.
            streamDetails = preferences.getBoolean("stream-facts", false),
            picksFirst = preferences.getBoolean("picks-first", false),
            black = preferences.getBoolean("black", false),
            calm = preferences.getBoolean("calm", false),
            wallpaper = preferences.getBoolean("wallpaper", false),
        )
        set(value) = preferences.edit {
            putBoolean("grid", value.grid)
            putBoolean("compact", value.compact)
            putBoolean("stream-facts", value.streamDetails)
            putBoolean("picks-first", value.picksFirst)
            putBoolean("black", value.black)
            putBoolean("calm", value.calm)
            putBoolean("wallpaper", value.wallpaper)
        }
}
