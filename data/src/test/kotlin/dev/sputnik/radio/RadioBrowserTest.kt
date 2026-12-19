package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Assert.assertNull
import org.junit.Test

class RadioBrowserTest {
    private val sample = """
        [
          {"stationuuid":"x","name":"  Radio 1 ","countrycode":"de","languagecodes":"de,en",
           "url_resolved":"https://radio.example/hq","url":"http://radio.example","codec":"mp3","bitrate":192},
          {"stationuuid":"y","name":"Radio 1","languagecodes":null,
           "url_resolved":"","url":"https://other.example/live","codec":"AAC","bitrate":0,"hls":1},
          {"stationuuid":"z","name":"No audio","url":"http://notsecure.example"},
          {"stationuuid":"w","name":"Broken","url":"https://"},
          {"stationuuid":"f","name":"","url":"https://example.org"},
          {"stationuuid":"x","name":"Duplicate","url":"https://radio.example/hq"}
        ]
    """.trimIndent()

    @Test fun resolvesHttpsStreamsAndPreservesRegionalStationsWithoutDuplicateIds() {
        val result = RadioBrowser { sample }.search("Radio")
        assertEquals(listOf("x", "y"), result.map { it.id })
        assertEquals("Radio 1", result.first().name)
        assertEquals("DE", result.first().country)
        assertEquals(Stream("https://radio.example/hq", "MP3", 192), result.first().streams.single())
        assertEquals(Stream("https://other.example/live", "AAC", null, hls = true), result.last().streams.single())
        assertEquals(listOf("x"), selectStations(result, Filters(languages = setOf("en"))).map { it.id })
    }

    @Test fun queryIsEncodedAsOneParameterAndFailedMirrorIsReplaced() {
        val requests = mutableListOf<String>()
        val result = RadioBrowser { url ->
            requests += url
            if (requests.size == 1) throw IOException("offline")
            sample
        }.search("Rock & Jazz")
        assertEquals(2, result.size)
        assertEquals(2, requests.size)
        assertNotEquals(java.net.URI(requests.first()).host, java.net.URI(requests.last()).host)
        assertTrue(requests.last().contains("name=Rock+%26+Jazz"))
    }

    @Test fun aSharedStationIsLookedUpByItsIdAndOnlyWellFormedIdsAreAsked() {
        val id = "9617a958-0601-11e8-ae97-52543be04c81"
        val asked = mutableListOf<String>()
        val row = """[{"stationuuid":"$id","name":"Jazz One","url_resolved":"https://a.example/live","homepage":"https://a.example/","codec":"MP3","bitrate":128}]"""
        val browser = RadioBrowser { url -> asked += url; row }
        val found = browser.byId(id)!!
        assertEquals("Jazz One", found.name)
        assertEquals("https://a.example/", found.homepage)
        assertTrue(asked.single().endsWith("/json/stations/byuuid/$id"))
        assertNull(browser.byId("../search?name=x"))
        assertEquals(1, asked.size)
        assertNull(RadioBrowser { "[]" }.byId(id))
    }

    @Test fun anInsecureHomepageIsNotKept() {
        val row = """[{"stationuuid":"9617a958-0601-11e8-ae97-52543be04c81","name":"A","url":"https://a.example/live","homepage":"http://a.example/"}]"""
        assertEquals("", RadioBrowser { row }.search("a").single().homepage)
    }

    @Test fun outageIsDifferentFromEmptySearch() {
        assertTrue(RadioBrowser { "[]" }.search("unknown").isEmpty())
        assertThrows(IOException::class.java) { RadioBrowser { "<html>" }.search("radio") }
    }

    @Test fun savedStationsKeepAllVariantsAfterRestartAndCorruptStorageIsRecoverable() {
        val station = Station("1", "Москва", "RU", "ru", listOf(
            Stream("https://example.org/a", "AAC", 96),
            Stream("https://example.org/b", "MP3", 256),
        ))
        assertEquals(listOf(station), StationStorage.decode(StationStorage.encode(listOf(station))))
        assertTrue(StationStorage.decode("invalid").isEmpty())
    }

    @Test fun providerFactsBecomeSearchableStationFieldsAndMissingOnesStayUnknown() {
        val json = """
            [{"stationuuid":"a","name":"Jazz","url":"https://jazz.example/live","codec":"AAC+","bitrate":64,
              "countrycode":"de","state":" Bayern ","tags":"Jazz, smooth jazz,,jazz","clickcount":42,
              "lastcheckoktime_iso8601":"2026-03-04T10:00:00Z"},
             {"stationuuid":"b","name":"Bare","url":"https://bare.example/live","clickcount":0,
              "lastcheckoktime_iso8601":"never"}]
        """.trimIndent()
        val (rich, bare) = RadioBrowser { json }.search("")
        assertEquals(listOf("jazz", "smooth jazz"), rich.tags)
        assertEquals("Bayern", rich.place)
        assertEquals(42, rich.popularity)
        assertEquals(1_772_618_400_000L, rich.checkedAt)
        assertEquals(Station("b", "Bare", "", "", bare.streams), bare)
        assertEquals(listOf("a"), selectStations(listOf(rich, bare), Filters(query = "bayern smooth")).map { it.id })
    }

    @Test fun favoritesSavedByAnEarlierVersionAreRestoredWithoutTheNewFields() {
        val old = """[{"id":"1","name":"Москва","country":"RU","language":"ru",
            "streams":[{"url":"https://example.org/a","codec":"AAC","kbps":96,"hls":false}]}]"""
        val station = StationStorage.decode(old).single()
        assertEquals(Station("1", "Москва", "RU", "ru", listOf(Stream("https://example.org/a", "AAC", 96))), station)
        assertEquals(listOf("1"), selectStations(listOf(station), Filters(query = "moskva")).map { it.id })
        val rich = station.copy(tags = listOf("news"), place = "Москва", popularity = 7, checkedAt = 5)
        assertEquals(listOf(rich), StationStorage.decode(StationStorage.encode(listOf(rich))))
    }

    @Test fun damagedEntriesAreDroppedWithoutLosingTheRest() {
        val text = """[{"id":"1","name":"Ok","streams":[{"url":"https://example.org/a"}]},
            {"id":"2","name":"No streams"}, null, {"id":"3","name":"Ftp","streams":[{"url":"ftp://example.org"}]}]"""
        assertEquals(listOf(Station("1", "Ok", "", "", listOf(Stream("https://example.org/a", "", null)))), StationStorage.decode(text))
    }

    @Test fun aListenerWhoAllowsPlainStreamsAlsoGetsStationsThatBroadcastOverHttp() {
        val requests = mutableListOf<String>()
        val result = RadioBrowser(plain = { true }) { url -> requests += url; sample }.search("Radio")
        assertEquals(listOf("x", "y", "z"), result.map { it.id })
        assertEquals("https://radio.example/hq", result.first().streams.single().url)
        assertEquals("http://notsecure.example", result.last().streams.single().url)
        assertFalse(requests.single().contains("is_https"))
    }

    @Test fun theSwitchForPlainStreamsIsReadAtEveryRequest() {
        var allowed = false
        val requests = mutableListOf<String>()
        val catalog = RadioBrowser(plain = { allowed }) { url -> requests += url; sample }
        assertEquals(listOf("x", "y"), catalog.popular("de").map { it.id })
        allowed = true
        assertEquals(listOf("x", "y", "z"), catalog.popular("de").map { it.id })
        assertEquals(listOf(true, false), requests.map { "is_https=true" in it })
    }

    @Test fun aSavedStationWithAPlainStreamSurvivesStorage() {
        val plain = Station("1", "Plain", "", "", listOf(Stream("http://example.org:8000/live", "MP3", 128)))
        assertEquals(listOf(plain), StationStorage.decode(StationStorage.encode(listOf(plain))))
    }

    @Test fun popularStationsOfACountryAreRequestedBySecureStreamAndClicks() {
        val requests = mutableListOf<String>()
        val catalog = RadioBrowser { url -> requests += url; sample }
        assertEquals(listOf("x", "y"), catalog.popular("de").map { it.id })
        val query = java.net.URI(requests.single()).query.split('&')
        assertTrue(query.containsAll(listOf("countrycode=DE", "order=clickcount", "reverse=true", "hidebroken=true", "is_https=true", "limit=300")))
        assertFalse(query.any { it.startsWith("name=") })
    }

    @Test fun worldwidePopularStationsOmitTheCountryAndSurviveAFailedMirror() {
        val requests = mutableListOf<String>()
        val catalog = RadioBrowser { url ->
            requests += url
            if (requests.size == 1) throw IOException("offline") else sample
        }
        assertEquals(2, catalog.popular(null).size)
        assertTrue(requests.none { "countrycode" in it })
        assertEquals(2, catalog.popular(" ").size)
        assertTrue(requests.none { "countrycode" in it })
    }

    @Test fun searchAsksOnlyForSecureStreamsSoThatTheResultLimitIsNotWasted() {
        val requests = mutableListOf<String>()
        RadioBrowser { url -> requests += url; "[]" }.search("jazz")
        assertTrue(requests.single().contains("is_https=true"))
    }

    @Test fun placeholderCodecFromTheDirectoryIsTreatedAsUnknown() {
        val json = """[{"stationuuid":"u","name":"Mystery","url":"https://m.example/live","codec":"UNKNOWN","bitrate":128}]"""
        assertEquals(Stream("https://m.example/live", "", 128), RadioBrowser { json }.search("").single().streams.single())
    }

    @Test fun stationLogoIsKeptOnlyWhenItLoadsOverASecureConnection() {
        val json = """[{"stationuuid":"a","name":"A","url":"https://a.example/live","favicon":" https://a.example/logo.png "},
            {"stationuuid":"b","name":"B","url":"https://b.example/live","favicon":"http://b.example/logo.png"},
            {"stationuuid":"c","name":"C","url":"https://c.example/live","favicon":"data:image/png;base64,AAAA"}]"""
        assertEquals(listOf("https://a.example/logo.png", "", ""), RadioBrowser { json }.search("").map { it.logo })
        val saved = StationStorage.decode(StationStorage.encode(RadioBrowser { json }.search("")))
        assertEquals("https://a.example/logo.png", saved.first().logo)
        val tampered = StationStorage.encode(saved).replace("https://a.example/logo.png", "file:///sdcard/secret.png")
        assertEquals("", StationStorage.decode(tampered).first().logo)
    }

    @Test fun listeningHistorySurvivesARestartWithItsSwitchAndDropsDamagedEntries() {
        val station = Station("1", "Москва", "RU", "ru", listOf(Stream("https://example.org/a", "AAC", 96)), logo = "https://example.org/l.png")
        val other = station.copy(id = "2", name = "Other")
        val history = ListeningHistory().record(station, 5).record(other, 9).recording(false)
        assertEquals(history, HistoryStorage.decode(HistoryStorage.encode(history)))
        assertEquals(ListeningHistory(), HistoryStorage.decode("{broken"))
        assertEquals(ListeningHistory(), HistoryStorage.decode("null"))
        val damaged = HistoryStorage.encode(history).replace("https://example.org/a", "ftp://example.org/a", false)
        assertTrue(HistoryStorage.decode(damaged).entries.isEmpty())
        assertFalse(HistoryStorage.decode(damaged).enabled)
    }

    @Test fun backupFileRoundTripsEverythingAndRefusesDamagedOrForeignFiles() {
        val station = Station("1", "Москва", "RU", "ru", listOf(Stream("https://example.org/a", "AAC", 96)), tags = listOf("news"))
        val backup = Backup(
            favorites = listOf(station), history = ListeningHistory().record(station, 7),
            profiles = Profiles(Profile(Mode.BEST, 320), Profile(Mode.ECONOMY, 96), wifiOnly = true, blockRoaming = true), dark = true,
        )
        assertEquals(backup, BackupStorage.decode(BackupStorage.encode(backup)))
        assertEquals(Backup(listOf(station)), BackupStorage.decode(BackupStorage.encode(Backup(listOf(station)))))
        assertNull(BackupStorage.decode("{broken"))
        assertNull(BackupStorage.decode("""{"some":"other file"}"""))
        assertNull(BackupStorage.decode("[]"))
    }
}
