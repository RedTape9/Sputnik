package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit

class ListeningPreferences(context: Context) {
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

    fun pin(id: String): String? = storage.getString("station-$id", null)

    fun setPin(id: String, url: String?) {
        storage.edit { putString("station-$id", url) }
    }
}
