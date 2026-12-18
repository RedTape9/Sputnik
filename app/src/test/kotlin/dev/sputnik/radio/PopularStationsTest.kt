package dev.sputnik.radio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PopularStationsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://example.org/$id", "MP3", 128)))
    private val builtIn = listOf(station("built-in"))
    private val local = listOf(station("local"), station("both"))
    private val world = listOf(station("both"), station("world"))
    private val online = PopularStations { country -> if (country == "DE") local else world }

    private fun model(
        popular: PopularStations = online,
        cache: CatalogCache = LocalCatalog(context),
        search: StationCatalog = StationCatalog { listOf(station("found")) },
    ) = RadioModel(
        search, LocalFavorites(context), builtIn, Dispatchers.Unconfined,
        popular = popular, cache = cache, country = "DE",
    )

    private fun ids(model: RadioModel) = model.state.value.visible.map { it.id }

    @Test fun startListShowsTheCountryFirstThenTheWorldWithoutDuplicates() {
        assertEquals(listOf("local", "both", "world"), ids(model()))
    }

    @Test fun loadedStationsAreKeptForTheNextStartWithoutANetwork() {
        model()
        val offline = model(popular = { throw IOException("offline") })
        assertEquals(listOf("local", "both", "world"), ids(offline))
        assertFalse(offline.state.value.failed)
    }

    @Test fun firstStartWithoutANetworkFallsBackToTheBuiltInStations() {
        assertEquals(listOf("built-in"), ids(model(popular = { throw IOException("offline") })))
    }

    @Test fun oneFailingListDoesNotDiscardTheOther() {
        val half = PopularStations { country -> if (country == null) throw IOException("slow") else local }
        assertEquals(listOf("local", "both"), ids(model(popular = half)))
    }

    @Test fun anEmptyAnswerNeverReplacesAFilledList() {
        model()
        assertEquals(listOf("local", "both", "world"), ids(model(popular = { emptyList() })))
    }

    @Test fun clearingASearchReturnsToThePopularStations() {
        val model = model()
        model.setQuery("found")
        model.findOnline()
        assertEquals(listOf("found"), ids(model))
        model.setQuery("")
        assertEquals(listOf("local", "both", "world"), ids(model))
    }

    @Test fun damagedCacheFileIsIgnored() {
        val cache = LocalCatalog(context)
        cache.save(local)
        assertEquals(local, LocalCatalog(context).load())
        context.filesDir.resolve("catalog.json").writeText("{broken")
        assertTrue(LocalCatalog(context).load().isEmpty())
    }
}
