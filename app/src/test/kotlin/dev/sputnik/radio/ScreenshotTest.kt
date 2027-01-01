package dev.sputnik.radio

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the main screens to build/screenshots so that their look can be reviewed without a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun station(id: String, name: String, tag: String, clicks: Int?, vararg streams: Stream) =
        Station(id, name, "DE", "de", streams.toList(), tags = listOf(tag), popularity = clicks)
    private fun mp3(id: String, kbps: Int? = 128) = Stream("https://$id.example/live", "MP3", kbps)
    private val antenne = station("4", "ANTENNE BAYERN", "pop", 50, mp3("4"), Stream("https://4.example/aac", "AAC+", 64))
    private val stations = listOf(
        station("1", "SWR3", "pop", 900, mp3("1")),
        station("2", "1LIVE", "pop", 800, mp3("2")),
        station("3", "Deutschlandfunk", "info", 700, mp3("3", 192)),
        antenne,
        station("5", "Bayern 3", "pop", null, mp3("5")),
        station("6", "ROCK ANTENNE Heavy Metal und Classic Rock nonstop", "rock", null, mp3("6")),
        station("7", "Radio Paradise", "eclectic", null, mp3("7", 320)),
    )
    private val playing = Playback(
        stationId = "4", title = "ANTENNE BAYERN", station = antenne, stream = antenne.streams.first(), active = true,
        track = Track("Miles Davis Quintet", "So What (Live at the Plugged Nickel, Chicago 1965)"),
        connection = Connection(true), canSkip = true,
        listened = ListeningHistory().record(stations[0], 1).record(antenne, 2),
    )

    private fun shoot(
        name: String,
        language: String,
        dark: Boolean,
        playback: Playback = playing,
        screen: String = "",
        fontScale: Float = 1f,
        prepare: (RadioModel) -> Unit = {},
        act: () -> Unit = {},
    ) {
        RuntimeEnvironment.setQualifiers("+$language$screen")
        RuntimeEnvironment.setFontScale(fontScale)
        val model = RadioModel(
            StationCatalog { emptyList() }, LocalFavorites(context), stations, Dispatchers.Unconfined,
            appearance = LocalAppearance(context),
        )
        model.setDark(dark)
        model.toggleFavorite(antenne)
        prepare(model)
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}) }
        act()
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/$name.png")
    }

    @Test fun homeDarkGerman() = shoot("home-dark-de", "de", true)
    @Test fun homeLightGerman() = shoot("home-light-de", "de", false)
    @Test fun homeDarkRussian() = shoot("home-dark-ru", "ru", true)
    @Test fun idleLightEnglish() = shoot("home-idle-light-en", "en", false, Playback())
    @Test fun playerDarkGerman() = shoot("player-dark-de", "de", true) { compose.onNodeWithTag("expandPlayer").performClick() }
    @Test fun playerLightRussian() = shoot("player-light-ru", "ru", false) { compose.onNodeWithTag("expandPlayer").performClick() }
    @Test fun narrowPhoneGerman() = shoot("home-narrow-dark-de", "de", true, screen = "-w320dp-h640dp")
    @Test fun doubleFontSizeGerman() = shoot("home-large-font-light-de", "de", false, fontScale = 2f)
    @Test fun doubleFontSizePlayer() = shoot("player-large-font-dark-de", "de", true, fontScale = 2f) {
        compose.onNodeWithTag("expandPlayer").performClick()
    }
    private fun menu(entry: String, then: () -> Unit = {}): () -> Unit = {
        compose.onNodeWithTag("settings").performClick()
        compose.onNodeWithTag(entry).performScrollTo().performClick()
        then()
    }

    private fun twoAlarms() {
        val weekdays = java.time.DayOfWeek.entries.take(5).toSet()
        LocalAlarms(context).alarms = Alarms()
            .save(Alarm(hour = 6, minute = 45, days = weekdays, station = antenne, stopAfterMinutes = 60))
            .save(Alarm(hour = 9, minute = 30, enabled = false))
    }

    @Test fun alarmsGerman() {
        twoAlarms()
        shoot("alarms-dark-de", "de", true, act = menu("alarms"))
    }

    @Test fun alarmEditorRussian() {
        twoAlarms()
        shoot("alarm-editor-light-ru", "ru", false, act = menu("alarms") { compose.onNodeWithTag("alarm-1").performClick() })
    }

    @Test fun alarmEditorLargeFontNarrow() {
        twoAlarms()
        shoot("alarm-editor-large-font-narrow-de", "de", true, screen = "-w320dp-h640dp", fontScale = 2f, act = menu("alarms") { compose.onNodeWithTag("addAlarm").performScrollTo().performClick() })
    }

    @Test fun listeningTimeGerman() {
        val today = java.time.LocalDate.now().toEpochDay()
        // One entry only: with the search field the history dialog never comes to rest in this test environment.
        val heard = ListeningHistory().record(antenne, 2).heard(stations[0], today, 95 * 60_000L).heard(antenne, today - 1, 40 * 60_000L)
        shoot("history-stats-dark-de", "de", true, playing.copy(listened = heard), act = menu("history"))
    }

    @Test fun bufferProfilesGerman() = shoot("network-buffer-light-de", "de", false, act = menu("network") { compose.onNodeWithTag("buffer-Unstable").performScrollTo() })

    @Test fun favoriteCollectionsGerman() = shoot("favorites-collections-dark-de", "de", true, prepare = { model ->
        model.toggleFavorite(stations[0])
        model.toggleFavorite(stations[1])
        model.createFolder("Morgens")
        model.createFolder("Jazz am Abend")
        model.toggleInFolder(1, antenne.id)
        model.pin(stations[1].id)
        model.showFavorites(true)
        model.showFolder(1)
        model.showFolder(null)
    }, act = { compose.onNodeWithTag("folder-1").performClick() })

    @Test fun stationCardGerman() = shoot("station-card-light-de", "de", false, prepare = { model ->
        model.showCard(antenne.copy(tags = listOf("pop", "hits", "bayern"), place = "Bayern", checkedAt = 1_766_000_000_000, homepage = "https://www.antenne.de/"))
    })

    @Test fun phoneLandscapeGerman() = shoot("home-landscape-dark-de", "de", true, screen = "-w891dp-h411dp-land")
    @Test fun tabletLandscapeGerman() = shoot("home-tablet-light-de", "de", false, screen = "-w1280dp-h800dp-land")
    @Test fun tabletPortraitGerman() = shoot("home-tablet-portrait-dark-de", "de", true, screen = "-w800dp-h1280dp-port")
    @Test fun playerLandscapeGerman() = shoot("player-landscape-dark-de", "de", true, screen = "-w891dp-h411dp-land") {
        compose.onNodeWithTag("expandPlayer").performClick()
    }

    @Test fun tilesBlackGerman() = shoot("home-tiles-black-de", "de", true, prepare = { model ->
        model.setView(ViewOptions(grid = true, black = true, picksFirst = true))
    })
    @Test fun compactRowsGerman() = shoot("home-compact-light-de", "de", false, prepare = { model ->
        model.setView(ViewOptions(compact = true, streamDetails = false))
    })

    @Test fun controlsRussianLargeType() = shoot("home-controls-ru-large-type", "ru", true, screen = "-w360dp-h780dp", fontScale = 1.3f)

    @Test fun settingsMenuGerman() = shoot("settings-dark-de", "de", true) { compose.onNodeWithTag("settings").performClick() }

    private val daily = Podcast("11", "Was jetzt? Der Nachrichtenpodcast am Morgen", "ZEIT ONLINE", "https://feeds.example/daily")
    private val science = Podcast("12", "Sternengeschichten", "Florian Freistetter", "https://feeds.example/science")
    private fun episode(n: Int) = Episode(
        "e$n", "Folge $n: Warum die Nacht dunkel ist und was das mit dem Urknall zu tun hat", "https://cdn.example/$n.mp3",
        publishedAt = 1_766_000_000_000 - n * 86_400_000L, durationMs = (20 + n) * 60_000L,
        summary = "Eine einfache Frage mit einer überraschend tiefen Antwort: Olbers' Paradoxon und das Alter des Universums.",
    )
    private val shows = object : PodcastCatalog {
        override fun transcript(episode: Episode) = Transcript(
            listOf(
                TranscriptLine(0, "Willkommen zu einer neuen Folge. Heute schauen wir in den Nachthimmel.", "Anna"),
                TranscriptLine(9_000, "Und fragen uns, warum er eigentlich dunkel ist.", "Ben"),
                TranscriptLine(18_000, "Das klingt nach einer Kinderfrage, aber Astronomen haben lange darüber gestritten.", "Anna"),
                TranscriptLine(29_000, "Wenn das Weltall unendlich groß und voller Sterne wäre, müsste der Himmel überall hell sein.", "Anna"),
                TranscriptLine(41_000, "Genau. Dieses Rätsel hat sogar einen Namen: das Olberssche Paradoxon.", "Ben"),
            ),
        )
        override fun search(term: String, country: String) = listOf(science)
        override fun top(country: String) = listOf(daily, science, daily.copy(id = "13", title = "Lage der Nation"), science.copy(id = "14", title = "Geschichten aus der Geschichte"))
        override fun episodes(podcast: Podcast) = (1..6).map(::episode)
    }
    private val library = PodcastLibrary().follow(science, 1_766_000_000_000 - 3 * 86_400_000L).follow(daily, 0)
        .heard(science, episode(2), 9 * 60_000L, 22 * 60_000L, 5)

    private fun podcastShot(name: String, language: String, dark: Boolean, playback: Playback, act: () -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language")
        podcastLoading = Dispatchers.Unconfined
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), stations, Dispatchers.Unconfined, appearance = LocalAppearance(context))
        model.setDark(dark)
        val onDevice = object : EpisodeFiles {
            override fun state(podcast: Podcast, episode: Episode) = when (episode.id) { "e1" -> Saved.YES; "e3" -> Saved.LOADING; else -> Saved.NO }
            override fun save(podcast: Podcast, episode: Episode) = true
            override fun remove(podcast: Podcast, episode: Episode) = Unit
            override fun local(podcast: Podcast, episode: Episode): String? = null
            override fun kept() = listOf(Started(science, episode(1)))
            override fun bytes(podcast: Podcast, episode: Episode) = 48_000_000L
        }
        compose.setContent { RadioScreen(model, playback, { _, _ -> }, {}, {}, {}, podcasts = shows, episodeFiles = onDevice) }
        act()
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/$name.png")
        podcastLoading = Dispatchers.IO
    }

    @Test fun podcastsOnTheStartScreen() = podcastShot("podcasts-home-dark-de", "de", true, Playback(podcasts = library)) {}
    @Test fun podcastChart() = podcastShot("podcasts-browse-dark-de", "de", true, Playback(podcasts = library)) {
        compose.onNodeWithTag("startPodcasts").performClick()
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen"))
        compose.onNodeWithTag("podcastsOpen").performClick()
    }
    @Test fun podcastShow() = podcastShot("podcasts-show-light-ru", "ru", false, Playback(podcasts = library)) {
        compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("followed-12"))
        compose.onNodeWithTag("followed-12").performClick()
    }
    @Test fun episodeInThePlayer() {
        val carried = episode(2).asStation(science)
        val on = Playback(
            stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true, podcasts = library,
            episode = EpisodeOnAir(science, episode(2), 9 * 60_000L, 22 * 60_000L, 1.2f), connection = Connection(true),
        )
        podcastShot("podcasts-player-dark-de", "de", true, on) { compose.onNodeWithTag("expandPlayer").performClick() }
    }

    private val written get() = episode(2).copy(transcripts = listOf(TranscriptSource("https://science.example/2.vtt", "text/vtt")))

    @Test fun episodeThatOffersItsText() {
        val carried = written.asStation(science)
        val on = Playback(
            stationId = carried.id, title = carried.name, station = carried, stream = carried.streams.first(), active = true, podcasts = library,
            episode = EpisodeOnAir(science, written, 22_000L, 22 * 60_000L, 1f), connection = Connection(true),
        )
        podcastShot("transcript-player-light-ru", "ru", false, on) { compose.onNodeWithTag("expandPlayer").performClick() }
    }

    /** The page alone: with the player's window below it, the picture would show the player. */
    @Test fun theTextFollowingTheVoice() {
        RuntimeEnvironment.setQualifiers("+de")
        podcastLoading = Dispatchers.Unconfined
        compose.setContent { SputnikTheme(false) { TranscriptScreen(EpisodeOnAir(science, written, 22_000L, 22 * 60_000L, 1f), shows::transcript, {}) {} } }
        compose.onNodeWithTag("transcriptQuery").performTextInput("himmel")
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/transcript-light-de.png")
        podcastLoading = Dispatchers.IO
    }

    private val warned = WarningState(
        District("02000", "Hamburg"),
        listOf(
            OfficialWarning("a", mapOf("de" to "Amtliche UNWETTERWARNUNG vor ORKANBÖEN"), Severity.SEVERE, "DWD", expiresAt = 1_798_150_000_000L),
            OfficialWarning("b", mapOf("de" to "Vorwarnung Hochwassergefahr"), Severity.UNKNOWN, "LHP"),
        ),
        1_798_120_000_000L,
    )

    @Test fun aWarningOnTheStartPage() {
        RuntimeEnvironment.setQualifiers("+de")
        val model = RadioModel(StationCatalog { emptyList() }, LocalFavorites(context), stations, Dispatchers.Unconfined, appearance = LocalAppearance(context))
        model.setDark(false)
        compose.setContent { RadioScreen(model, Playback(), { _, _ -> }, {}, {}, {}, warnings = warned) }
        compose.onRoot().captureRoboImage("build/screenshots/warning-home-light-de.png")
    }

    @Test fun theWarningsOfADistrict() {
        RuntimeEnvironment.setQualifiers("+de")
        compose.setContent { SputnikTheme(false) { WarningScreen(warned, emptyList(), {}, { _, _ -> WarningText("", "") }) {} } }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/warning-list-light-de.png")
    }

    @Test fun theCaptionsSwitch() {
        RuntimeEnvironment.setQualifiers("+de")
        compose.setContent { SputnikTheme(false) { CaptionsDialog(true, {}) {} } }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/captions-light-de.png")
    }

    private class Showing(shown: LiveText) : LiveCaptions by NoLiveCaptions {
        override val state = kotlinx.coroutines.flow.MutableStateFlow(shown)
        override val languages = setOf(Spoken.RU, Spoken.EN, Spoken.DE)
        override fun missing(spoken: Spoken) = 250_328_358L
    }

    @Test fun captionsWrittenByThePhone() {
        RuntimeEnvironment.setQualifiers("+de-w400dp-h860dp")
        val said = listOf(TranscriptLine(null, "Guten Abend. Es ist zwanzig Uhr, hier sind die Nachrichten."), TranscriptLine(null, "Im Norden bleibt es windig, im Süden fällt in der Nacht der erste Schnee bis in die Täler."), TranscriptLine(null, "Auf den Straßen ist deshalb Vorsicht geboten."))
        val live = Showing(LiveText(LiveStep.LISTENING, Spoken.DE, said, slow = true))
        compose.setContent { SputnikTheme(true) { PlayerScreen(Playback(stationId = stations[0].id, title = stations[0].name, active = true, station = stations[0]), {}, {}, {}, true, {}, object : Recognizer { override val available = false; override fun start() = Unit }, live = live) {} } }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/live-dark-de.png")
    }

    @Test fun theChoiceOfCaptions() {
        RuntimeEnvironment.setQualifiers("+de-w400dp-h860dp")
        compose.setContent { SputnikTheme(false) { CaptionsDialog(true, {}, Showing(LiveText()), Spoken.DE) {} } }
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/live-choice-light-de.png")
    }

    private val chartShows = listOf("Wissen am Abend", "Stadt und Land", "Tatortkeller", "Kochtopf", "Nachspielzeit", "Zweite Stimme", "Fernzug", "Pusteblume", "Jazz Hafen", "Kleine Pause", "Lange Leitung", "Morgenrot")
        .mapIndexed { n, title -> Podcast("p$n", title, "Studio ${n + 1}", "https://feeds.example/$n", about = "Forscherinnen und Forscher erzählen, was sie nachts wach hält. Jeden Dienstag eine Frage, eine halbe Stunde, keine Formeln.") }

    private fun page(name: String, dark: Boolean = true, active: Boolean = true, act: () -> Unit) {
        RuntimeEnvironment.setQualifiers("+de-w411dp-h891dp" + if (dark) "-night" else "-notnight")
        podcastLoading = Dispatchers.Unconfined
        hourOfDay = { 9 }
        val now = System.currentTimeMillis()
        val followed = chartShows.take(7).fold(PodcastLibrary()) { all, show -> all.follow(show, now - 3 * 86_400_000L) }
        val newest = chartShows.take(7).foldIndexed(Newest()) { n, all, show -> all.with(show, (0..n % 3).map { Episode("$n-$it", "Folge ${12 - it}: Können Bäume schlafen?", "https://a.example/$n-$it.mp3", now - (n + 4 * it) * 43_200_000L, 1_500_000) }, now) }
        val model = RadioModel(StationCatalog { stations }, LocalFavorites(context), stations, Dispatchers.Unconfined, appearance = LocalAppearance(context), country = "DE")
        stations.take(5).forEach(model::toggleFavorite)
        val pages = object : StationPages {
            override var asking = true
            override fun known(station: Station): StationPage? = null
            override fun page(station: Station) = StationPage("Jazz, Soul und Blues rund um die Uhr, abends live aus den Clubs am Wasser.")
        }
        val catalog = object : PodcastCatalog {
            override fun search(term: String, country: String) = chartShows
            override fun top(country: String) = chartShows
            override fun episodes(podcast: Podcast) = newest.episodes.map { it.episode }.take(6)
        }
        compose.setContent {
            RadioScreen(
                model, playing.copy(active = active, podcasts = followed, track = Track("Miles Davis Quintet", "So What (Live at the Plugged Nickel)")), { _, _ -> }, {}, {}, {}, podcasts = catalog, pages = pages,
                newestEpisodes = object : NewestEpisodes { override val state = kotlinx.coroutines.flow.MutableStateFlow(newest); override fun refresh(library: PodcastLibrary, wifi: Boolean) = Unit },
            )
        }
        act()
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screenshots/$name.png")
        podcastLoading = Dispatchers.IO
        hourOfDay = { java.time.LocalTime.now().hour }
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performClick()
    @Test fun pageStart() = page("page-start") {}
    @Test fun pageStartLight() = page("page-start-light", dark = false) {}
    @Test fun pageRadio() = page("page-radio") { tap("startRadio") }
    @Test fun pagePodcasts() = page("page-podcasts") { tap("startPodcasts") }
    @Test fun pageGenre() = page("page-genre") { tap("startPodcasts"); compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("showLanguage")); compose.onNodeWithTag("genre-SCIENCE").performScrollTo().performClick() }
    @Test fun pageGenres() = page("page-genres") { tap("startPodcasts"); compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen")); tap("podcastsOpen") }
    @Test fun pageFound() = page("page-found", dark = false) { tap("startPodcasts"); compose.onNodeWithTag("stations").performScrollToNode(hasTestTag("podcastsOpen")); tap("podcastsOpen"); compose.onNodeWithTag("podcastQuery").performTextInput("wissen"); tap("podcastSearch") }
    @Test fun pageSearch() = page("page-search") { tap("placeSearch") }
    @Test fun pageResults() = page("page-results") { tap("placeSearch"); compose.onNodeWithTag("query").performTextInput("jazz"); compose.onNodeWithTag("query").performImeAction() }
    @Test fun pageLibrary() = page("page-library") { tap("placeLibrary") }
    @Test fun pageShows() = page("page-shows") { tap("placeLibrary"); tap("libraryPodcasts") }
    @Test fun pagePlayer() = page("page-player") { tap("expandPlayer") }
    @Test fun pagePaused() = page("page-paused", active = false) { tap("expandPlayer") }
    @Test fun pageMore() = page("page-more") { tap("expandPlayer"); compose.onNodeWithTag("playerMore").performScrollTo().performClick(); compose.waitForIdle(); compose.onNodeWithTag("moreSheet").captureRoboImage("build/screenshots/page-sheet.png") }
    @Test fun pageSettings() = page("page-settings") { tap("settings") }
    @Test fun pageShow() = page("page-show") { tap("startPodcasts"); tap("stage-0") }
}
