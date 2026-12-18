package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

/** Played tracks and saved song titles. Only text is kept, never audio. */
interface TrackLibrary {
    var history: TrackHistory
    var songs: Songs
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
