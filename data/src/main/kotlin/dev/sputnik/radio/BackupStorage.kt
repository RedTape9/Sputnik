package dev.sputnik.radio

import com.google.gson.Gson

/** One JSON file with favorites, settings and, if wanted, the listening history. Null means "not a Sputnik backup". */
object BackupStorage {
    private const val FORMAT = "sputnik-backup"
    private val gson = Gson()

    private class SavedProfile(val mode: String?, val limit: Int?)
    private class SavedProfiles(val wifi: SavedProfile?, val mobile: SavedProfile?, val wifiOnly: Boolean?, val blockRoaming: Boolean?)
    private class Saved(
        val format: String?,
        val version: Int?,
        val favorites: String?,
        val history: String?,
        val profiles: SavedProfiles?,
        val dark: Boolean?,
        val shelves: String?,
        val podcasts: String?,
        val songs: String?,
        val texts: List<String?>?,
    )

    fun encode(backup: Backup): String = gson.toJson(
        Saved(
            FORMAT, 1,
            StationStorage.encode(backup.favorites),
            backup.history?.let(HistoryStorage::encode),
            backup.profiles?.let { SavedProfiles(it.wifi.saved(), it.mobile.saved(), it.wifiOnly, it.blockRoaming) },
            backup.dark,
            backup.shelves?.let(ShelfStorage::encode),
            backup.podcasts?.let(PodcastStorage::encode),
            backup.songs?.let(TrackStorage::encodeSongs),
            backup.texts?.map(TranscriptStorage::encode),
        ),
    )

    fun decode(text: String): Backup? = runCatching {
        val saved = gson.fromJson(text, Saved::class.java)?.takeIf { it.format == FORMAT } ?: return null
        Backup(
            favorites = StationStorage.decode(saved.favorites ?: "[]"),
            history = saved.history?.let(HistoryStorage::decode),
            profiles = saved.profiles?.let {
                Profiles(it.wifi.restored(), it.mobile.restored(), it.wifiOnly == true, it.blockRoaming == true)
            },
            dark = saved.dark,
            shelves = saved.shelves?.let(ShelfStorage::decode),
            podcasts = saved.podcasts?.let(PodcastStorage::decode),
            songs = saved.songs?.let(TrackStorage::decodeSongs),
            texts = saved.texts?.mapNotNull { it?.let(TranscriptStorage::decodeWritten) },
        )
    }.getOrNull()

    private fun Profile.saved() = SavedProfile(mode.name, limit)

    private fun SavedProfile?.restored() = Profile(
        mode = Mode.entries.find { it.name == this?.mode } ?: Mode.AUTO,
        limit = this?.limit?.takeIf { it > 0 },
    )
}
