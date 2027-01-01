package dev.sputnik.radio

/**
 * What a show is about, as Apple's catalog sorts it by [id]. The broad ones come first, the most asked for in front;
 * those with a [parent] narrow it down. Only branches that many listeners look for are offered, not all hundred.
 */
enum class Genre(val id: Int, val parent: Genre? = null) {
    NEWS(1489),
    HISTORY(1487),
    SCIENCE(1533),
    TRUE_CRIME(1488),
    COMEDY(1303),
    SOCIETY(1324),
    TECHNOLOGY(1318),
    BUSINESS(1321),
    HEALTH(1512),
    EDUCATION(1304),
    SPORTS(1545),
    KIDS(1305),
    FICTION(1483),
    MUSIC(1310),
    FILM(1309),
    ARTS(1301),
    LEISURE(1502),
    RELIGION(1314),
    GOVERNMENT(1511),
    POLITICS(1527, NEWS),
    DAILY_NEWS(1526, NEWS),
    BUSINESS_NEWS(1490, NEWS),
    TECH_NEWS(1528, NEWS),
    ASTRONOMY(1538, SCIENCE),
    PHYSICS(1542, SCIENCE),
    BIOLOGY(1541, SCIENCE),
    SOCIAL_SCIENCE(1535, SCIENCE),
    STAND_UP(1497, COMEDY),
    COMEDY_TALK(1496, COMEDY),
    DOCUMENTARY(1543, SOCIETY),
    TRAVEL(1320, SOCIETY),
    RELATIONSHIPS(1544, SOCIETY),
    PHILOSOPHY(1443, SOCIETY),
    START_UPS(1493, BUSINESS),
    INVESTING(1412, BUSINESS),
    CAREERS(1410, BUSINESS),
    MARKETING(1492, BUSINESS),
    MIND(1517, HEALTH),
    FITNESS(1514, HEALTH),
    NUTRITION(1515, HEALTH),
    MEDICINE(1518, HEALTH),
    LANGUAGES(1498, EDUCATION),
    SELF_IMPROVEMENT(1500, EDUCATION),
    HOW_TO(1499, EDUCATION),
    SOCCER(1546, SPORTS),
    HOCKEY(1550, SPORTS),
    BASKETBALL(1548, SPORTS),
    RUNNING(1551, SPORTS),
    KIDS_STORIES(1520, KIDS),
    KIDS_LEARNING(1519, KIDS),
    PARENTING(1521, KIDS),
    DRAMA(1484, FICTION),
    SCI_FI(1485, FICTION),
    MUSIC_HISTORY(1524, MUSIC),
    MUSIC_TALK(1525, MUSIC),
    FILM_REVIEWS(1563, FILM),
    SERIES(1561, FILM),
    FILM_HISTORY(1564, FILM),
    BOOKS(1482, ARTS),
    FOOD(1306, ARTS),
    DESIGN(1402, ARTS),
    FASHION(1459, ARTS),
    VIDEO_GAMES(1509, LEISURE),
    CARS(1503, LEISURE),
    HOME_GARDEN(1508, LEISURE),
    HOBBIES(1505, LEISURE),
    CHRISTIANITY(1439, RELIGION),
    ISLAM(1440, RELIGION),
    JUDAISM(1441, RELIGION),
    BUDDHISM(1438, RELIGION),
    SPIRITUALITY(1444, RELIGION),
    ;

    val branches: List<Genre> get() = entries.filter { it.parent == this }

    companion object {
        val broad: List<Genre> = entries.filter { it.parent == null }
    }
}

/** The languages a listener can ask for, each with the country whose catalog knows most shows in it. */
enum class ShowLanguage(val code: String, private val home: String) {
    RU("ru", "RU"), DE("de", "DE"), EN("en", "US"), UK("uk", "UA"), ES("es", "ES"), FR("fr", "FR"), IT("it", "IT"), PL("pl", "PL"), PT("pt", "BR"), TR("tr", "TR"),
    ;

    /** At home in one of the language's own countries, the listener keeps that country's catalog. */
    fun country(own: String): String = if (own.uppercase() in others || own.uppercase() == home) own else home

    private val others: Set<String> get() = when (this) {
        DE -> setOf("AT", "CH", "LI", "LU")
        EN -> setOf("GB", "IE", "CA", "AU", "NZ")
        ES -> setOf("MX", "AR", "CO", "CL", "PE")
        FR -> setOf("BE", "CA", "CH")
        PT -> setOf("PT")
        RU -> setOf("BY", "KZ")
        else -> emptySet()
    }
}

private val TELLING: Map<ShowLanguage, Set<String>> = mapOf(
    ShowLanguage.DE to "der die das und ist nicht mit für auf ein eine wir ich den von im sich auch zu euch über",
    ShowLanguage.EN to "the and of to is in for with you your on from this that we our about are",
    ShowLanguage.ES to "el los las y es en para una con por del que",
    ShowLanguage.FR to "le les des et est dans pour une avec sur du au",
    ShowLanguage.IT to "il di che e per un con della sono gli nel",
    ShowLanguage.PL to "i w na z się jest nie to o że dla jak do",
    ShowLanguage.PT to "o os as e em para uma com por do da que não",
    ShowLanguage.TR to "ve bir bu için ile da de çok daha olarak",
).mapValues { (_, words) -> words.split(" ").toSet() }
private val WORDS = Regex("""\p{L}+""")
private val UKRAINIAN = Regex("[іїєґ]")

/** What a show's words are written in: a known language, clearly another one, or not to be told from so few words. */
sealed interface Written {
    data class In(val language: ShowLanguage) : Written
    data object Foreign : Written
    data object Unclear : Written
}

fun writtenIn(text: String): Written {
    val lower = text.lowercase()
    val letters = lower.count(Char::isLetter)
    val cyrillic = lower.count { it in 'а'..'я' || it in "ёіїєґ" }
    val latin = lower.count { it in 'a'..'z' || it in 'à'..'ž' }
    if (cyrillic * 3 > letters) return Written.In(if (UKRAINIAN.containsMatchIn(lower)) ShowLanguage.UK else ShowLanguage.RU)
    // Many shows name themselves in their own script and add an English line; the script tells more than that line.
    if ((letters - cyrillic - latin) * 5 > letters) return Written.Foreign
    val words = WORDS.findAll(lower).map { it.value }.toList()
    val hits = TELLING.mapValues { (_, telling) -> words.count { it in telling } }.entries.sortedByDescending { it.value }
    return if (hits[0].value >= 2 && hits[0].value > hits[1].value) Written.In(hits[0].key) else Written.Unclear
}

/** Catalogs are kept by country, so other languages turn up too. What cannot be told stays: better one too many than one lost. */
fun List<Podcast>.spokenIn(language: ShowLanguage?): List<Podcast> =
    if (language == null) this else filter { show -> writtenIn("${show.title} ${show.author} ${show.about}").let { it == Written.In(language) || it == Written.Unclear } }

/** The broad genres among [shows], the most frequent first, each with the number of its shows. */
fun genresOf(shows: List<Podcast>): List<Pair<Genre, Int>> =
    Genre.broad.map { genre -> genre to shows.count { it.isAbout(genre) } }.filter { it.second > 0 }.sortedByDescending { it.second }

fun Podcast.isAbout(genre: Genre): Boolean = genre.id in genres || genre.branches.any { it.id in genres }
