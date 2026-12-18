package dev.sputnik.radio

/** Direct HTTPS streams available without a directory lookup. */
val featuredStations = listOf(
    Station("rp", "Radio Paradise", "US", "en", listOf(
        Stream("https://stream.radioparadise.com/mp3-192", "MP3", 192),
        Stream("https://stream.radioparadise.com/aac-320", "AAC", 320),
        Stream("https://stream.radioparadise.com/flac", "FLAC", null),
    )),
    Station("flux", "FluxFM", "DE", "de", listOf(
        Stream("https://streams.fluxfm.de/FluxFM/mp3-320/streams.fluxfm.de/", "MP3", 320),
    )),
    Station("nashe", "Наше Радио", "RU", "ru", listOf(
        Stream("https://nashe1.hostingradio.ru/nashe-128.mp3", "MP3", 128),
    )),
    Station("groove", "SomaFM · Groove Salad", "US", "en", listOf(
        Stream("https://ice1.somafm.com/groovesalad-128-mp3", "MP3", 128),
        Stream("https://ice1.somafm.com/groovesalad-64-aac", "AAC", 64),
    )),
    Station("dlf", "Deutschlandfunk", "DE", "de", listOf(
        Stream("https://st01.sslstream.dlf.de/dlf/01/128/mp3/stream.mp3", "MP3", 128),
    )),
    Station("fip", "FIP", "FR", "fr", listOf(
        Stream("https://icecast.radiofrance.fr/fip-midfi.mp3", "MP3", null),
    )),
    Station("drone", "SomaFM · Drone Zone", "US", "en", listOf(
        Stream("https://ice1.somafm.com/dronezone-128-mp3", "MP3", 128),
    )),
)
