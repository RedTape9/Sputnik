package dev.sputnik.radio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class SavedLogoTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stream = Stream("https://a.example/live", "MP3", 128)
    private val old = Station("9617a958-0601-11e8-ae97-52543be04c81", "Nashe", "RU", "ru", listOf(stream))
    private val current = old.copy(logo = "https://a.example/logo.png", homepage = "https://a.example/")
    private val own = Station("custom:https://my.example/live", "Mine", "", "", listOf(Stream("https://my.example/live", "MP3", 128)))
    private val other = Station("other", "Other", "DE", "de", listOf(Stream("https://o.example/live", "MP3", 128)))

    private fun model(lookup: StationLookup, popular: List<Station> = listOf(other)) = RadioModel(
        StationCatalog { emptyList() }, LocalFavorites(context), listOf(other), Dispatchers.Unconfined,
        popular = PopularStations { popular }, lookup = lookup,
    )

    @Test fun aFavoriteSavedLongAgoGetsItsLogoFromTheDirectoryAtTheNextStart() {
        LocalFavorites(context).save(listOf(old, own))
        val asked = mutableListOf<String>()
        val model = model(StationLookup { asked += it; current })
        assertEquals(listOf(current, own), model.state.value.saved)
        assertEquals(listOf(current, own), LocalFavorites(context).load())
        assertEquals(listOf(old.id), asked)
    }

    @Test fun favoritesInTheStartListAreNotAskedAgainAndAnOutageChangesNothing() {
        LocalFavorites(context).save(listOf(old))
        val listed = model(StationLookup { error("not needed") }, popular = listOf(current))
        assertEquals(listOf(current), listed.state.value.saved)
        LocalFavorites(context).save(listOf(old))
        val offline = model(StationLookup { throw java.io.IOException("offline") })
        assertEquals(listOf(old), offline.state.value.saved)
    }
}
