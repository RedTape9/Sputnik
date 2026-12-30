package dev.sputnik.radio

import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The latest episodes of the followed shows, for the pages that tell what is new. */
interface NewestEpisodes {
    val state: StateFlow<Newest>

    /** Asks the shows that have not been asked for a while. Slow; not for the main thread. */
    fun refresh(library: PodcastLibrary, wifi: Boolean)
}

internal object NoNewest : NewestEpisodes {
    override val state = MutableStateFlow(Newest())
    override fun refresh(library: PodcastLibrary, wifi: Boolean) = Unit
}

/** Keeps what was found in [file]. Feeds can be large, so on a mobile connection they are asked far less often. */
class LocalNewest(private val file: File, private val catalog: PodcastCatalog, private val now: () -> Long = System::currentTimeMillis) : NewestEpisodes {
    override val state = MutableStateFlow(Newest())
    private var read = false

    @Synchronized override fun refresh(library: PodcastLibrary, wifi: Boolean) {
        if (!read) {
            read = true
            state.value = runCatching { NewestStorage.decode(file.readText()) }.getOrDefault(Newest())
        }
        val before = state.value
        var newest = before.only(library)
        for (show in newest.due(library, now(), if (wifi) WIFI else MOBILE)) {
            val found = try {
                catalog.episodes(show)
            } catch (_: IOException) {
                continue
            }
            newest = newest.with(show, found.map { it.copy(summary = "") }, now())
            state.value = newest
        }
        state.value = newest
        if (newest != before) runCatching { file.writeText(NewestStorage.encode(newest)) }
    }

    private companion object {
        const val WIFI = 30 * 60_000L
        const val MOBILE = 6 * 60 * 60_000L
    }
}
