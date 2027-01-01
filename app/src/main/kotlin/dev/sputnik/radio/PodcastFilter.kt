package dev.sputnik.radio

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit

/** What the listener looks for among podcasts. It outlives the page, so the way back from a show leads to the same place in the same list. */
@Stable
internal class PodcastBrowsing(context: Context) {
    private val preferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private var spoken by mutableStateOf(preferences.getString(LANGUAGE, null)?.let { code -> ShowLanguage.entries.find { it.code == code } })

    /** Kept for good: who listens in Russian today does so tomorrow. */
    var language: ShowLanguage?
        get() = spoken
        set(value) {
            spoken = value
            preferences.edit { putString(LANGUAGE, value?.code) }
            list.requestScrollToItem(0)
        }
    var genre by mutableStateOf<Genre?>(null)
        private set
    var branch by mutableStateOf<Genre?>(null)
        private set
    var typed by mutableStateOf("")
    var asked by mutableStateOf("")
    val list = LazyListState()

    /** Apple turns away those who ask too often, so what was answered lately is not asked again. */
    private val answers = object : LinkedHashMap<Any, Pair<Long, List<Podcast>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Any, Pair<Long, List<Podcast>>>) = size > KEPT
    }

    fun known(question: Any): List<Podcast>? = synchronized(answers) {
        answers[question]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second
    }

    /** An empty answer may be a hiccup of the catalog and is not worth keeping. */
    fun answer(question: Any, ask: () -> List<Podcast>): List<Podcast> = known(question) ?: ask().also {
        if (it.isNotEmpty()) synchronized(answers) { answers[question] = System.currentTimeMillis() to it }
    }

    /** What a chart depends on; the start page and the page for looking around share their answers. */
    fun chartQuestion(country: String, narrow: Genre? = branch ?: genre): Any = listOf(country(country), narrow, narrow != null || language != null)

    /** A genre, one of its branches, or nothing in particular. The same one again takes it back. */
    fun choose(wanted: Genre?) {
        when {
            wanted == null || wanted == genre -> { genre = null; branch = null }
            wanted.parent != null && wanted.parent == genre -> branch = wanted.takeIf { it != branch }
            else -> { genre = wanted; branch = null }
        }
        list.requestScrollToItem(0)
    }

    /** A fresh start, with [wanted] chosen already. */
    fun enter(wanted: Genre? = null) {
        typed = ""
        asked = ""
        genre = null
        choose(wanted)
    }

    fun chart(catalog: PodcastCatalog, country: String, narrow: Genre? = branch ?: genre): List<Podcast> = country(country).let { where ->
        if (narrow == null && language == null) catalog.top(where) else catalog.top(where, narrow)
    }

    fun country(own: String): String = language?.country(own) ?: own

    private companion object {
        const val LANGUAGE = "podcastLanguage"
        const val KEPT = 30
        const val FRESH_MS = 30 * 60_000L
    }
}

@Composable
internal fun rememberPodcastBrowsing(): PodcastBrowsing {
    val context = LocalContext.current
    return remember { PodcastBrowsing(context) }
}

/**
 * The one row that narrows podcasts down: the language, then the genres. A chosen genre moves to the front and makes
 * room for its branches. With [counts], for a search, only genres that were found are offered, with their numbers.
 */
@Composable
internal fun PodcastFilterRow(browsing: PodcastBrowsing, modifier: Modifier = Modifier, genre: Genre? = browsing.genre, counts: List<Pair<Genre, Int>>? = null, choose: (Genre) -> Unit = browsing::choose) {
    val number = { one: Genre -> counts?.firstOrNull { it.first == one }?.second }
    key(genre) {
        Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LanguagePill(browsing)
            if (genre != null) {
                val name = stringResource(genre.label)
                AreaPill(named(name, number(genre)), true, "genre-${genre.name}", trailing = {
                    Icon(Icons.Default.Close, stringResource(R.string.genre_clear, name), it)
                }) { choose(genre) }
            }
            val others = counts?.map { it.first }?.filter { it != genre } ?: genre?.branches ?: Genre.broad
            others.forEach { one -> AreaPill(named(stringResource(one.label), number(one)), one == browsing.branch, "genre-${one.name}") { choose(one) } }
        }
    }
}

private fun named(name: String, count: Int?) = if (count == null) name else "$name $count"

@Composable
private fun LanguagePill(browsing: PodcastBrowsing) {
    var open by remember { mutableStateOf(false) }
    val own = LocalConfiguration.current.locales[0].language
    Box {
        AreaPill(browsing.language?.ownName ?: stringResource(R.string.show_language), false, "showLanguage", trailing = { Icon(Icons.Default.ArrowDropDown, null, it) }) { open = true }
        DropdownMenu(open, { open = false }) {
            (listOf(null) + ShowLanguage.entries.sortedByDescending { it.code == own }).forEach { one ->
                DropdownMenuItem(
                    text = { Text(one?.ownName ?: stringResource(R.string.show_language_any)) },
                    onClick = { open = false; browsing.language = one },
                    trailingIcon = { if (one == browsing.language) Icon(Icons.Default.Check, null) },
                    modifier = Modifier.testTag("language-${one?.code ?: "any"}"),
                )
            }
        }
    }
}
