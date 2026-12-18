package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class LocalRecents(context: Context) : RecentQueries {
    private val preferences = context.getSharedPreferences("search", Context.MODE_PRIVATE)

    override fun load(): List<String> =
        preferences.getString("recent", null)?.split('\n')?.filter(String::isNotBlank).orEmpty()

    override fun save(queries: List<String>) {
        preferences.edit { putString("recent", queries.joinToString("\n")) }
    }
}
