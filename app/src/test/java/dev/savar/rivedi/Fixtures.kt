package dev.savar.rivedi

import java.time.LocalDate

/** Sample journal for tests and screenshots. */
object Fixtures {
    private fun day(daysAgo: Long) = LocalDate.now().minusDays(daysAgo).toEpochDay()

    val interstellar = Title("wd:Q13417189", Kind.MOVIE, "Interstellar", 2014, qid = "Q13417189", credit = "Christopher Nolan", runtime = 169,
        cast = listOf("Matthew McConaughey", "Anne Hathaway", "Jessica Chastain", "Bill Irwin"), released = "2014-11-07",
        scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")), trailer = "zSWdZVtXT7E", imdb = "tt0816692",
        detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V,
        genres = listOf("Adventure", "Drama", "Science Fiction"),
        overview = "Interstellar is a 2014 epic science fiction film directed by Christopher Nolan. It stars Matthew McConaughey, Anne Hathaway and Jessica Chastain. Set in a dystopian future where Earth is suffering from catastrophic blight and famine, the film follows a group of astronauts who travel through a wormhole near Saturn in search of a new home for mankind. Cooper eventually sacrifices himself in the black hole.")
    val dunkirk = Title("wd:Q24053263", Kind.MOVIE, "Dunkirk", 2017, qid = "Q24053263", credit = "Christopher Nolan", runtime = 107)
    val sinners = Title("wd:Q116767453", Kind.MOVIE, "Sinners", 2025, qid = "Q116767453", credit = "Ryan Coogler", runtime = 138)
    val arcane = Title("wd:Q65047353", Kind.TV, "Arcane", 2021, qid = "Q65047353", credit = "Christian Linke, Alex Yee", seasons = 2)
    val shutter = Title("wd:Q210364", Kind.MOVIE, "Shutter Island", 2010, qid = "Q210364", credit = "Martin Scorsese", runtime = 138)
    val godfather = Title("wd:Q47703", Kind.MOVIE, "The Godfather", 1972, qid = "Q47703", credit = "Francis Ford Coppola", watchlistAt = 5)
    val odyssey = Title("wd:Q103474", Kind.MOVIE, "2001: A Space Odyssey", 1968, qid = "Q103474", credit = "Stanley Kubrick", watchlistAt = 4)
    val samurai = Title("wd:Q189540", Kind.MOVIE, "Seven Samurai", 1954, qid = "Q189540", credit = "Akira Kurosawa", watchlistAt = 3, pinnedAt = 1)
    val severance = Title("wd:Q105095427", Kind.TV, "Severance", 2022, qid = "Q105095427", credit = "Dan Erickson", watchlistAt = 2)
    val chinatown = Title("wd:Q471716", Kind.MOVIE, "Chinatown", 1974, qid = "Q471716", credit = "Roman Polanski", watchlistAt = 1)

    val andor = Title("wd:Q65088098", Kind.TV, "Andor", 2022, qid = "Q65088098", credit = "Tony Gilroy", seasons = 2)
    val poets = Title("wd:Q208263", Kind.MOVIE, "Dead Poets Society", 1989, qid = "Q208263", credit = "Peter Weir")
    val darkKnight = Title("wd:Q163872", Kind.MOVIE, "The Dark Knight", 2008, qid = "Q163872", credit = "Christopher Nolan")

    val titles = listOf(interstellar, dunkirk, sinners, arcane, shutter, godfather, odyssey, samurai, severance, chinatown, andor, poets, darkKnight)

    val watchInterstellar = Watch(
        id = "w1", titleId = interstellar.id, day = day(0),
        scores = mapOf("overall" to 94, "engagement" to 90, "memorable" to 100, "direction" to 95, "score" to 100),
        context = mapOf("screen" to "4k_oled_tv", "sound" to "headphones", "light" to "dark", "company" to "alone", "attention" to "uninterrupted"),
        wanted = "blown_away", energy = "tired", effort = "demanding", bestWith = "a_cinema",
        mood = "Wiped out after placement prep, wanted something enormous",
        thoughts = "Third time and the docking scene still wrecks me. The organ does half the work. People who say the love speech ruins it are watching for the plot, not the film.",
        line = "Still the docking scene.",
        memos = listOf(
            Memo("none.m4a", 214_000, 1_765_300_000_000, wave = demoWave(1), transcript = "The docking scene is still the best thing Nolan has shot."),
            Memo("none2.m4a", 61_000, 1_765_390_000_000, wave = demoWave(2)),
        ),
        createdAt = 3,
    )

    val watches = listOf(
        Watch(id = "w0", titleId = interstellar.id, day = day(400), createdAt = 1),
        watchInterstellar,
        Watch(id = "w2", titleId = sinners.id, day = day(3), context = mapOf("screen" to "cinema", "sound" to "cinema", "company" to "friends"), scores = mapOf("overall" to 88), line = "Go in loud.", thoughts = "Loud, sweaty, alive.", createdAt = 2),
        Watch(id = "w3", titleId = arcane.id, day = day(9), seasons = listOf(2), createdAt = 4),
        Watch(id = "w3a", titleId = arcane.id, day = day(30), seasons = listOf(1), createdAt = 3),
        Watch(id = "w6", titleId = andor.id, day = day(5), seasons = listOf(2), episodes = "Ep 1–6", watching = true, createdAt = 7),
        Watch(id = "w7", titleId = poets.id, day = java.time.LocalDate.of(2019, 1, 1).toEpochDay(), precision = Precision.YEAR, createdAt = 8),
        Watch(id = "w8", titleId = darkKnight.id, day = 0, precision = Precision.UNKNOWN, createdAt = 9),
        Watch(id = "w4", titleId = dunkirk.id, day = day(40), scores = mapOf("overall" to 85), createdAt = 5),
        Watch(id = "w5", titleId = shutter.id, day = day(44), scores = mapOf("overall" to 80), createdAt = 6),
    )

    fun seed() {
        Images.offline = true
        Images.fake = null
        Imdb.seed(mapOf("tt0816692" to "8.7"))
        Store.seed(titles, watches)
    }

    // A lived-in journal: ~45 titles to watch and two years of diary, for the browsing screens.
    private var n = 0
    private fun wl(name: String, year: Int, credit: String, runtime: Int?, vararg genres: String, kind: Kind = Kind.MOVIE, seasons: Int? = null, end: Int? = null, ongoing: Boolean = false, pinned: Boolean = false): Title {
        n++
        val added = java.time.LocalDate.now().minusDays((n * 9).toLong()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return Title("wd:big$n", kind, name, year, credit = credit, runtime = runtime, genres = genres.toList(), seasons = seasons, endYear = end, ongoing = ongoing,
            poster = "https://example/$name", watchlistAt = added, pinnedAt = if (pinned) added else null)
    }
    private fun seen(name: String, year: Int, credit: String, runtime: Int?, vararg genres: String, kind: Kind = Kind.MOVIE, seasons: Int? = null, end: Int? = null, ongoing: Boolean = false): Title {
        n++
        return Title("wd:big$n", kind, name, year, credit = credit, runtime = runtime, genres = genres.toList(), seasons = seasons, endYear = end, ongoing = ongoing, poster = "https://example/$name")
    }

    val bigWatchlist by lazy {
        n = 100
        listOf(
            wl("Seven Samurai", 1954, "Akira Kurosawa", 207, "Action", "Drama", pinned = true),
            wl("The Pit", 2025, "R. Scott Gemmill", 50, "Drama", "Medical", kind = Kind.TV, seasons = 2, ongoing = true, pinned = true),
            wl("Mourinho", 2026, "Ian Pears", 60, "Documentary", "Sport", kind = Kind.TV, seasons = 1),
            wl("The Godfather", 1972, "Francis Ford Coppola", 175, "Crime", "Drama"),
            wl("2001: A Space Odyssey", 1968, "Stanley Kubrick", 149, "Science Fiction"),
            wl("Chinatown", 1974, "Roman Polanski", 130, "Crime", "Mystery"),
            wl("Severance", 2022, "Dan Erickson", 50, "Science Fiction", "Thriller", kind = Kind.TV, seasons = 2, ongoing = true),
            wl("Heat", 1995, "Michael Mann", 170, "Crime", "Thriller"),
            wl("Parasite", 2019, "Bong Joon-ho", 132, "Thriller", "Drama"),
            wl("Spirited Away", 2001, "Hayao Miyazaki", 125, "Animation", "Fantasy"),
            wl("Whiplash", 2014, "Damien Chazelle", 106, "Drama", "Music"),
            wl("Blade Runner 2049", 2017, "Denis Villeneuve", 164, "Science Fiction", "Drama"),
            wl("The Wire", 2002, "David Simon", 60, "Crime", "Drama", kind = Kind.TV, seasons = 5, end = 2008),
            wl("Rear Window", 1954, "Alfred Hitchcock", 112, "Mystery", "Thriller"),
            wl("Alien", 1979, "Ridley Scott", 117, "Science Fiction", "Horror"),
            wl("Amélie", 2001, "Jean-Pierre Jeunet", 122, "Comedy", "Romance"),
            wl("No Country for Old Men", 2007, "Joel Coen, Ethan Coen", 122, "Crime", "Thriller"),
            wl("Lawrence of Arabia", 1962, "David Lean", 227, "Adventure", "Drama"),
            wl("The Bear", 2022, "Christopher Storer", 30, "Comedy", "Drama", kind = Kind.TV, seasons = 4, ongoing = true),
            wl("Oldboy", 2003, "Park Chan-wook", 120, "Thriller", "Mystery"),
            wl("Arrival", 2016, "Denis Villeneuve", 116, "Science Fiction", "Drama"),
            wl("Taxi Driver", 1976, "Martin Scorsese", 114, "Crime", "Drama"),
            wl("Princess Mononoke", 1997, "Hayao Miyazaki", 134, "Animation", "Fantasy"),
            wl("The Shining", 1980, "Stanley Kubrick", 146, "Horror"),
            wl("Fargo", 1996, "Joel Coen, Ethan Coen", 98, "Crime", "Comedy"),
            wl("Shogun", 2024, "Rachel Kondo, Justin Marks", 60, "Drama", "History", kind = Kind.TV, seasons = 1),
            wl("Apocalypse Now", 1979, "Francis Ford Coppola", 147, "War", "Drama"),
            wl("Her", 2013, "Spike Jonze", 126, "Romance", "Science Fiction"),
            wl("Prisoners", 2013, "Denis Villeneuve", 153, "Thriller", "Crime"),
            wl("City of God", 2002, "Fernando Meirelles", 130, "Crime", "Drama"),
            wl("Mad Max: Fury Road", 2015, "George Miller", 120, "Action", "Science Fiction"),
            wl("Breaking Bad", 2008, "Vince Gilligan", 47, "Crime", "Thriller", kind = Kind.TV, seasons = 5, end = 2013),
            wl("Vertigo", 1958, "Alfred Hitchcock", 128, "Mystery", "Romance"),
            wl("The Social Network", 2010, "David Fincher", 120, "Drama"),
            wl("Zodiac", 2007, "David Fincher", 157, "Mystery", "Thriller"),
            wl("La La Land", 2016, "Damien Chazelle", 128, "Music", "Romance"),
            wl("Gladiator", 2000, "Ridley Scott", 155, "Action", "History"),
            wl("Spider-Man: Into the Spider-Verse", 2018, "Bob Persichetti", 117, "Animation", "Action"),
            wl("The Departed", 2006, "Martin Scorsese", 151, "Crime", "Thriller"),
            wl("Memories of Murder", 2003, "Bong Joon-ho", 132, "Crime", "Mystery"),
            wl("True Detective", 2014, "Nic Pizzolatto", 60, "Crime", "Mystery", kind = Kind.TV, seasons = 4, ongoing = true),
            wl("Paths of Glory", 1957, "Stanley Kubrick", 88, "War", "Drama"),
            wl("Grave of the Fireflies", 1988, "Isao Takahata", 89, "Animation", "War"),
            wl("Before Sunrise", 1995, "Richard Linklater", 101, "Romance", "Drama"),
        )
    }

    private fun d(daysAgo: Long) = LocalDate.now().minusDays(daysAgo).toEpochDay()

    val bigSeen by lazy {
        n = 300
        listOf(
            seen("Interstellar", 2014, "Christopher Nolan", 169, "Science Fiction", "Drama"),
            seen("Dunkirk", 2017, "Christopher Nolan", 107, "War", "Drama"),
            seen("Sinners", 2025, "Ryan Coogler", 138, "Horror", "Drama"),
            seen("Arcane", 2021, "Christian Linke, Alex Yee", 40, "Animation", "Fantasy", kind = Kind.TV, seasons = 2, end = 2024),
            seen("Shutter Island", 2010, "Martin Scorsese", 138, "Mystery", "Thriller"),
            seen("Andor", 2022, "Tony Gilroy", 45, "Science Fiction", "Drama", kind = Kind.TV, seasons = 2, end = 2025),
            seen("The Fugitive", 1993, "Andrew Davis", 130, "Action", "Thriller"),
            seen("Black Panther", 2018, "Ryan Coogler", 134, "Action", "Science Fiction"),
            seen("Oppenheimer", 2023, "Christopher Nolan", 180, "Drama", "History"),
            seen("Dune: Part Two", 2024, "Denis Villeneuve", 166, "Science Fiction", "Adventure"),
            seen("The Dark Knight", 2008, "Christopher Nolan", 152, "Action", "Crime"),
            seen("Past Lives", 2023, "Celine Song", 106, "Romance", "Drama"),
            seen("Inception", 2010, "Christopher Nolan", 148, "Science Fiction", "Action"),
            seen("Everything Everywhere All at Once", 2022, "Daniel Kwan, Daniel Scheinert", 139, "Comedy", "Science Fiction"),
            seen("Top Gun: Maverick", 2022, "Joseph Kosinski", 131, "Action"),
            seen("The Pianist", 2002, "Roman Polanski", 150, "War", "Drama"),
            seen("Succession", 2018, "Jesse Armstrong", 60, "Drama", "Comedy", kind = Kind.TV, seasons = 4, end = 2023),
            seen("Eternal Sunshine of the Spotless Mind", 2004, "Michel Gondry", 108, "Romance", "Science Fiction"),
            seen("Dead Poets Society", 1989, "Peter Weir", 128, "Drama"),
        )
    }

    val bigWatches by lazy {
        val t = bigSeen.associateBy { it.name }
        var c = 0L
        fun w(name: String, daysAgo: Long, score: Int? = null, vararg ctx: Pair<String, String>, seasons: List<Int> = emptyList(), watching: Boolean = false, memo: Boolean = false, precision: Precision = Precision.DAY, notes: String = "") =
            Watch(id = "b${++c}", titleId = t.getValue(name).id, day = d(daysAgo), scores = score?.let { mapOf("overall" to it) } ?: emptyMap(),
                context = ctx.toMap(), seasons = seasons, watching = watching, precision = precision, thoughts = notes,
                memos = if (memo) listOf(Memo("x.m4a", 90_000, 0)) else emptyList(), createdAt = c)
        listOf(
            w("Andor", 3, null, "company" to "alone", seasons = listOf(2), watching = true),
            w("Interstellar", 0, 94, "company" to "alone", "screen" to "4k_oled_tv", memo = true, notes = "The docking scene, again."),
            w("Sinners", 3, 88, "company" to "friends", "screen" to "cinema"),
            w("The Fugitive", 3, 77, "company" to "alone", "screen" to "laptop"),
            w("Arcane", 9, 95, "company" to "partner", seasons = listOf(2), memo = true),
            w("Dune: Part Two", 16, 89, "company" to "friends", "screen" to "imax"),
            w("Black Panther", 22, 75, "company" to "alone", "screen" to "laptop"),
            w("Shutter Island", 30, 80, "company" to "alone"),
            w("Dunkirk", 40, 85, "company" to "alone", "screen" to "4k_oled_tv", memo = true),
            w("Past Lives", 47, 86, "company" to "partner"),
            w("Arcane", 55, 87, "company" to "partner", seasons = listOf(1)),
            w("Top Gun: Maverick", 63, 68, "company" to "family", "screen" to "4k_oled_tv"),
            w("Oppenheimer", 80, 92, "company" to "friends", "screen" to "imax", memo = true),
            w("Everything Everywhere All at Once", 98, 55, "company" to "friends"),
            w("Succession", 130, 93, "company" to "alone", seasons = listOf(1, 2, 3, 4)),
            w("The Pianist", 170, 87, "company" to "alone"),
            w("Inception", 220, 88, "company" to "friends"),
            w("The Dark Knight", 260, 91, "company" to "friends"),
            w("Interstellar", 400, 95, "company" to "alone", "screen" to "imax"),
            w("Eternal Sunshine of the Spotless Mind", 430, 86, "company" to "alone"),
            w("Inception", 520, 82, "company" to "alone", "screen" to "laptop"),
            w("Dead Poets Society", 0, null, precision = Precision.UNKNOWN),
        )
    }

    /** The lived-in journal with stand-in posters, for the browsing screenshots. */
    fun seedBig() {
        Images.offline = true
        Imdb.seed(emptyMap())
        Store.seed(bigWatchlist + bigSeen, bigWatches)
    }
}

/** A made-up but speech-like waveform for screenshots. */
internal fun demoWave(seed: Int): List<Int> = List(48) { i ->
    val v = kotlin.math.abs(kotlin.math.sin(i * 0.45 + seed)) * (0.5 + 0.5 * kotlin.math.abs(kotlin.math.cos(i * 0.13 + seed * 2)))
    (8 + v * 92).toInt().coerceIn(8, 100)
}
