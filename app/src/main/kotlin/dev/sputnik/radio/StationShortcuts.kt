package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toBitmap
import coil.request.ImageRequest
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

private const val QUICK_ACTIONS = 4

/** Stations on the home screen: quick actions on the app icon and shortcuts the listener pins there. */
object StationShortcuts {
    private fun shortcut(context: Context, station: Station, picture: Bitmap? = null) = ShortcutInfoCompat.Builder(context, "station-${station.id}")
        .setShortLabel(station.name.take(24))
        .setLongLabel(station.name)
        .setIcon(picture?.let(IconCompat::createWithAdaptiveBitmap) ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher))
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

    /**
     * Asks the home screen to place a shortcut that shows the station's own picture; the home screen shows its
     * own confirmation. The logo is fetched first, off the main thread, so the tap never waits for the network.
     */
    fun pin(context: Context, station: Station, fetch: (Context, Station) -> Bitmap? = ::fetchLogo) {
        val app = context.applicationContext
        thread(name = "shortcut-icon") {
            val icon = runCatching { stationIcon(station, fetch(app, station)) }.getOrNull()
            runCatching { ShortcutManagerCompat.requestPinShortcut(app, shortcut(app, station, icon), null) }
        }
    }
}

private const val ICON_PX = 432

/** Home screens cut an icon to their own shape and keep only the middle; this share of the side is always shown. */
private const val SAFE_SHARE = 0.60f

/** The first of the station's pictures that loads, or null: the monogram stands in then. */
private fun fetchLogo(context: Context, station: Station): Bitmap? = runBlocking {
    logoSources(station.logo, station.homepage).firstNotNullOfOrNull { address ->
        val request = ImageRequest.Builder(context).data(address).size(ICON_PX).allowHardware(false).build()
        (logoLoader(context).execute(request).drawable)?.toBitmap()
    }
}

/**
 * The picture of a station for the home screen, as large as the home screen's cut-out allows:
 * its logo on white, or its two letters on the colour the station has everywhere else in the app.
 */
internal fun stationIcon(station: Station, logo: Bitmap?): Bitmap {
    val icon = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(icon)
    val middle = ICON_PX / 2f
    if (logo != null && logo.width > 0 && logo.height > 0) {
        canvas.drawColor(Color.WHITE)
        val scale = ICON_PX * SAFE_SHARE / maxOf(logo.width, logo.height)
        val width = logo.width * scale
        val height = logo.height * scale
        val place = RectF(middle - width / 2, middle - height / 2, middle + width / 2, middle + height / 2)
        canvas.drawBitmap(logo, null, place, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    } else {
        val colours = shortcutTints.let { it[tint(station.name, it.size)] }
        canvas.drawColor(colours.container.toArgb())
        val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colours.content.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = ICON_PX * 0.30f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(monogram(station.name), middle, middle - (letters.ascent() + letters.descent()) / 2, letters)
    }
    return icon
}
