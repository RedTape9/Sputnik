package dev.sputnik.radio

import android.content.Context
import java.io.IOException

/** A few hundred stations are too large for preferences, so the start list lives in one private file. */
class LocalCatalog(context: Context) : CatalogCache {
    private val file = context.filesDir.resolve("catalog.json")

    override fun load(): List<Station> =
        try {
            StationStorage.decode(file.readText())
        } catch (_: IOException) {
            emptyList()
        }

    override fun save(stations: List<Station>) {
        try {
            file.writeText(StationStorage.encode(stations))
        } catch (_: IOException) {
            // The list is only a convenience copy; the next successful load writes it again.
        }
    }
}
