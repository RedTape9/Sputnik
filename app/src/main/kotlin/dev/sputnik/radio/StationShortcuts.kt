package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

private const val QUICK_ACTIONS = 4

/** Stations on the home screen: quick actions on the app icon and shortcuts the listener pins there. */
object StationShortcuts {
    private fun shortcut(context: Context, station: Station) = ShortcutInfoCompat.Builder(context, "station-${station.id}")
        .setShortLabel(station.name.take(24))
        .setLongLabel(station.name)
        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_radio))
        .setIntent(
            Intent(context, MainActivity::class.java).setAction(PLAY_STATION).putExtra(STATION_ID, station.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        .build()

    /** The first favorites, pinned ones first, appear when the app icon is pressed for a while. */
    fun publish(context: Context, favorites: List<Station>) {
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, favorites.take(QUICK_ACTIONS).map { shortcut(context, it) }) }
    }

    fun canPin(context: Context): Boolean = runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }.getOrDefault(false)

    /** Asks the home screen to place a shortcut; the home screen shows its own confirmation. */
    fun pin(context: Context, station: Station) {
        runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcut(context, station), null) }
    }
}
