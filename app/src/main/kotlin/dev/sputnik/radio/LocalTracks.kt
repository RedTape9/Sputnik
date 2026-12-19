package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

/** Played tracks and saved song titles. Only text is kept, never audio. */
interface TrackLibrary {
    var history: TrackHistory
    var songs: Songs
}

/** Stations the listener tuned in to. */
interface StationLog {
    var history: ListeningHistory
}

class LocalListening(context: Context) : StationLog {
    private val preferences = context.getSharedPreferences("listening-history", Context.MODE_PRIVATE)

    override var history: ListeningHistory
        get() = HistoryStorage.decode(preferences.getString("stations", null) ?: "null")
        set(value) = preferences.edit { putString("stations", HistoryStorage.encode(value)) }
}

class LocalTracks(context: Context) : TrackLibrary {
    private val preferences = context.getSharedPreferences("tracks", Context.MODE_PRIVATE)

    override var history: TrackHistory
        get() = TrackStorage.decodeHistory(preferences.getString("history", null) ?: "[]")
        set(value) = preferences.edit { putString("history", TrackStorage.encodeHistory(value)) }

    override var songs: Songs
        get() = TrackStorage.decodeSongs(preferences.getString("songs", null) ?: "[]")
        set(value) = preferences.edit { putString("songs", TrackStorage.encodeSongs(value)) }
}

/** What the listener follows and has heard of podcasts. */
interface PodcastShelf {
    var library: PodcastLibrary
}

class RememberedPodcasts(override var library: PodcastLibrary = PodcastLibrary()) : PodcastShelf

class LocalPodcasts(context: Context) : PodcastShelf {
    private val storage = context.getSharedPreferences("podcasts", Context.MODE_PRIVATE)

    override var library: PodcastLibrary
        get() = PodcastStorage.decode(storage.getString("library", null) ?: "null")
        set(value) = storage.edit { putString("library", PodcastStorage.encode(value)) }
}
