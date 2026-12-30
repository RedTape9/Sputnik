package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

/** Whether the listener allows unencrypted http streams. */
interface StreamPolicy {
    var plain: Boolean
}

class RememberedPolicy(override var plain: Boolean = false) : StreamPolicy

class ListeningPreferences(context: Context) : StreamPolicy {
    private val storage = context.getSharedPreferences("listening", Context.MODE_PRIVATE)

    private fun profile(key: String) = Profile(
        mode = Mode.entries.find { it.name == storage.getString("$key-mode", null) } ?: Mode.AUTO,
        limit = storage.getInt("$key-limit", 0).takeIf { it > 0 },
    )

    var profiles: Profiles
        get() = Profiles(
            wifi = profile("wifi"),
            mobile = profile("mobile"),
            wifiOnly = storage.getBoolean("wifi-only", false),
            blockRoaming = storage.getBoolean("block-roaming", false),
        )
        set(value) {
            storage.edit {
                for ((key, profile) in listOf("wifi" to value.wifi, "mobile" to value.mobile)) {
                    putString("$key-mode", profile.mode.name)
                    putInt("$key-limit", profile.limit ?: 0)
                }
                putBoolean("wifi-only", value.wifiOnly)
                putBoolean("block-roaming", value.blockRoaming)
            }
        }

    /** On unless the listener switches it off: many stations broadcast over plain http only. */
    override var plain: Boolean
        get() = storage.getBoolean("plain-streams", true)
        set(value) = storage.edit { putBoolean("plain-streams", value) }

    var buffer: BufferProfile
        get() = BufferProfile.entries.find { it.name == storage.getString("buffer", null) } ?: BufferProfile.Normal
        set(value) = storage.edit { putString("buffer", value.name) }

    /** Whether Android may write captions for what Sputnik plays. */
    var captions: Boolean
        get() = storage.getBoolean("captions", true)
        set(value) = storage.edit { putBoolean("captions", value) }

    /** Whether all stations are brought to the same loudness. */
    var evenSound: Boolean
        get() = storage.getBoolean("even-sound", true)
        set(value) = storage.edit { putBoolean("even-sound", value) }

    /** Whether stations' own websites may be asked for a description and a picture. */
    var siteInfo: Boolean
        get() = storage.getBoolean("site-info", true)
        set(value) = storage.edit { putBoolean("site-info", value) }

    var news: NewsWish
        get() = NewsWish(
            storage.getBoolean("news-on", false), storage.getString("news-station", null)?.let(StationStorage::decode)?.firstOrNull(),
            storage.getInt("news-minutes", 5).coerceIn(1, 30),
        )
        set(value) = storage.edit {
            putBoolean("news-on", value.on)
            putString("news-station", value.station?.let { StationStorage.encode(listOf(it)) })
            putInt("news-minutes", value.minutes)
        }

    var dataUse: DataUse
        get() = DataUseStorage.decode(storage.getString("data-use", null) ?: "null")
        set(value) = storage.edit { putString("data-use", DataUseStorage.encode(value)) }

    /** Stations that gave up after all retries; the mark goes away the next time the station plays. */
    var troubled: Set<String>
        get() = storage.getStringSet("troubled", emptySet()).orEmpty().toSet()
        set(value) = storage.edit { putStringSet("troubled", value) }

    fun pin(id: String): String? = storage.getString("station-$id", null)

    fun setPin(id: String, url: String?) {
        storage.edit { putString("station-$id", url) }
    }
}
