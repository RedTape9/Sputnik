package dev.sputnik.radio

import java.net.URLEncoder

/** Music apps that can look a song up. The label is the brand name and needs no translation. */
enum class MusicService(val label: String, val appId: String) {
    Spotify("Spotify", "com.spotify.music"),
    Deezer("Deezer", "deezer.android.app"),
    YouTubeMusic("YouTube Music", "com.google.android.apps.youtube.music"),
    YouTube("YouTube", "com.google.android.youtube"),
    AppleMusic("Apple Music", "com.apple.android.music"),
    ;

    /** The service's own search address for this song; its app opens such addresses directly. */
    fun searchLink(track: Track): String {
        val words = searchQuery(track)
        val query = URLEncoder.encode(words, "UTF-8")
        val path = query.replace("+", "%20")
        return when (this) {
            Spotify -> "https://open.spotify.com/search/$path"
            Deezer -> "https://www.deezer.com/search/$path"
            YouTubeMusic -> "https://music.youtube.com/search?q=$query"
            YouTube -> "https://www.youtube.com/results?search_query=$query"
            AppleMusic -> "https://music.apple.com/search?term=$query"
        }
    }
}
