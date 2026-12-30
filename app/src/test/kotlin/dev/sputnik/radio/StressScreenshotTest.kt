package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the screens with the content real listeners bring: endless names, one-letter names, emoji,
 * right-to-left and East Asian scripts, large type on a small phone, failures and empty lists.
 * The pictures land in build/screenshots/stress for review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class StressScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun mp3(id: String, kbps: Int? = 128) = Stream("https://$id.example/live", "MP3", kbps)
    private val endless = Station(
        "1", "Радио Северо-Западного федерального округа — Круглосуточные новости, музыка и разговорные программы без рекламы",
        "RU", "ru,en,de,uk,be,kk", listOf(mp3("1", 320), Stream("http://1.example:8000/low", "AAC+", 48), Stream("https://1.example/hls.m3u8", "", null, hls = true)),
        tags = listOf("новости", "разговорное радио", "альтернативный рок", "электронная музыка", "классика"), place = "Санкт-Петербург и Ленинградская область",
        homepage = "https://www.severo-zapadnoe-radio.example/programmy/kruglosutochnye-novosti/pryamoj-efir/index.html", checkedAt = 1_766_000_000_000,
    )
    private val stations = listOf(
        endless,
        Station("2", "Я", "RU", "ru", listOf(mp3("2", null))),
        Station("3", "إذاعة القرآن الكريم من القاهرة", "EG", "ar", listOf(mp3("3", 64)), tags = listOf("قرآن")),
        Station("4", "🎧🔥 PARTY RADIO 🔥🎧 #1 HITS!!! 24/7", "US", "en", listOf(mp3("4", 9999))),
        Station("5", "中央人民广播电台 中国之声", "CN", "zh", listOf(mp3("5"))),
        Station("6", "Donaudampfschifffahrtsgesellschaftskapitänsradio", "AT", "de", listOf(mp3("6"))),
    )
    private val song = Track(
        "Государственный академический симфонический оркестр имени Е. Ф. Светланова",
        "Симфония № 5 ре минор, соч. 47: IV. Allegro non troppo (запись с концерта 1973 года)",
    )

    private fun shoot(
        name: String,
        playback: Playback = Playback(),
        language: String = "ru",
        fontScale: Float = 1.3f,
        dark: Boolean = true,
        catalog: StationCatalog = StationCatalog { emptyList() },
        home: List<Station> = stations,
        prepare: (RadioModel) -> Unit = {},
        act: (RadioModel) -> Unit = {},
    ) {
        RuntimeEnvironment.setQualifiers("+$language")
        RuntimeEnvironment.setFontScale(fontScale)
        val model = RadioModel(catalog, LocalFavorites(context), home, Dispatchers.Unconfined, appearance = LocalAppearance(context))
        model.setDark(dark)
        prepare(model)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}) }
        act(model)
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/stress/$name.png")
    }

    private fun on(station: Station, track: Track? = song) =
        Playback(stationId = station.id, title = station.name, station = station, stream = station.streams.first(), active = true, track = track, connection = Connection(true), canSkip = true)

    private fun open(vararg tags: String): (RadioModel) -> Unit = { tags.forEach { compose.onNodeWithTag(it).performScrollTo().performClick() } }
    private val player: (RadioModel) -> Unit = { compose.onNodeWithTag("expandPlayer").performClick() }

    @Test fun listOfExtremeNames() = shoot("list-ru", on(endless))
    @Test fun listOfExtremeNamesLightGermanHugeType() = shoot("list-de-huge", on(stations[5], null), language = "de", fontScale = 2f, dark = false)
    @Test fun favoritesOfExtremeNames() = shoot("favorites-ru", prepare = { m -> stations.forEach(m::toggleFavorite); m.showFavorites(true) })
    @Test fun noFavoritesYet() = shoot("favorites-empty-ru", prepare = { it.showFavorites(true) })
    @Test fun nothingFound() = shoot("search-empty-ru", prepare = { it.setQuery("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"); it.findOnline() })
    @Test fun searchFailed() = shoot(
        "search-failed-ru", catalog = StationCatalog { throw IOException("offline") },
        prepare = { it.setQuery("джаз"); it.findOnline() },
    )
    @Test fun nothingAtAll() = shoot("home-empty-ru", home = emptyList())
    @Test fun playerEndless() = shoot("player-endless-ru", on(endless), act = player)
    @Test fun playerEndlessHugeType() = shoot("player-endless-ru-huge", on(endless), fontScale = 2f, act = player)
    @Test fun playerRefusedPlainStream() = shoot(
        "player-plain-off-ru", on(endless, null).copy(active = false, failure = Failure.PLAIN_OFF), act = player,
    )
    @Test fun playerReconnecting() = shoot("player-reconnecting-de", on(stations[5], null).copy(buffering = true, retry = 3), language = "de", act = player)
    @Test fun playerCastingArabic() = shoot("player-cast-ar", on(stations[2], Track("فيروز", "زهرة المدائن")).copy(castDevice = "Телевизор в гостиной на втором этаже (TCL 55C745)"), act = player)
    @Test fun miniPlayerFailure() = shoot("mini-failure-ru", on(endless, null).copy(active = false, failure = Failure.CERTIFICATE))
    @Test fun stationCardEndless() = shoot("card-endless-ru", prepare = { it.toggleFavorite(endless) }, act = { it.showCard(endless) })
    @Test fun settingsMenu() = shoot("settings-ru", act = { compose.onNodeWithTag("settings").performClick() })
    @Test fun settingsMenuHuge() = shoot("settings-ru-huge", fontScale = 2f, act = { compose.onNodeWithTag("settings").performClick() })
    @Test fun securityDialog() = shoot("security-ru", fontScale = 1.5f, act = { compose.onNodeWithTag("settings").performClick(); open("security")(it) })
    @Test fun addStationRejected() = shoot("add-ru", act = {
        compose.onNodeWithTag("placeLibrary").performClick(); compose.onNodeWithTag("addStation").performClick()
        it.addStation("ftp://example.org/" + "a".repeat(80))
    })
    @Test fun songsHeard() = shoot(
        "tracks-ru", on(endless).copy(history = TrackHistory().let { h -> (1..6).fold(h) { acc, i -> acc.record(song.copy(title = "${song.title} — часть $i"), endless, i * 1000L) } }),
        act = { player(it); open("playerMore")(it); open("tracks")(it) },
    )
    @Test fun filters() = shoot("filters-ru", act = { compose.onNodeWithTag("placeSearch").performClick(); compose.onNodeWithTag("filters").performClick() })
}
