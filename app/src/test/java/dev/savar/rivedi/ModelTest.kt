package dev.savar.rivedi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.graphics.luminance
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModelTest {
    @Test fun watchRoundTrips() {
        val w = Fixtures.watchInterstellar
        assertEquals(w, Watch.fromJson(JSONObject(w.toJson().toString())))
    }

    @Test fun titleRoundTrips() {
        val t = Fixtures.arcane.copy(watchlistAt = 42, genres = listOf("Animation"))
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
    }

    @Test fun journalRoundTrips() {
        Fixtures.seed()
        val (t, w) = Store.read(Store.json())
        assertEquals(Fixtures.titles.toSet(), t.toSet())
        assertEquals(Fixtures.watches.toSet(), w.toSet())
    }

    // ---------- the bin (0.94.39) ----------

    @Test fun binnedFieldsRoundTrip() {
        val t = Fixtures.arcane.copy(binnedAt = 5, unlistedAt = 6, unlistedWas = 7, unlistedPin = 8)
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
        val w = Fixtures.watchInterstellar.copy(binnedAt = 9)
        assertEquals(w, Watch.fromJson(JSONObject(w.toJson().toString())))
    }

    @Test fun binnedWatchHidesAndRestores() {
        Fixtures.seed()
        val w = Fixtures.watchInterstellar
        Store.binWatches(listOf(w.id))
        assertTrue(Store.diary().none { it.id == w.id })
        assertTrue(Store.bin().any { it is Bin.Item.WatchItem && it.watch.id == w.id })
        Store.restoreWatch(w.id)
        assertTrue(Store.diary().any { it.id == w.id })
        assertTrue(Store.bin().isEmpty())
    }

    @Test fun binnedTitleTakesItsWatchesAndBringsThemBack() {
        Fixtures.seed()
        val id = Fixtures.watchInterstellar.titleId
        val n = Store.watchesOf(id).size
        Store.binTitle(id)
        assertEquals(null, Store.title(id))
        assertTrue(Store.diary().none { it.titleId == id })
        val item = Store.bin().single()
        assertTrue(item is Bin.Item.TitleItem && item.watches == n)
        Store.restoreTitle(id)
        assertEquals(n, Store.watchesOf(id).size)
    }

    @Test fun unlistedRestoresWhereItWas() {
        Fixtures.seed()
        val t = Store.watchlist().first()
        Store.setPinned(t.id, true)
        val pinned = Store.title(t.id)!!
        Store.unlist(listOf(t.id))
        assertFalse(Store.title(t.id)!!.onWatchlist)
        assertTrue(Store.bin().any { it is Bin.Item.Unlisted && it.title.id == t.id })
        Store.restoreUnlisted(t.id)
        val back = Store.title(t.id)!!
        assertEquals(pinned.watchlistAt, back.watchlistAt)
        assertEquals(pinned.pinnedAt, back.pinnedAt)
        assertTrue(Store.bin().isEmpty())
    }

    @Test fun binEmptiesItselfAfterThirtyDays() {
        Fixtures.seed()
        val w = Fixtures.watchInterstellar
        Store.binWatches(listOf(w.id))
        Store.purgeBin(System.currentTimeMillis() + 29 * 86_400_000L)
        assertTrue(Store.bin().isNotEmpty())
        Store.purgeBin(System.currentTimeMillis() + 31 * 86_400_000L)
        assertTrue(Store.bin().isEmpty())
        assertTrue(Store.watches.single { it.id == w.id }.deleted)
    }

    @Test fun yearNumberAndRewatch() {
        Fixtures.seed()
        val w = Fixtures.watchInterstellar
        assertTrue(Store.isRewatch(w))
        val expected = Store.diary().count { Store.title(it.titleId)?.kind == Kind.MOVIE && it.date.year == w.date.year && (it.day < w.day || (it.day == w.day && it.createdAt <= w.createdAt)) }
        assertEquals(expected, Store.yearNumber(w))
    }

    @Test fun mergeKeepsNewerAndUnionsMemos() {
        Fixtures.seed()
        val local = Fixtures.watchInterstellar
        val remote = local.copy(thoughts = "edited elsewhere", memos = listOf(Memo("other.m4a", 1000, 9)), updatedAt = local.updatedAt + 10)
        val older = Fixtures.sinners.copy(name = "stale", updatedAt = Fixtures.sinners.updatedAt - 10)
        Store.merge(listOf(older), listOf(remote))
        val merged = Store.watch(local.id)!!
        assertEquals("edited elsewhere", merged.thoughts)
        assertEquals(setOf("other.m4a", "none.m4a", "none2.m4a"), merged.memos.map { it.file }.toSet())
        assertEquals("Sinners", Store.title(Fixtures.sinners.id)!!.name)
    }

    @Test fun wikiKinds() {
        assertEquals(Kind.MOVIE, Wiki.kindOf("2014 film by Christopher Nolan"))
        assertEquals(Kind.MOVIE, Wiki.kindOf("2023 Indian Hindi-language action thriller film directed by Atlee"))
        assertEquals(Kind.TV, Wiki.kindOf("2021 animated television series"))
        assertEquals(Kind.TV, Wiki.kindOf("American science fiction television series"))
        assertEquals(Kind.TV, Wiki.kindOf("2019 American miniseries"))
        assertEquals(Kind.TV, Wiki.kindOf("Indian Hindi-language web series"))
        assertEquals(null, Wiki.kindOf("British-American filmmaker (born 1970)"))
        assertEquals(null, Wiki.kindOf("2014 film score by Hans Zimmer"))
        // A credited name that's also a word on the not-a-title list (0.94.45: Past Lives was missing).
        assertEquals(Kind.MOVIE, Wiki.kindOf("2023 film by Celine Song"))
        assertEquals(Kind.MOVIE, Wiki.kindOf("2025 film by Celine Song"))
        assertEquals(null, Wiki.kindOf("2014 song by Taylor Swift"))
        assertEquals(null, Wiki.kindOf("American actor"))
        assertEquals(null, Wiki.kindOf("Hypothetical tunnel in spacetime"))
        assertEquals(null, Wiki.kindOf(""))
    }

    @Test fun wikiNamesAndYears() {
        assertEquals("Interstellar", Wiki.cleanName("Interstellar (film)"))
        assertEquals("Arcane", Wiki.cleanName("Arcane (TV series)"))
        assertEquals("Up", Wiki.cleanName("Up (2009 film)"))
        assertEquals(2014, Wiki.yearOf("2014 film by Christopher Nolan"))
        assertEquals(null, Wiki.yearOf("American television series"))
        assertEquals("Science fiction", Wiki.cleanGenre("science fiction film"))
        assertEquals("Drama", Wiki.cleanGenre("drama television series"))
    }

    @Test fun wikiSearchParsing() {
        val json = JSONObject(
            """{"query":{"pages":[
              {"pageid":2,"title":"Interstellar","index":1,"description":"Hypothetical travel between stars","pageprops":{"wikibase_item":"Q1"}},
              {"pageid":1,"title":"Interstellar (film)","index":2,"description":"2014 film by Christopher Nolan",
               "thumbnail":{"source":"https://upload.wikimedia.org/x.jpg","width":250,"height":370},"pageprops":{"wikibase_item":"Q13417189"},
               "pageviews":{"2026-12-01":5000,"2026-12-02":null,"2026-12-03":7000}},
              {"pageid":3,"title":"Interstellar (soundtrack)","index":3,"description":"2014 film score by Hans Zimmer","pageprops":{"wikibase_item":"Q3"}},
              {"pageid":4,"title":"Deep Throat","index":4,"description":"1972 pornographic film by Gerard Damiano","pageprops":{"wikibase_item":"Q4"}}
            ]}}""",
        )
        val hits = Wiki.parseSearch(json)
        assertEquals(1, hits.size) // not the topic, not the score, not the adult film
        val h = hits[0]
        assertEquals("wd:Q13417189", h.id)
        assertEquals("Interstellar", h.name)
        assertEquals(2014, h.year)
        assertEquals(Kind.MOVIE, h.kind)
        assertEquals("https://upload.wikimedia.org/x.jpg", h.poster)
        assertEquals(12000, h.views)
    }

    @Test fun wikidataFacts() {
        fun item(id: String, rank: String = "normal") = """{"rank":"$rank","mainsnak":{"datavalue":{"value":{"id":"$id"}}}}"""
        fun time(t: String) = """{"rank":"normal","mainsnak":{"datavalue":{"value":{"time":"$t"}}}}"""
        val e = JSONObject(
            """{"labels":{"en":{"value":"Interstellar"}},"claims":{
              "P57":[${item("Q25191")}],
              "P136":[${item("Q471839")},${item("Q130232")},${item("Q999", "deprecated")}],
              "P577":[${time("+2014-11-07T00:00:00Z")},${time("+2014-10-26T00:00:00Z")}],
              "P2047":[{"rank":"normal","mainsnak":{"datavalue":{"value":{"amount":"+169","unit":"http://www.wikidata.org/entity/Q7727"}}}}]
            }}""",
        )
        val f = Wiki.parseEntity(e)
        assertEquals("Interstellar", f.label)
        assertEquals(2014, f.year)
        assertEquals(listOf("Q25191"), f.directors)
        assertEquals(listOf("Q471839", "Q130232"), f.genres)
        assertEquals(169, f.runtime)
        assertEquals(null, f.seasons)
    }

    @Test fun oldSeasonKeyStillReads() {
        val o = Fixtures.watchInterstellar.toJson().put("season", "Ep 3").apply { remove("episodes") }
        assertEquals("Ep 3", Watch.fromJson(o).episodes)
    }

    @Test fun scopeText() {
        val w = Watch(titleId = "x")
        assertEquals("Season 2", Fmt.scope(w.copy(seasons = listOf(2))))
        assertEquals("Seasons 1–3", Fmt.scope(w.copy(seasons = listOf(1, 2, 3))))
        assertEquals("Seasons 1, 3", Fmt.scope(w.copy(seasons = listOf(1, 3))))
        assertEquals("Whole show · finale", Fmt.scope(w.copy(whole = true, episodes = "finale")))
        assertEquals("", Fmt.scope(w))
    }

    @Test fun showSeasonsAreNotRewatches() {
        Fixtures.seed()
        assertEquals(false, Store.isRewatch(Store.watch("w3")!!)) // season 2 after season 1
        val again = Watch(id = "w9", titleId = Fixtures.arcane.id, seasons = listOf(2), createdAt = 99)
        Store.merge(emptyList(), listOf(again))
        assertTrue(Store.isRewatch(Store.watch("w9")!!))
    }

    @Test fun undatedAndWatchingHaveNoYearNumber() {
        Fixtures.seed()
        assertEquals(0, Store.yearNumber(Store.watch("w7")!!))
        assertEquals(0, Store.yearNumber(Store.watch("w8")!!))
        assertEquals(0, Store.yearNumber(Store.watch("w6")!!))
        assertEquals(1, Store.watching().size)
    }

    @Test fun diaryGroups() {
        Fixtures.seed()
        val today = java.time.LocalDate.now()
        val labels = groupDiary(Store.diary().filter { !it.watching }, today).map { it.first }
        assertEquals("Date unknown", labels.last())
        assertTrue("Sometime in 2019" in labels)
        val i2019 = labels.indexOf("Sometime in 2019")
        assertTrue(labels.take(i2019).none { it == "Date unknown" })
        assertEquals(labels.size, labels.distinct().size)
    }

    @Test fun monthsBest() {
        fun w(id: String, date: String, score: Int?, title: String = id, watching: Boolean = false, precision: Precision = Precision.DAY) = Watch(
            id = id, titleId = title, day = java.time.LocalDate.parse(date).toEpochDay(), precision = precision, watching = watching,
            scores = if (score == null) emptyMap() else mapOf("overall" to score),
        )
        val diary = listOf(
            w("low", "2026-12-20", 65), w("best", "2026-12-02", 78), w("unrated", "2026-12-03", null), w("now", "2026-12-24", 99, watching = true),
            w("tieA", "2026-11-05", 72), w("tieB", "2026-11-28", 72),
            // Under 7, alone, alone beside an unrated one, and one film twice: no best.
            w("poorA", "2026-10-05", 69), w("poorB", "2026-10-06", 55),
            w("alone", "2026-09-05", 91), w("nearlyAlone", "2026-08-05", 85), w("unrated2", "2026-08-06", null),
            w("twiceA", "2026-07-01", 80, "same"), w("twiceB", "2026-07-09", 90, "same"),
            w("seven", "2026-06-01", 70), w("six", "2026-06-02", 60),
            w("lastYear", "2025-12-09", 91), w("lastYear2", "2025-12-10", 90),
            w("year", "2019-01-01", 95, precision = Precision.YEAR), w("year2", "2019-01-01", 90, precision = Precision.YEAR),
            w("never", "1970-01-01", 95, precision = Precision.UNKNOWN), w("never2", "1970-01-01", 90, precision = Precision.UNKNOWN),
        )
        assertEquals(setOf("best", "tieA", "tieB", "seven", "lastYear"), monthBest(diary, "overall"))
        assertEquals(emptySet<String>(), monthBest(diary, null))
    }

    /** The Diary's quiet line in words: film or show, the release year and how much you said, never the words. */
    @Test fun diaryLine() {
        val t = Title("wd:x", Kind.MOVIE, "Interstellar", 2014)
        val w = Watch(titleId = "wd:x")
        val m = Memo("a.opus", 1_000, 0)
        assertEquals("Film, 2014", saidLine(t, w))
        assertEquals("Film, 2014, 1 voice note", saidLine(t, w.copy(memos = listOf(m), thoughts = "private words")))
        assertEquals("Film, 2014, 2 voice notes", saidLine(t, w.copy(memos = listOf(m, m.copy(file = "b.opus")))))
        assertEquals("Film, 2014, written", saidLine(t, w.copy(why = "private words")))
        assertEquals("Show", saidLine(t.copy(kind = Kind.TV, year = null), w))
    }

    /** The timeline: the day under its month; by rating the month too, or the month and year. */
    @Test fun diaryRail() {
        val w = Watch(titleId = "wd:x", day = java.time.LocalDate.of(2026, 12, 9).toEpochDay())
        assertEquals("9", railDay(w))
        assertEquals(null, railDay(w.copy(precision = Precision.YEAR)))
        assertEquals(null, railDay(w.copy(precision = Precision.UNKNOWN)))
    }

    /** Your best five get a heading of their own by rating, out of their bands, once more than ten are rated. */
    @Test fun diaryBestFive() {
        fun ws(n: Int) = (1..n).map { Watch(id = "w$it", titleId = "wd:$it", day = 1, scores = mapOf("overall" to 100 - it * 2)) }
        fun by(n: Int) = ws(n).let { bestFirst(groupByRating(it, "overall"), ratingRanks(it, "overall")) }
        assertEquals(listOf("w1", "w2", "w3", "w4", "w5"), by(11).first().second.map { it.id })
        assertEquals("Your best five", by(11).first().first)
        assertEquals(11, by(11).sumOf { it.second.size }) // each once
        assertEquals("Goated", by(10).first().first)
    }

    /** A title's page: one line of numbers under the name, then the critics, then the film in names. */
    @Test fun titleFacts() {
        val show = Title("wd:1", Kind.TV, "Andor", 2022, seasons = 2, genres = listOf("Science fiction"))
        assertEquals("2022 · 2 seasons", TitlePage.under(show.copy(runtime = 45)))
        assertEquals(listOf("Genre", "Episodes"), TitlePage.about(show.copy(runtime = 45)).map { it.first })
        val film = Title("wd:2", Kind.MOVIE, "Interstellar", 2014, runtime = 169, released = "2014-11-07", genres = listOf("Science fiction"), scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")))
        assertEquals("7 Nov 2014 · 2h 49m", TitlePage.under(film))
        assertEquals(listOf("Tomatoes 73%", "IMDb 8.7", "Metacritic 74"), TitlePage.ratings(film, "8.7").map { it.first + " " + it.second })
        assertEquals(listOf("Directed by" to listOf("A", "B")), TitlePage.about(film.copy(genres = emptyList(), credit = "A, B")))
        val bare = Title("custom:x", Kind.MOVIE, "Tape")
        assertEquals("", TitlePage.under(bare)); assertEquals(emptyList<Any>(), TitlePage.about(bare))
    }

    /** By rating: best first, equal scores newest first; unrated ones have no place. */
    @Test fun diaryRanks() {
        fun w(id: String, score: Int?, day: Long) = Watch(id = id, titleId = "wd:$id", day = day, scores = if (score == null) emptyMap() else mapOf("overall" to score))
        val r = ratingRanks(listOf(w("a", 74, 1), w("b", 95, 1), w("c", 74, 9), w("d", null, 5), w("e", 61, 9)), "overall")
        assertEquals(mapOf("b" to 1, "c" to 2, "a" to 3, "e" to 4), r)
    }

    @Test fun postersAskForTheOriginalFile() {
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/en/1/15/Dunkirk_Film_poster.jpg",
            Wiki.original("https://upload.wikimedia.org/wikipedia/en/thumb/1/15/Dunkirk_Film_poster.jpg/500px-Dunkirk_Film_poster.jpg"),
        )
        // Already the file; Commons (can be huge); an SVG's PNG thumbnail; TVmaze: untouched.
        listOf(
            "https://upload.wikimedia.org/wikipedia/en/1/15/Dunkirk_Film_poster.jpg",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Metropolis.jpg/1000px-Metropolis.jpg",
            "https://upload.wikimedia.org/wikipedia/en/thumb/a/ab/Logo.svg/500px-Logo.svg.png",
            "https://static.tvmaze.com/uploads/images/original_untouched/1/2.jpg",
        ).forEach { assertEquals(it, Wiki.original(it)) }
    }

    @Test fun interstellarRoundTrips() {
        val t = Fixtures.interstellar
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
    }

    @Test fun imdbScan() {
        val bytes = java.io.ByteArrayOutputStream().also { bo ->
            java.util.zip.GZIPOutputStream(bo).use { it.write("tconst\taverageRating\tnumVotes\ntt0000001\t5.7\t2100\ntt0816692\t8.7\t2400000\ntt0119177\t7.7\t340000\n".toByteArray()) }
        }.toByteArray()
        assertEquals(mapOf("tt0816692" to "8.7", "tt0119177" to "7.7"), Imdb.scan(bytes.inputStream(), setOf("tt0816692", "tt0119177", "tt9999999")))
    }

    @Test fun extrasParsing() {
        fun score(v: String, by: String, date: String) =
            """{"rank":"normal","mainsnak":{"datavalue":{"value":"$v"}},"qualifiers":{"P447":[{"datavalue":{"value":{"id":"$by"}}}],"P585":[{"datavalue":{"value":{"time":"$date"}}}]}}"""
        val e = JSONObject(
            """{"claims":{
              "P444":[${score("70%", "Q105584", "+2015-01-01T00:00:00Z")},${score("73%", "Q105584", "+2020-01-01T00:00:00Z")},${score("85% (audience)", "Q105584", "+2021-01-01T00:00:00Z")},${score("74/100", "Q150248", "+2020-01-01T00:00:00Z")},${score("8.7/10", "Q37312", "+2020-01-01T00:00:00Z")}],
              "P1651":[{"rank":"normal","mainsnak":{"datavalue":{"value":"abc123"}}}],
              "P345":[{"rank":"normal","mainsnak":{"datavalue":{"value":"tt0816692"}}}]
            }}""",
        )
        val x = Extras.parse(e)
        // IMDb comes from IMDb's own file, not Wikidata.
        assertEquals(listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")), x.scores)
        assertEquals("abc123", x.trailer)
        assertEquals("tt0816692", x.imdb)
    }

    @Test fun premiseIsSetUpNotPlot() {
        assertEquals(
            "Set in a dystopian future where Earth is suffering from catastrophic blight and famine, the film follows a group of astronauts who travel through a wormhole near Saturn in search of a new home for mankind.",
            Wiki.premise(Fixtures.interstellar.overview),
        )
        assertEquals(
            "Cage plays an illegal arms dealer with similarities to post-Soviet arms dealer Viktor Bout.",
            Wiki.premise("Lord of War is a 2005 crime drama film written, produced and directed by Andrew Niccol. It stars Nicolas Cage, Jared Leto, Bridget Moynahan, Ethan Hawke and Ian Holm. Cage plays an illegal arms dealer with similarities to post-Soviet arms dealer Viktor Bout. The film was released on September 16, 2005."),
        )
        assertEquals("", Wiki.premise("X is a 2010 film. It stars A and B. It grossed \$5 million."))
        assertEquals(
            "In the film, detectives Park Doo-man (Song) and Seo Tae-yoon (Kim) lead an investigation into a string of rapes and murders taking place in Hwaseong in the late 1980s.",
            Wiki.premise("Memories of Murder is a 2003 South Korean crime thriller film directed by Bong Joon-ho. It stars Song Kang-ho and Kim Sang-kyung. In the film, detectives Park Doo-man (Song) and Seo Tae-yoon (Kim) lead an investigation into a string of rapes and murders taking place in Hwaseong in the late 1980s. It became a cult film."),
        )
    }
    @Test fun oldScoresAndSetupMigrate() {
        val o = JSONObject(
            """{"id":"w","titleId":"t","scores":{"STORY":8.5,"SOUND":10,"ENGAGEMENT":0},"setup":["UHD","SURROUND","DARK","ALONE"]}""",
        )
        val w = Watch.fromJson(o)
        // 0 was below the old 1–10 scale: not a score.
        assertEquals(mapOf("screenplay" to 85, "score" to 100), w.scores)
        assertEquals("8.5", Scores.text(85))
        assertEquals("8.0", Scores.text(80)); assertEquals("0.5", Scores.text(5)); assertEquals("10", Scores.text(100))
        assertEquals(72, Scores.fromDecimal(7.24)); assertEquals(78, Scores.fromDecimal(7.8000001))
        assertEquals(mapOf("screen" to "4k_oled_tv", "sound" to "surround", "light" to "dark", "company" to "alone"), w.context)
        // And the new shape round-trips as is.
        val again = Watch.fromJson(w.copy(wanted = "to_think", effort = "needs_attention").toJson())
        assertEquals(w.copy(wanted = "to_think", effort = "needs_attention"), again)
    }

    @Test fun axesKeepOrderAndPickUpNewOnes() {
        assertEquals(listOf("overall", "engagement", "memorable"), Axes.BUILT_IN.take(3).map { it.id })
        // Saved before 0.15: Overall arrives first and on, Memorable on right after Engagement, the rest at the end, off.
        val saved = listOf(AxisDef("visuals", "Visuals"), AxisDef("c:1", "Moral", custom = true), AxisDef("engagement", "Engagement", on = false))
        val m = Axes.merge(saved)
        assertEquals(listOf("overall", "visuals", "c:1", "engagement", "memorable"), m.take(5).map { it.id })
        assertTrue(m[0].on && m[4].on)
        assertEquals(Axes.BUILT_IN.size + 1, m.size)
        assertTrue(m.drop(5).none { it.on })
        assertEquals(AxisDef("c:1", "Moral", custom = true), AxisDef.fromJson(saved[1].toJson()))
        // Saved since: left alone.
        assertEquals(m, Axes.merge(m))
        // "Engagement" reads "Engaging" now, unless you'd renamed it.
        assertEquals("Engaging", m.first { it.id == "engagement" }.label)
        assertEquals("Grip", Axes.merge(listOf(AxisDef("engagement", "Grip"))).first { it.id == "engagement" }.label)
    }

    @Test fun presetsRoundTrip() {
        val p = Preset("My room", mapOf("screen" to "laptop", "sound" to "speaker", "light" to "dark"))
        assertEquals(p, Preset.fromJson(p.toJson()))
        // Saved before 0.16 with labels: read back as keys; your own options stay as typed.
        val old = JSONObject("""{"name":"Den","values":{"screen":"Laptop","light":"Dim, warm","place":"Grandma's"}}""")
        assertEquals(mapOf("screen" to "laptop", "light" to "dim_warm", "place" to "Grandma's"), Preset.fromJson(old).values)
    }

    // ---------- 0.16: the data format (the JSON stand-in for a Room migration test) ----------

    /** A watch exactly as 0.15 wrote it: decimal scores, labels for options, no timestamps or flags. */
    private val v015 = """{"id":"w15","titleId":"wd:Q1","day":20428,"precision":"DAY","seasons":[],"whole":false,"episodes":"",
        "watching":false,"tier":"GREAT","scores":{"overall":7.7,"engagement":9,"memorable":8.5},
        "context":{"screen":"4K OLED TV","light":"Dim, warm","company":"Partner","place":"Grandma's"},
        "wanted":"To be blown away","energy":"Tired","effort":"Demanding, worth it","bestWith":"A cinema","mood":"m",
        "thoughts":"t","line":"l","memos":[{"file":"a.ogg","durationMs":5,"createdAt":6}],
        "createdAt":1765000000000,"updatedAt":1765000000001,"deleted":false}"""

    @Test fun watchFrom015Migrates() {
        val w = Watch.fromJson(JSONObject(v015))
        assertEquals(mapOf("overall" to 77, "engagement" to 90, "memorable" to 85), w.scores)
        assertEquals(emptyMap<String, Long>(), w.scoredAt) // no made-up rating times
        assertEquals(mapOf("screen" to "4k_oled_tv", "light" to "dim_warm", "company" to "partner", "place" to "Grandma's"), w.context)
        assertEquals(listOf("blown_away", "tired", "demanding", "a_cinema"), listOf(w.wanted, w.energy, w.effort, w.bestWith))
        assertEquals(1, w.scaleVersion)
        assertEquals(listOf(Memo("a.ogg", 5, 6)), w.memos)
        assertEquals(1765000000001, w.updatedAt) // reading never touches updatedAt, so nothing re-uploads
        // Labels show as before.
        assertEquals("Dim, warm", Opts.label(w.context.getValue("light")))
        assertEquals("Grandma's", Opts.label(w.context.getValue("place")))
    }

    @Test fun halvesFrom013Migrate() {
        val w = Watch.fromJson(JSONObject("""{"id":"w","titleId":"t","scores":{"engagement":7.5,"visuals":10}}"""))
        assertEquals(mapOf("engagement" to 75, "visuals" to 100), w.scores)
    }

    @Test fun newFormatRoundTripsAndOldReadersStaySafe() {
        val w = Watch.fromJson(JSONObject(v015)).copy(scoredAt = mapOf("overall" to 1_765_100_000_000), backfill = true)
        val o = w.toJson()
        assertEquals(2, o.getInt("v"))
        assertEquals(77, o.getJSONObject("scores10").getInt("overall"))
        // What a 0.15 phone reads: still decimals, so it never takes 77 for a score.
        assertEquals(7.7, o.getJSONObject("scores").getDouble("overall"), 1e-9)
        assertEquals(w, Watch.fromJson(o))
        // scores10 wins over the decimals when both are there.
        o.getJSONObject("scores").put("overall", 3.0)
        assertEquals(77, Watch.fromJson(o).scores["overall"])
    }

    @Test fun backfillInferredForOldWatches() {
        val day = java.time.LocalDate.of(2026, 1, 1).toEpochDay()
        val noon = { d: Long -> java.time.LocalDate.ofEpochDay(d).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        assertEquals(false, Watch.looksBackfilled(day, Precision.DAY, noon(day + 14)))
        assertEquals(true, Watch.looksBackfilled(day, Precision.DAY, noon(day + 15)))
        assertEquals(true, Watch.looksBackfilled(day, Precision.YEAR, noon(day)))
        assertEquals(true, Watch.looksBackfilled(0, Precision.UNKNOWN, 0))
        assertEquals(false, Watch.looksBackfilled(day, Precision.DAY, 0))
        // Read: inferred when absent, kept when present.
        val o = JSONObject("""{"id":"w","titleId":"t","day":$day,"precision":"DAY","createdAt":${noon(day + 400)}}""")
        assertEquals(true, Watch.fromJson(o).backfill)
        assertEquals(false, Watch.fromJson(o.put("isBackfill", false)).backfill)
    }

    @Test fun scoreTimesFollowChanges() {
        val a = Watch(id = "w", titleId = "t", scores = mapOf("overall" to 70, "engagement" to 80), scoredAt = mapOf("overall" to 5))
        // New watch: everything is now.
        assertEquals(mapOf("overall" to 9L, "engagement" to 9L), Store.stamp(null, a, 9))
        // Memorable added days later, Overall nudged, Engagement left alone (and it had no time: stays without).
        val b = a.copy(scores = mapOf("overall" to 72, "engagement" to 80, "memorable" to 90))
        assertEquals(mapOf("overall" to 20L, "memorable" to 20L), Store.stamp(a, b, 20))
        // Untouched keeps its time; cleared drops it.
        val c = a.copy(scores = mapOf("overall" to 70))
        assertEquals(mapOf("overall" to 5L), Store.stamp(a, c, 30))
    }

    @Test fun titleKeepsIdsAndAnalysisFields() {
        val t = Fixtures.interstellar.copy(countries = listOf("United States", "United Kingdom"), languages = listOf("English"), people = listOf("Q25191"))
        val o = t.toJson()
        assertEquals(2, o.getInt("v"))
        assertEquals(t, Title.fromJson(o))
        // 0.15 titles (no such fields) read as empty.
        o.remove("countries"); o.remove("languages"); o.remove("people")
        assertEquals(t.copy(countries = emptyList(), languages = emptyList(), people = emptyList()), Title.fromJson(o))
    }

    @Test fun optionKeysAreStable() {
        // Every built-in option is a key with a label, and keys never collide with a different label.
        val all = Watching.DIMENSIONS.flatMap { it.options } + Watching.WANTED + Watching.ENERGY + Watching.MOOD + Watching.EFFORT + Watching.BEST_WITH
        all.forEach { k -> assertTrue("$k has no label", k in Opts.ALL); assertEquals(k, Opts.key(Opts.label(k))) }
        // Frozen: these are in people's data now. Rewording a label is fine; changing a key is not.
        assertEquals("4K OLED TV", Opts.label("4k_oled_tv")); assertEquals("Half-watching", Opts.label("half_watching"))
    }

    @Test fun ladderFindsNearest() {
        val l = Ladder(listOf(
            Ladder.Rung("Black Panther", 75, 1), Ladder.Rung("Shutter Island", 80, 2), Ladder.Rung("Dunkirk", 85, 3),
            Ladder.Rung("Old", 40, 4), Ladder.Rung("Interstellar", 94, 5),
        ))
        assertEquals(listOf("Black Panther", "Shutter Island", "Dunkirk"), l.near(78).map { it.name })
        assertEquals(listOf("Old", "Black Panther", "Shutter Island"), l.near(0).map { it.name })
        assertEquals(listOf("Shutter Island", "Dunkirk", "Interstellar"), l.near(100).map { it.name })
        assertEquals(2, l.near(80, 2).size)
        assertEquals(emptyList<Ladder.Rung>(), Ladder(emptyList()).near(50))
        // From the journal: one per film (its latest watch), not the one being edited.
        val ws = listOf(
            Watch(id = "a", titleId = Fixtures.dunkirk.id, day = 1, scores = mapOf("overall" to 60)),
            Watch(id = "b", titleId = Fixtures.dunkirk.id, day = 2, scores = mapOf("overall" to 85)),
            Watch(id = "c", titleId = Fixtures.shutter.id, day = 3, scores = mapOf("overall" to 80)),
            Watch(id = "d", titleId = Fixtures.sinners.id, day = 3, scores = mapOf("engagement" to 80)),
        )
        val j = Ladder.of("overall", ws, Fixtures.titles.associateBy { it.id }, except = "c")
        assertEquals(listOf(Ladder.Rung("Dunkirk", 85, 2)), j.near(80))
    }

    @Test fun searchMatching() {
        // Case, punctuation, spacing and a leading article don't matter.
        assertEquals(1.0, Wiki.similarity("The Pianist", "pianist"), 1e-9)
        assertEquals(1.0, Wiki.similarity("Banshee", "banshee"), 1e-9)
        assertEquals(1.0, Wiki.similarity("Amélie", "amelie"), 1e-9)
        assertTrue(Wiki.similarity("Gattaca", "pianist") < 0.5)
        // A typo or a missing letter is a near miss, not a miss (0.94.46).
        assertTrue(Wiki.similarity("Interstellar", "interstelar") > Wiki.similarity("Interster", "interstelar"))
        assertTrue(Wiki.similarity("Past Lives", "past lifes") > 0.85)
        // A title still being typed scores by its start.
        assertTrue(Wiki.similarity("Eternal Sunshine of the Spotless Mind", "eternal sun") > 0.85)
        assertTrue(Wiki.similarity("Interstellar", "interst") > Wiki.similarity("Internet Famous", "interst"))
        // The film itself beats its sequel; Wikipedia's suggestion counts nearly as much as what was typed.
        assertTrue(Wiki.similarity("Black Panther", "black panther") > Wiki.similarity("Black Panther: Wakanda Forever", "black panther"))
        assertTrue(Wiki.similarity("La La Land", "la la lnd", meant = "la la land") > 0.95)
        assertEquals("interst*", Wiki.prefixed("interst"))
        assertEquals("past liv*", Wiki.prefixed("past liv"))
        assertEquals(null, Wiki.prefixed("up"))
        assertEquals(Kind.TV, Wiki.kindOf("2026 British documentary series"))
        assertEquals(Kind.TV, Wiki.kindOf("Netflix docuseries"))
        assertEquals(Kind.MOVIE, Wiki.kindOf("2019 documentary film"))
    }

    @Test fun searchQueryVariants() {
        val r = Wiki.respaced("spiderverse")!!
        assertTrue(r.contains("\"spider verse\""))
        assertEquals(null, Wiki.respaced("the pianist"))
        assertEquals(null, Wiki.respaced("dune"))
        assertEquals("interstelar~ of the shawshenk~", Wiki.fuzzy("interstelar of the shawshenk"))
        assertEquals(null, Wiki.fuzzy("up"))
    }

    @Test fun searchMerge() {
        fun hit(q: String, name: String, kind: Kind = Kind.MOVIE, year: Int? = null, poster: String = "wp") = Wiki.Hit(kind, q, name, name, year, poster, "")
        val people = listOf(hit("Q1", "Pianist Quarterly"), hit("Q2", "The Pianist", year = 2002))
        val shows = listOf(hit("Q3", "Banshee", Kind.TV, 2013, poster = "title-card"))
        val maze = listOf(
            Maze.Show(1, "Banshee", 2013, "maze-poster", "tt2017109", listOf("Action"), "Scripted", "Cinemax"),
            Maze.Show(2, "Mourinho", 2026, "m", "", listOf("Sports"), "Documentary", "Netflix"),
        )
        val out = Wiki.merge("the pianist", listOf(people, shows, listOf(hit("Q2", "The Pianist", year = 2002))), maze)
        assertEquals("The Pianist", out.first().name) // exact (article ignored) beats the source's own order
        assertEquals(1, out.count { it.qid == "Q2" }) // once, though two sources had it
        val banshee = out.first { it.qid == "Q3" }
        assertEquals("maze-poster", banshee.poster) // TVmaze's poster replaces the title card
        assertEquals("tt2017109", banshee.imdb)
        // Same name: the one people read about first, whatever order the sources gave.
        val godfathers = listOf(hit("Q10", "Godfather", year = 2022).copy(views = 900), hit("Q11", "The Godfather", year = 1972).copy(views = 400_000))
        assertEquals("Q11", Wiki.merge("godfathr", listOf(godfathers), emptyList(), meant = "godfather").first().qid)
        val m = Wiki.merge("mourinho", emptyList(), maze).first()
        assertEquals("Mourinho", m.name); assertEquals("custom:tvmaze-2", m.id); assertEquals("2026 documentary series · Netflix", m.description)
    }

    @Test fun mazeParse() {
        val o = JSONObject("""{"id":93356,"name":"Mourinho","type":"Documentary","premiered":"2026-08-11","genres":["Sports"],
            "network":null,"webChannel":{"name":"Netflix"},"externals":{"imdb":"tt3"},"image":{"medium":"http://x/m.jpg","original":"http://x/o.jpg"}}""")
        val s = Maze.parseShow(o)!!
        assertEquals(2026, s.year); assertEquals("https://x/o.jpg", s.poster); assertEquals("Netflix", s.network); assertEquals("tt3", s.imdb)
        val bare = Maze.parseShow(JSONObject("""{"id":5,"name":"X","premiered":null,"image":null,"externals":{"imdb":null}}"""))!!
        assertEquals(null, bare.year); assertEquals("", bare.poster); assertEquals("", bare.imdb)
    }

    // ---------- 0.94: the title page ----------

    @Test fun starringFromInfobox() {
        val wt = """
            {{Infobox film
            | name = Interstellar
            | director = [[Christopher Nolan]]
            | starring = {{Plainlist|
            * [[Matthew McConaughey]]
            * [[Anne Hathaway]]
            * [[Jessica Chastain]]<ref>x</ref>
            * {{nowrap|[[Bill Irwin]]}}
            * [[Ellen Burstyn]]
            * [[Michael Caine]]
            }}
            | music = [[Hans Zimmer]]
            }}
        """.trimIndent()
        assertEquals(listOf("Matthew McConaughey", "Anne Hathaway", "Jessica Chastain", "Bill Irwin", "Ellen Burstyn"), Wiki.starring(wt))
        assertEquals(listOf("Jake Gyllenhaal", "Michelle Monaghan", "Vera Farmiga"), Wiki.starring("{{Infobox film|starring={{ubl|[[Jake Gyllenhaal]]|[[Michelle Monaghan]]|[[Vera Farmiga]]}}|music=x}}"))
        assertEquals(listOf("Tom Hanks", "Robin Wright"), Wiki.starring("| starring = [[Tom Hanks]]<br />[[Robin Wright|Robin Wright]]<!-- billing -->\n| music = y"))
        assertEquals(emptyList<String>(), Wiki.starring("{{Infobox film | director = X }}"))
    }

    @Test fun castFromTvmaze() {
        val a = JSONArray("""[{"person":{"name":"Diego Luna"}},{"person":{"name":"Stellan Skarsgård"}},{"person":{"name":"Diego Luna"}},{"person":{}}]""")
        assertEquals(listOf("Diego Luna", "Stellan Skarsgård"), Maze.parseCast(a))
    }

    @Test fun castRoundTrips() {
        val t = Fixtures.interstellar
        assertEquals(t.cast, Title.fromJson(t.toJson()).cast)
        assertEquals(emptyList<String>(), Title.fromJson(JSONObject("""{"id":"x","kind":"MOVIE","name":"X"}""")).cast)
    }

    @Test fun titlePageLines() {
        val f = Title("x", Kind.MOVIE, "Source Code", 2011, runtime = 93, released = "2011-04-01")
        // 0.94.2: a film's full date and runtime under the name; a show's run, seasons and episode length.
        assertEquals(listOf("1 Apr 2011", "1h 33m"), TitlePage.dateLine(f))
        assertEquals(listOf("Apr 2011", "45m"), TitlePage.dateLine(f.copy(released = "2011-04", runtime = 45)))
        assertEquals(listOf("2011", "1h"), TitlePage.dateLine(f.copy(released = "2011", runtime = 60)))
        assertEquals(listOf("2011"), TitlePage.dateLine(f.copy(released = "", runtime = null)))
        assertEquals(emptyList<String>(), TitlePage.dateLine(Title("y", Kind.MOVIE, "Bare")))
        val s = Title("s", Kind.TV, "Dark", 2017, seasons = 3, released = "2017-12-01", runtime = 60)
        assertEquals(listOf("2017", "3 seasons", "1h episodes"), TitlePage.dateLine(s))
        assertEquals(listOf("2017", "1 season", "1h episodes"), TitlePage.dateLine(s.copy(seasons = 1)))
        val sherlock = Title("sh", Kind.TV, "Sherlock", 2010, seasons = 4, endYear = 2017, runtime = 88)
        assertEquals(listOf("2010${Fmt.RANGE}2017", "4 seasons", "1h 28m episodes"), TitlePage.dateLine(sherlock))
        assertEquals(listOf("2010${Fmt.RANGE}2017", "4 seasons"), TitlePage.dateLine(sherlock.copy(runtime = null)))
        assertEquals(listOf("2010${Fmt.RANGE}2017", "1h 28m episodes"), TitlePage.dateLine(sherlock.copy(seasons = null)))
        assertEquals(listOf("2022${Fmt.RANGE}Present", "2 seasons", "45m episodes"), TitlePage.dateLine(Title("o", Kind.TV, "Andor", 2022, seasons = 2, ongoing = true, runtime = 45)))
        assertEquals("Dark 2017 TV series", TitlePage.searchQuery(s))
        assertEquals("Source Code 2011", TitlePage.searchQuery(f))
        // Only the ratings there are, in order: Tomatoes, IMDb, Metacritic (IMDb in the middle, 0.94.8).
        val r = f.copy(scores = listOf(Score("Metacritic", "74"), Score("Rotten Tomatoes", "92%")))
        assertEquals(listOf("Tomatoes", "IMDb", "Metacritic"), TitlePage.ratings(r, "7.5").map { it.first })
        assertEquals(listOf("IMDb"), TitlePage.ratings(f, "7.5").map { it.first })
        assertEquals(emptyList<String>(), TitlePage.ratings(f, null).map { it.first })
        assertEquals("Too loud", TitlePage.firstLine(Watch(titleId = "x", why = "\nToo loud\nand more")))
    }

    @Test fun storyHowLine() {
        assertEquals("At home, alone", Story.howLine(WatchPlace.TV_LAPTOP, WatchCompany.ALONE))
        assertEquals("In the home theatre with someone", Story.howLine(WatchPlace.HOME_THEATRE, WatchCompany.SOMEONE))
        assertEquals("At the cinema with a group", Story.howLine(WatchPlace.CINEMA, WatchCompany.GROUP))
        assertEquals("On my phone", Story.howLine(WatchPlace.PHONE, null))
        assertEquals("With someone", Story.howLine(null, WatchCompany.SOMEONE))
        assertEquals("", Story.howLine(null, null))
    }

    // ---------- 0.93.16: lighter logging ----------

    /** Old detailed context reads as Where / With, for display and analytics; the file is never rewritten. */
    @Test fun oldContextMapsToWhereAndWith() {
        fun w(vararg c: Pair<String, String>) = Watch(titleId = "t", context = mapOf(*c))
        assertEquals(WatchPlace.CINEMA, HowWatched.place(w("screen" to "imax")))
        assertEquals(WatchPlace.CINEMA, HowWatched.place(w("screen" to "cinema")))
        assertEquals(WatchPlace.CINEMA, HowWatched.place(w("place" to "cinema")))
        assertEquals(WatchPlace.PHONE, HowWatched.place(w("screen" to "phone")))
        assertEquals(WatchPlace.PHONE, HowWatched.place(w("place" to "travelling", "screen" to "laptop")))
        assertEquals(WatchPlace.HOME_THEATRE, HowWatched.place(w("screen" to "projector")))
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(w("screen" to "4k_oled_tv")))
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(w("screen" to "Grandma's TV")))
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(w("place" to "my_room")))
        // 0.93.16–0.93.18's Where reads as a setup.
        assertEquals(WatchPlace.CINEMA, HowWatched.place(w("where" to "cinema")))
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(w("where" to "home")))
        assertEquals(WatchPlace.PHONE, HowWatched.place(w("where" to "on_the_go")))
        assertEquals(null, HowWatched.place(w("where" to "none", "screen" to "cinema")))
        // Attention, new and old.
        assertEquals(WatchAttention.LOCKED_IN, HowWatched.attention(w("attention" to "uninterrupted")))
        assertEquals(WatchAttention.MOSTLY, HowWatched.attention(w("attention" to "people_around")))
        assertEquals(WatchAttention.HALF, HowWatched.attention(w("attention" to "half_watching")))
        assertEquals(WatchAttention.MOSTLY, HowWatched.attention(HowWatched.withAttention(w("attention" to "half_watching"), WatchAttention.MOSTLY)))
        assertEquals(null, HowWatched.attention(HowWatched.withAttention(w("attention" to "half_watching"), null)))
        // The next log starts on the setup last chosen.
        val a = HowWatched.withPlace(Watch(titleId = "a", createdAt = 1), WatchPlace.CINEMA)
        val b = HowWatched.withPlace(Watch(titleId = "b", createdAt = 2), WatchPlace.HOME_THEATRE)
        assertEquals(WatchPlace.HOME_THEATRE, HowWatched.lastSetup(listOf(a, b, w("screen" to "phone"))))
        assertEquals(null, HowWatched.lastSetup(listOf(w("screen" to "phone"))))
        assertEquals(null, HowWatched.place(w("light" to "dark")))
        assertEquals(null, HowWatched.place(w("place" to "Grandma's")))
        assertEquals(WatchCompany.ALONE, HowWatched.company(w("company" to "alone")))
        assertEquals(WatchCompany.SOMEONE, HowWatched.company(w("company" to "partner")))
        assertEquals(WatchCompany.GROUP, HowWatched.company(w("company" to "friends")))
        assertEquals(WatchCompany.GROUP, HowWatched.company(w("company" to "family")))
        assertEquals(WatchCompany.GROUP, HowWatched.company(w("company" to "crowd")))
        assertEquals(null, HowWatched.company(w("company" to "the dog")))
        // A choice made since wins; clearing it on an old watch stays cleared.
        val old = w("screen" to "cinema", "company" to "alone")
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(HowWatched.withPlace(old, WatchPlace.TV_LAPTOP)))
        assertEquals(null, HowWatched.place(HowWatched.withPlace(old, null)))
        assertEquals(WatchCompany.GROUP, HowWatched.company(HowWatched.withCompany(old, WatchCompany.GROUP)))
        assertEquals("Cinema · Alone", HowWatched.line(old))
        assertEquals("TV / laptop · With a group", HowWatched.line(w("where" to "home", "with" to "group")))
        assertEquals("Cinema · Locked in · Alone", HowWatched.line(w("setup" to "cinema", "focus" to "locked_in", "with" to "alone")))
        assertEquals(null, HowWatched.line(w()))
    }

    /** A watch holding every removed field still loads, round-trips unchanged, and reads as Where / With. */
    @Test fun oldFieldsLoadAndRoundTrip() {
        val w = Watch.fromJson(JSONObject(v015))
        val again = Watch.fromJson(w.toJson())
        assertEquals(w, again)
        assertEquals(mapOf("overall" to 77, "engagement" to 90, "memorable" to 85), again.scores)
        assertEquals(listOf("blown_away", "tired", "demanding", "a_cinema", "m"), listOf(again.wanted, again.energy, again.effort, again.bestWith, again.mood))
        assertEquals(WatchPlace.TV_LAPTOP, HowWatched.place(again)) // a 4K OLED TV at Grandma's
        assertEquals(WatchCompany.SOMEONE, HowWatched.company(again)) // a partner
        // The old notes still show, read-only: the state of mind (the chip-picked "wanted" isn't a note).
        assertEquals("Going in tired · m", oldNotes(again))
        assertEquals("Going in tired · m · Wanted to see the sequel", oldNotes(again.copy(wanted = "to see the sequel")))
        // And Export still carries every stored field.
        val title = Title(id = "wd:Q1", kind = Kind.MOVIE, name = "One")
        val e = Export.json(listOf(title), listOf(again), Settings(), 0, "0.93.16").getJSONArray("watches").getJSONObject(0)
        listOf("context", "wanted", "energy", "effort", "bestWith", "mood").forEach { assertTrue(it, e.has(it)) }
    }

    @Test fun entryWords() {
        val today = java.time.LocalDate.of(2026, 12, 25)
        val w = Watch(titleId = "x", day = today.toEpochDay(), context = mapOf("setup" to "tv_laptop", "focus" to "locked_in", "with" to "alone"))
        assertEquals("Friday\n25 December", EntryWords.day(w, today))
        assertEquals("Thursday\n20 November 2025", EntryWords.day(w.copy(day = java.time.LocalDate.of(2025, 11, 20).toEpochDay()), today))
        assertEquals("Date unknown", EntryWords.day(w.copy(day = 0, precision = Precision.UNKNOWN), today))
        assertEquals(null, EntryWords.day(w.copy(watching = true), today))
        assertEquals("On the TV or laptop, locked in, alone", EntryWords.how(w))
        val film = Title("wd:1", Kind.MOVIE, "Dune", 2021)
        val two = listOf(w.copy(id = "b"), w.copy(id = "a"))
        assertEquals(listOf("Rewatch", "First watch"), EntryWords.others(film, two) { it.id == "b" })
        assertEquals(2, EntryWords.others(film, two) { true }.count { it.contains("25 Dec") }) // two rewatches: their days
        assertEquals("Going in tired", EntryWords.how(w.copy(context = emptyMap(), energy = "tired")))
        assertEquals(null, EntryWords.how(w.copy(context = emptyMap())))
    }

    // ---------- chapters v1: these three tests ----------

    @Test fun chaptersCoverTheirDays() {
        val c = Chapter(id = "c", name = "Waiting", from = 100, to = 110)
        fun on(d: Long, p: Precision = Precision.DAY) = Watch(id = "w$d", titleId = "t", day = d, precision = p)
        assertEquals(listOf(false, true, true, false), listOf(99L, 100L, 110L, 111L).map { c.covers(on(it)) })
        assertTrue(c.copy(to = null).covers(on(5_000))); assertFalse(c.covers(on(105, Precision.YEAR)))
        assertEquals(listOf("w110", "w100"), Chapters.watches(c, listOf(on(100), on(110), on(111), on(105).copy(watching = true))).map { it.id })
        assertEquals(listOf(c, c.copy(to = null, deleted = true)), Chapters.read(Chapters.text(listOf(c, c.copy(to = null, deleted = true)))))
        val d = java.time.LocalDate.of(2026, 11, 10).toEpochDay()
        assertEquals("10 Nov – 1 Dec 2026", Chapters.dates(c.copy(from = d, to = d + 21))); assertEquals("10 Nov 2026 – now", Chapters.dates(c.copy(from = d, to = null)))
        assertEquals("10 Nov 2026 – 9 Jan 2027", Chapters.dates(c.copy(from = d, to = d + 60)))
    }

    @Test fun chaptersAskOnceAMonth() {
        val day = 24L * 3600 * 1000
        val c = Chapter(id = "c", name = "Waiting", from = 0, createdAt = 0)
        assertEquals(null, Chapters.due(listOf(c), 29 * day)); assertEquals("c", Chapters.due(listOf(c), 31 * day)?.id)
        assertEquals(null, Chapters.due(listOf(c.copy(askedAt = 20 * day)), 31 * day)); assertEquals(null, Chapters.due(listOf(c.copy(to = 9)), 99 * day))
    }

    /** Two phones, one file: each one's newer copy wins, and nothing either wrote is lost. */
    @Test fun chaptersMerge() {
        val a = Chapter(id = "a", name = "Mine", from = 1, createdAt = 1, updatedAt = 10)
        val b = Chapter(id = "b", name = "Theirs", from = 2, createdAt = 1, updatedAt = 5)
        assertEquals(setOf(a, b), Chapters.merged(listOf(a, b.copy(name = "Old", updatedAt = 1)), listOf(b)).toSet())
        assertEquals(listOf(b.copy(deleted = true, updatedAt = 9)), Chapters.merged(listOf(b), listOf(b.copy(deleted = true, updatedAt = 9))))
    }

    // ---------- speech test v1: this test ----------

    @Test fun speechTestPicks() {
        Parakeet.listener = null
        try {
            SpeechTest.seed()
            SpeechTest.start("a"); assertTrue(SpeechTest.waiting("a")); assertTrue(SpeechTest.takes("a"))
            SpeechTest.google("a", "a funny review"); assertEquals(null, SpeechTest.ready("a")); assertTrue(SpeechTest.waiting("a"))
            SpeechTest.parakeet("a", "A dummy review."); assertFalse(SpeechTest.waiting("a")); assertFalse(SpeechTest.takes("a"))
            assertEquals(setOf("a funny review", "A dummy review."), SpeechTest.ready("a")!!.shown().map { it.second }.toSet())
            assertEquals("A dummy review.", SpeechTest.pick("a", SpeechTest.Pick.PARAKEET))
            assertEquals(null, SpeechTest.pick("a", SpeechTest.Pick.PARAKEET)) // once
            // The same words with other commas: nothing to pick. Nothing from one of them: not counted.
            SpeechTest.start("b"); SpeechTest.parakeet("b", "Well, it was good."); SpeechTest.google("b", "well it was good"); assertEquals(null, SpeechTest.ready("b"))
            SpeechTest.start("c"); SpeechTest.google("c", "words"); SpeechTest.parakeet("c", ""); assertEquals(null, SpeechTest.ready("c"))
            assertEquals(SpeechTest.Tally(0, 1, 1), SpeechTest.tally)
            // An old note keeps its words on show while the two are written.
            SpeechTest.start("d", again = true); assertFalse(SpeechTest.waiting("d")); SpeechTest.drop("d"); assertFalse(SpeechTest.takes("d"))
        } finally { SpeechTest.seed() }
    }

    /** Energy and mood are two answers; an old "distracted" energy reads as a mood and moves there once touched. */
    @Test fun moodIsItsOwnAnswer() {
        val w = Watch(titleId = "x", energy = "fresh")
        assertEquals(null, HowWatched.mood(w))
        val worried = HowWatched.withMood(w, "worried")
        assertEquals("worried", HowWatched.mood(worried)); assertEquals("fresh", worried.energy)
        assertEquals("Going in fresh and worried", EntryWords.how(worried))
        assertEquals(worried, Watch.fromJson(worried.toJson()))
        assertEquals(null, HowWatched.mood(HowWatched.withMood(worried, null)))
        val old = Watch(titleId = "x", energy = "distracted")
        assertEquals("distracted", HowWatched.mood(old)); assertEquals("Going in distracted", EntryWords.how(old))
        val changed = HowWatched.withMood(old, "low")
        assertEquals("", changed.energy); assertEquals("Feeling low", EntryWords.how(changed))
        assertEquals("In a good mood", EntryWords.how(HowWatched.withMood(Watch(titleId = "x"), "good")))
        assertEquals("Going in tired and feeling low", EntryWords.how(changed.copy(energy = "tired")))
    }

    @Test fun exportShape() {
        val ws = Fixtures.watches + Watch(id = "gone", titleId = Fixtures.dunkirk.id, deleted = true)
        val o = Export.json(Fixtures.titles, ws, Settings(), 0, "0.16.0")
        assertEquals("rivedi-export", o.getString("schema"))
        assertEquals(2, o.getInt("schemaVersion"))
        val watches = o.getJSONArray("watches")
        assertEquals(Fixtures.watches.size, watches.length())
        val all = (0 until watches.length()).map { watches.getJSONObject(it) }
        val w1 = all.first { it.getString("id") == "w1" }
        assertEquals(94, w1.getInt("overall")); assertEquals(100, w1.getInt("memorable"))
        assertTrue(w1.isNull("overallRatedAt"))
        assertFalse(w1.has("tier")) // verdict tiers deleted in 0.40 (schema 2)
        assertFalse(o.has("tiers"))
        assertEquals("dark", w1.getJSONObject("context").getString("light"))
        // Interstellar: w0 (400 days ago) is the first watch, w1 the rewatch.
        assertEquals(2, w1.getInt("watchNumber")); assertTrue(w1.getBoolean("isRewatch"))
        assertEquals(1, all.first { it.getString("id") == "w0" }.getInt("watchNumber"))
        val dk = all.first { it.getString("id") == "w8" }
        assertTrue(dk.isNull("watchedAt")); assertEquals("UNKNOWN", dk.getString("datePrecision"))
        assertEquals("2019", all.first { it.getString("id") == "w7" }.getString("watchedAt"))
        val t = o.getJSONArray("titles").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.first { it.getString("id") == Fixtures.interstellar.id }
        assertEquals("tt0816692", t.getString("imdbId")); assertEquals("Q13417189", t.getString("wikidataQid"))
    }

    @Test fun resamplesTo16kMono() {
        val out = java.io.ByteArrayOutputStream()
        val rs = To16k(48_000, 2, { b, n -> out.write(b, 0, n) })
        // 48 kHz stereo: 6 frames (L, R) = 2 output samples, each the average of 3 frames of (L+R)/2.
        val pcm = java.nio.ByteBuffer.allocate(6 * 2 * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        listOf(100, 300, 100, 300, 100, 300, 1000, 1000, 2000, 2000, 3000, 3000).forEach { pcm.putShort(it.toShort()) }
        pcm.flip()
        rs.push(pcm)
        val r = java.nio.ByteBuffer.wrap(out.toByteArray()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(4, out.size())
        assertEquals(200, r.short.toInt())
        assertEquals(2000, r.short.toInt())
    }

    @Test fun showRuns() {
        val show = Title(id = "s", kind = Kind.TV, name = "S", year = 2022)
        assertEquals("2022", Fmt.years(show))
        assertEquals("2022\u00A0–\u00A0Present", Fmt.years(show.copy(ongoing = true)))
        assertEquals("2022\u00A0–\u00A0Present", Fmt.years(show.copy(ongoing = true), short = true))
        assertEquals("2008\u00A0–\u00A02013", Fmt.years(show.copy(year = 2008, endYear = 2013)))
        assertEquals("2008\u00A0–\u00A02013", Fmt.years(show.copy(year = 2008, endYear = 2013), short = true))
        assertEquals("1999\u00A0–\u00A02003", Fmt.years(show.copy(year = 1999, endYear = 2003), short = true))
        assertEquals("2019", Fmt.years(show.copy(year = 2019, endYear = 2019)))
        assertEquals("2014", Fmt.years(show.copy(kind = Kind.MOVIE, year = 2014, endYear = 2016)))
        val t = show.copy(endYear = 2025, ongoing = false)
        assertEquals(t, Title.fromJson(t.toJson()))
        val running = Maze.parseShow(JSONObject("""{"id":1,"name":"A","premiered":"2022-02-18","ended":null,"status":"Running"}"""))!!
        assertTrue(running.ongoing); assertEquals(null, running.endYear)
        val ended = Maze.parseShow(JSONObject("""{"id":2,"name":"B","premiered":"2013-01-11","ended":"2016-05-20","status":"Ended"}"""))!!
        assertEquals(false, ended.ongoing); assertEquals(2016, ended.endYear)
        // 0.93.3: a show's average episode, TVmaze's averageRuntime first, else its runtime; nothing for null or 0.
        assertEquals(52, Maze.parseShow(JSONObject("""{"id":3,"name":"C","runtime":null,"averageRuntime":52}"""))!!.runtime)
        assertEquals(30, Maze.parseShow(JSONObject("""{"id":4,"name":"D","runtime":30,"averageRuntime":null}"""))!!.runtime)
        assertEquals(null, Maze.parseShow(JSONObject("""{"id":5,"name":"E","runtime":null,"averageRuntime":0}"""))!!.runtime)
        assertEquals("4 seasons · 50m episodes", Fmt.length(Title(id = "s", kind = Kind.TV, name = "S", seasons = 4, runtime = 50)))
        assertEquals("1h episodes", Fmt.length(Title(id = "s", kind = Kind.TV, name = "S", runtime = 60)))
        assertEquals("2h 49m", Fmt.length(Title(id = "f", kind = Kind.MOVIE, name = "F", runtime = 169)))
        assertEquals("4 seasons · 50m", Fmt.length(Title(id = "s", kind = Kind.TV, name = "S", seasons = 4, runtime = 50), short = true))
    }

    @Test fun pinnedComeFirst() {
        val ts = listOf(
            Title(id = "a", kind = Kind.MOVIE, name = "Alpha", watchlistAt = 2_000_000_000_000),
            Title(id = "b", kind = Kind.MOVIE, name = "Beta", watchlistAt = 2_000_000_000_001, pinnedAt = 5),
            Title(id = "c", kind = Kind.MOVIE, name = "Gamma", watchlistAt = 2_000_000_000_002, pinnedAt = 9),
        )
        // Pinned first when sorted by added, either way (0.93, 0.94.28); by IMDb they sit in their place.
        val s = sections(ts, ListSort.ADDED_NEW, java.time.LocalDate.of(2033, 5, 20))
        assertEquals("Pinned", s[0].first)
        assertEquals(listOf("c", "b"), s[0].second.map { it.id }) // most recently pinned on top
        assertEquals(listOf("a"), s.drop(1).flatMap { it.second }.map { it.id })
        assertEquals(listOf("No IMDb rating"), sections(ts, ListSort.IMDB).map { it.first })
        // Oldest first keeps them pinned too (0.94.28); the rest oldest first.
        val old = sections(ts, ListSort.ADDED_OLD, java.time.LocalDate.of(2033, 5, 20))
        assertEquals("Pinned", old[0].first)
        assertEquals(listOf("c", "b"), old[0].second.map { it.id })
        assertEquals(listOf("a"), old.drop(1).flatMap { it.second }.map { it.id })
        val t = ts[1]
        assertEquals(t, Title.fromJson(t.toJson()))
    }

    @Test fun watchlistSections() {
        val today = java.time.LocalDate.of(2026, 12, 8)
        fun at(y: Int, m: Int) = java.time.LocalDate.of(y, m, 3).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ts = listOf(
            Title(id = "a", kind = Kind.MOVIE, name = "Alpha", year = 1952, watchlistAt = at(2026, 12)),
            Title(id = "b", kind = Kind.MOVIE, name = "The Beta", year = 2017, watchlistAt = at(2026, 11)),
            Title(id = "c", kind = Kind.MOVIE, name = "Gamma", year = 2014, watchlistAt = at(2026, 3)),
            Title(id = "d", kind = Kind.MOVIE, name = "Delta", year = 2025, watchlistAt = at(2025, 6)),
        )
        assertEquals(
            listOf("December", "November", "March", "June 2025"),
            sections(ts, ListSort.ADDED_NEW, today).map { it.first },
        )
        assertEquals(
            listOf("June 2025", "March", "November", "December"),
            sections(ts, ListSort.ADDED_OLD, today).map { it.first },
        )
        // Without IMDb ratings, Top rated keeps titles alphabetical in one unheaded group.
        assertEquals(listOf("Alpha", "The Beta", "Delta", "Gamma"), sections(ts, ListSort.IMDB, today).single().second.map { it.name })
    }

    @Test fun releaseDatePrefersIndia() {
        fun st(time: String, place: String?, precision: Int = 11) = JSONObject().put("rank", "normal").put(
            "mainsnak", JSONObject().put("datavalue", JSONObject().put("value", JSONObject().put("time", time).put("precision", precision))),
        ).apply {
            if (place != null) put("qualifiers", JSONObject().put("P291", org.json.JSONArray().put(JSONObject().put("datavalue", JSONObject().put("value", JSONObject().put("id", place))))))
        }
        fun entity(vararg s: JSONObject) = JSONObject().put("claims", JSONObject().put("P577", org.json.JSONArray().apply { s.forEach { put(it) } }))
        val festival = st("+2026-09-02T00:00:00Z", null)
        val us = st("+2026-11-26T00:00:00Z", "Q30")
        val india = st("+2026-11-27T00:00:00Z", "Q668")
        assertEquals("2026-11-27", Extras.parse(entity(festival, us, india)).released)
        assertEquals("2026-11-26", Extras.parse(entity(festival, us)).released)
        assertEquals("2026-09-02", Extras.parse(entity(festival)).released)
        assertEquals("2014", Extras.parse(entity(st("+2014-00-00T00:00:00Z", null, 9))).released)

        val t = Title(id = "x", kind = Kind.MOVIE, name = "X", year = 2026, released = "2026-11-27")
        assertEquals("Out 27 Nov 2026", Story.releaseLine(t, java.time.LocalDate.of(2026, 12, 1).minusDays(10)))
        assertEquals("Released 27 Nov 2026", Story.releaseLine(t, java.time.LocalDate.of(2026, 12, 8)))
        assertEquals("First aired Jan 2008", Story.releaseLine(t.copy(kind = Kind.TV, released = "2008-01"), java.time.LocalDate.of(2026, 12, 8)))
    }

    @Test fun filtersCombine() {
        data class I(val kind: String, val genres: List<String>)
        val items = listOf(I("F", listOf("Drama")), I("F", listOf("Crime", "Drama")), I("S", listOf("Crime")), I("S", emptyList()))
        val keys: (I, String) -> Collection<String> = { i, f -> if (f == "kind") listOf(i.kind) else i.genres }
        assertEquals(4, items.narrow(emptyMap(), keys).size)
        assertEquals(3, items.narrow(mapOf("genre" to setOf("Drama", "Crime")), keys).size) // any within a facet
        assertEquals(1, items.narrow(mapOf("genre" to setOf("Crime"), "kind" to setOf("S")), keys).size) // all across
        assertEquals(4, items.narrow(mapOf("genre" to emptySet()), keys).size)
        // Counts apply the other facets, not this one, and keep a chosen option even at zero.
        val g = facetOf("genre", "Genre", items, mapOf("kind" to setOf("F"), "genre" to setOf("Sci-fi")), keys)
        assertEquals(mapOf("Drama" to 2, "Crime" to 1, "Sci-fi" to 0), g.options.associate { it.key to it.count })
        assertEquals(mapOf("x" to setOf("a")), emptyMap<String, Set<String>>().toggle("x", "a"))
        assertEquals(emptySet<String>(), mapOf("x" to setOf("a")).toggle("x", "a")["x"])
    }

    @Test fun searchIsForgiving() {
        assertTrue(matches("amelie", listOf("Amélie")))
        assertTrue(matches("eternal sun", listOf("Eternal Sunshine of the Spotless Mind")))
        assertTrue(matches("nolan dark", listOf("The Dark Knight", "Christopher Nolan")))
        assertTrue(matches("", listOf("x")))
        assertTrue(matches("spider-verse", listOf("Spider-Man: Into the Spider-Verse")))
        assertEquals(false, matches("heat", listOf("Whiplash", "Damien Chazelle")))
        assertEquals("G", initial("The Godfather"))
        assertEquals("#", initial("2001: A Space Odyssey"))
        assertEquals("A", initial("Amélie"))
        assertEquals("cafe noir 2", fold("  Café — NOIR!! 2 "))
        assertEquals("", fold("—"))
    }

    @Test fun lengthsAndDecades() {
        val f = Title(id = "f", kind = Kind.MOVIE, name = "F", runtime = 104)
        assertEquals(Length.SHORT, Length.of(f))
        assertEquals(Length.SHORT, Length.of(f.copy(runtime = 119)))
        assertEquals(Length.MID, Length.of(f.copy(runtime = 180)))
        assertEquals(Length.LONG, Length.of(f.copy(runtime = 181)))
        assertEquals(Length.UNKNOWN, Length.of(f.copy(runtime = null)))
        assertEquals(null, Length.of(f.copy(kind = Kind.TV)))
        assertEquals("1990s", decade(1999))
    }

    @Test fun exploreNarrowsYourLibrary() {
        val film = Title(id = "a", kind = Kind.MOVIE, name = "Heat", runtime = 170, genres = listOf("crime film"), watchlistAt = 5)
        val short = Title(id = "b", kind = Kind.MOVIE, name = "Paddington", runtime = 95, genres = listOf("comedy film"), watchlistAt = 9, pinnedAt = 1)
        val show = Title(id = "c", kind = Kind.TV, name = "The Wire", genres = listOf("crime drama"))
        val gone = Title(id = "d", kind = Kind.MOVIE, name = "Not saved", runtime = 90)
        val seen = Watch(id = "w", titleId = "c", scores = mapOf("overall" to 92))
        val going = Watch(id = "x", titleId = "a", watching = true)
        val lib = library(listOf(film, short, show, gone), listOf(seen, going), "overall")
        // Never-saved titles stay out; a show you're still watching isn't seen; pinned leads the unseen.
        assertEquals(listOf("b", "a", "c"), lib.map { it.title.id })
        assertEquals(listOf(false, false, true), lib.map { it.seen })
        assertEquals(92, lib.last().score)
        // Tonight is unseen only, in your order.
        val tonight = unseen(lib)
        assertEquals(listOf("b", "a"), explore(tonight, emptySet()).map { it.title.id })
        assertEquals(listOf("a"), explore(tonight, setOf("Crime")).map { it.title.id })
        // Time you have: Paddington is under 2h, Heat is 2–3h, nothing is over 3h; a show always fits.
        assertEquals(listOf("b", "c"), explore(lib, emptySet(), TimeFit.UNDER_2H).map { it.title.id })
        assertEquals(listOf("a", "c"), explore(lib, emptySet(), TimeFit.TWO_TO_3H).map { it.title.id })
        assertEquals(listOf("c"), explore(lib, emptySet(), TimeFit.OVER_3H).map { it.title.id })
        assertFalse(TimeFit.UNDER_2H.fits(null)); assertTrue(TimeFit.ANY.fits(null))
        // 0.94.18: shows by episode length, about 30m (under 40) or about 1h (40 and up); films untouched by it.
        assertTrue(EpisodeFit.HALF.fits(22)); assertTrue(EpisodeFit.HALF.fits(39)); assertFalse(EpisodeFit.HALF.fits(40))
        assertTrue(EpisodeFit.HOUR.fits(40)); assertTrue(EpisodeFit.HOUR.fits(58)); assertFalse(EpisodeFit.HOUR.fits(null))
        assertTrue(EpisodeFit.ANY.fits(null))
        run {
            val d = java.time.LocalDate.of(2020, 1, 1)
            val sit = Found(Title(id = "s1", kind = Kind.TV, name = "Sitcom", runtime = 22, released = d.toString()), false, null, null)
            val drama = Found(Title(id = "s2", kind = Kind.TV, name = "Drama", runtime = 55, released = d.toString()), false, null, null)
            val film = Found(Title(id = "f", kind = Kind.MOVIE, name = "Film", runtime = 150, released = d.toString()), false, null, null)
            val shows = listOf(sit, drama, film)
            assertEquals(listOf("s1"), explore(shows, emptySet(), kind = Kind.TV, episode = EpisodeFit.HALF).map { it.title.id })
            assertEquals(listOf("s2"), explore(shows, emptySet(), kind = Kind.TV, episode = EpisodeFit.HOUR).map { it.title.id })
            assertEquals(listOf("f"), explore(shows, emptySet(), kind = Kind.MOVIE, episode = EpisodeFit.HOUR).map { it.title.id })
        }
        // Tonight opens on the Watchlist's list, and Reset goes back to it.
        ExplorePrefs.opened(Kind.TV); assertEquals(Kind.TV, ExplorePrefs.kind)
        ExplorePrefs.kind = Kind.MOVIE; ExplorePrefs.reset(); assertEquals(Kind.TV, ExplorePrefs.kind)
        ExplorePrefs.opened(Kind.MOVIE); assertEquals(Kind.MOVIE, ExplorePrefs.kind)
        assertEquals(listOf("c"), explore(lib, emptySet(), query = "wire").map { it.title.id })
        assertEquals(listOf("b", "a"), explore(lib, emptySet(), kind = Kind.MOVIE).map { it.title.id })
        assertEquals(listOf("c"), explore(lib, emptySet(), kind = Kind.TV).map { it.title.id })
    }

    @Test fun moodsGetThePurestPoster() {
        fun t(id: String, vararg g: String) = Title(id = id, kind = Kind.MOVIE, name = id, poster = "p/$id", genres = g.toList())
        fun cover(lib: List<Title>, mood: String) = moods(lib.map { Found(it, false, null) }).first { it.genre == mood }.cover?.id
        // Drama: "c" is Drama alone, purer than "b" (Drama, Crime) and "a" (Drama, Crime, Thriller).
        val a = t("a", "drama film", "crime film", "thriller film")
        val b = t("b", "drama film", "crime film")
        val c = t("c", "drama film")
        val m = moods(listOf(a, b, c).map { Found(it, false, null) })
        assertEquals(listOf("Drama", "Crime", "Thriller"), m.map { it.genre })
        assertEquals(listOf(3, 2, 1), m.map { it.count })
        assertEquals("c", m[0].cover?.id)
        // Crime: "b" fits (one other genre); "a" doesn't (Crime isn't first and it has two others).
        assertEquals("b", m[1].cover?.id)
        // Thriller: only "a", which is mostly something else, so a plain tile.
        assertEquals(null, m[2].cover)
        // First-listed beats fewer genres.
        assertEquals("first", cover(listOf(t("few", "comedy film", "crime film"), t("first", "crime film", "drama film", "war film")), "Crime"))
        // Animation never fronts another mood unless nothing else fits; it does front Animation.
        val toon = t("toon", "animated film", "comedy film")
        val live = t("live", "comedy film", "drama film")
        assertEquals("live", cover(listOf(toon, live), "Comedy"))
        assertEquals("toon", cover(listOf(toon), "Comedy"))
        assertEquals("toon", cover(listOf(toon, live), "Animation"))
        // Different titles for different moods: a title fronts one mood; the next fitting one takes the other.
        val m2 = moods(listOf(t("x", "crime film"), t("y", "crime film", "drama film"), t("z", "drama film")).map { Found(it, false, null) })
        assertEquals(m2.size, m2.mapNotNull { it.cover?.id }.distinct().size)
        // No poster at all: plain tile.
        assertEquals(null, cover(listOf(t("np", "drama film").copy(poster = "")), "Drama"))
    }

    @Test fun scrubberMarks() {
        val m = Marks()
        m.add(3, "Dec 2026"); m.add(10, "Nov 2026"); m.add(20, "2019")
        assertEquals("Dec 2026", m.at(0))
        assertEquals("Dec 2026", m.at(9))
        assertEquals("Nov 2026", m.at(10))
        assertEquals("2019", m.at(500))
        assertEquals(null, Marks().at(4))
    }

    @Test fun rewatchesInOnePassMatchOneByOne() {
        for (seed in listOf({ Fixtures.seed() }, { Fixtures.seedBig() })) {
            seed()
            val slow = Store.diary().filter { Store.isRewatch(it) }.map { it.id }.toSet()
            assertEquals(slow, Store.rewatchIds())
            assertTrue(slow.isNotEmpty())
        }
    }

    /**
     * The browsing screens' work for a big journal: 3,000 titles, 6,000 watches with long transcripts. Everything
     * that runs when the journal changes, and everything that runs per keystroke, must stay well clear of a frame.
     */
    @Test fun scalesToThousands() {
        val genres = listOf("Drama", "Crime", "Thriller", "Science Fiction", "Comedy", "Romance", "Horror", "Animation", "War", "Mystery")
        val rnd = java.util.Random(7)
        val titles = (0 until 3000).map { i ->
            Title(id = "t$i", kind = if (i % 7 == 0) Kind.TV else Kind.MOVIE, name = "Film number $i the ${genres[i % 10]}", year = 1930 + i % 96,
                credit = "Director ${i % 400}", runtime = 80 + i % 120, genres = listOf(genres[i % 10], genres[(i / 10) % 10]),
                watchlistAt = if (i % 3 == 0) 2_000_000_000_000L + i else null)
        }
        val note = "Thought about the score and the way the third act lands; the cinematography carried the quiet parts. ".repeat(20)
        val start = java.time.LocalDate.of(2010, 1, 1).toEpochDay()
        val watches = (0 until 6000).map { i ->
            Watch(id = "w$i", titleId = "t${rnd.nextInt(3000)}", day = start + rnd.nextInt(6000),
                scores = mapOf("overall" to 50 + i % 50), context = mapOf("company" to "alone", "screen" to "laptop"), thoughts = note, createdAt = i.toLong())
        }
        Store.seed(titles, watches)
        fun <T> time(label: String, f: () -> T): Pair<T, Long> {
            val t0 = System.nanoTime(); val r = f(); val ms = (System.nanoTime() - t0) / 1_000_000
            println("scale: $label ${ms}ms"); return r to ms
        }
        val (diary, a) = time("diary") { Store.diary() }
        val (rw, b) = time("rewatches") { Store.rewatchIds() }
        val (keys, c) = time("facet keys") { diaryFacetKeys(diary, Store::title) }
        assertTrue(rw.isNotEmpty())
        val (hay, d) = time("search index") { diary.associate { it.id to haystack(diaryText(it, Store.title(it.titleId))) } }
        val keyOf: (Watch, String) -> Collection<String> = { w, f -> keys[w.id]?.get(f).orEmpty() }
        val picks = mapOf("genre" to setOf("Crime"), "rating" to setOf("HIGH"))
        val (_, e) = time("facets") { listOf("kind", "rating", "year", "genre").map { facetOf(it, it, diary, picks, keyOf) } }
        val (hits, f) = time("keystroke") { val q = Query("third act"); diary.narrow(picks, keyOf).filter { q.hits(hay[it.id]!!) } }
        assertTrue(hits.isNotEmpty())
        val (_, g) = time("diary groups") { groupDiary(diary) }
        val (_, h) = time("ranking") { groupByRating(diary, "overall") }
        val (_, i) = time("watchlist sections") { sections(Store.watchlist(), ListSort.ADDED_NEW) }
        // Generous for a shared CI runner; a phone is in the same league as one.
        assertTrue("per keystroke took ${f}ms", f < 150)
        // Built off the main thread (DiaryScreen), so only a loose bound: it mustn't take long enough to notice.
        assertTrue("search index took ${d}ms", d < 2000)
        assertTrue("on change took ${a + b + c + d + e + g + h + i}ms", a + b + c + d + e + g + h + i < 4000)
    }

    @Test fun genresFoldIntoAShortList() {
        assertEquals(listOf("Comedy", "Drama"), Genres.of("Comedy drama"))
        assertEquals(listOf("Action", "Thriller"), Genres.of("Action thriller"))
        assertEquals(listOf("Comedy", "Romance"), Genres.of("Romantic comedy"))
        assertEquals(listOf("Sci-fi"), Genres.of("Science fiction"))
        assertEquals(listOf("Sci-fi"), Genres.of("science fiction film"))
        assertEquals(listOf("History"), Genres.of("Biographical"))
        assertEquals(listOf("Drama"), Genres.of("Coming-of-age"))
        assertEquals(listOf("Action"), Genres.of("Superhero"))
        assertEquals(listOf("Sport"), Genres.of("Boxing"))
        assertEquals(listOf("Comedy", "Crime"), Genres.of("Black comedy").plus(Genres.of("Crime drama")).filter { it != "Drama" })
        assertEquals(emptyList<String>(), Genres.of("Flashback"))
        assertEquals(emptyList<String>(), Genres.of("Epic"))
        assertEquals(listOf("War"), Genres.of("War"))
        assertEquals(emptyList<String>(), Genres.of("Software"))
        val t = Title(id = "x", kind = Kind.MOVIE, name = "X", genres = listOf("Comedy drama", "Drama", "Flashback"))
        assertEquals(listOf("Comedy", "Drama"), Genres.of(t))
        assertTrue(Genres.ALL.containsAll(listOf("Comedy", "Drama", "Sci-fi")))
    }

    @Test fun rankingByScoreBands() {
        val d = java.time.LocalDate.of(2026, 12, 1).toEpochDay()
        val ws = listOf(
            Watch(id = "a", titleId = "a", day = d, scores = mapOf("overall" to 70)),
            Watch(id = "b", titleId = "b", day = d, scores = mapOf("overall" to 85)),
            Watch(id = "c", titleId = "c", day = d, scores = mapOf("overall" to 95)),
            Watch(id = "d", titleId = "d", day = d),
            Watch(id = "e", titleId = "e", day = d, scores = mapOf("overall" to 64)),
        )
        val g = groupByRating(ws, "overall")
        assertEquals(listOf("Goated", "Great", "Worth it", "Not for me", "Unrated"), g.map { it.first })
        assertEquals(listOf("c"), g[0].second.map { it.id })
        // The owner's bands (0.94.67): 9+ Goated, 8+ Great, 7.5+ Good, 7+ Worth it, under 7 Not for me.
        assertEquals(Band.GOAT, Band.of(100)); assertEquals(Band.GOAT, Band.of(90)); assertEquals(Band.TOP, Band.of(89))
        assertEquals(Band.TOP, Band.of(80)); assertEquals(Band.HIGH, Band.of(79)); assertEquals(Band.HIGH, Band.of(75))
        assertEquals(Band.MID, Band.of(74)); assertEquals(Band.MID, Band.of(70)); assertEquals(Band.LOW, Band.of(69))
        assertEquals("Not for me", Band.of(10).label); assertEquals("Worth it", Band.of(72).label); assertEquals(Band.NONE, Band.of(null))
    }

    @Test fun compactFacts() {
        // One column of years: shows show their first year too, whatever their seasons or status.
        val show = Title(id = "s", kind = Kind.TV, name = "S", year = 2013, endYear = 2016, seasons = 4)
        assertEquals("2013", Fmt.compactFacts(show))
        assertEquals("2013", Fmt.compactFacts(show.copy(seasons = null, ongoing = true)))
        assertEquals("1972", Fmt.compactFacts(Title(id = "f", kind = Kind.MOVIE, name = "F", year = 1972)))
        assertEquals("", Fmt.compactFacts(Title(id = "f", kind = Kind.MOVIE, name = "F")))
    }

    @Test fun linesGroupByFilm() {
        val a = Title(id = "wd:Q1", kind = Kind.MOVIE, name = "A", lines = listOf(Line(id = "1", text = "x", createdAt = 1), Line(id = "2", text = "y", createdAt = 9)))
        val b = Title(id = "wd:Q2", kind = Kind.MOVIE, name = "B", lines = listOf(Line(id = "3", text = "z", createdAt = 5)))
        val all = listOf(a, b).flatMap { t -> t.lines.map { t to it } }
        // The film you added to last comes first, with its count.
        assertEquals(listOf("wd:Q1" to 2, "wd:Q2" to 1), linesByFilm(all).map { it.first.id to it.second })
    }

    @Test fun linesRoundTripAndSurviveRefresh() {
        val t = Title(id = "wd:Q1", kind = Kind.MOVIE, name = "Interstellar", lines = listOf(Line(id = "a", text = "Do not go gentle", who = "Brand", createdAt = 5)))
        val back = Title.fromJson(t.toJson())
        assertEquals(t.lines, back.lines)
        // Older titles have no lines.
        assertEquals(emptyList<Line>(), Title.fromJson(t.toJson().apply { remove("lines") }).lines)
        // A details refresh (a fresh Title from the network) keeps the lines you kept.
        Store.seed(listOf(t), emptyList())
        Store.putTitle(t.copy(lines = emptyList(), runtime = 169))
        assertEquals(1, Store.title("wd:Q1")!!.lines.size)
        Store.saveLine("wd:Q1", Line(id = "b", text = "Second", createdAt = 9))
        assertEquals(listOf("b", "a"), Store.lines().map { it.second.id })
        Store.deleteLine("wd:Q1", "a")
        assertEquals(listOf("b"), Store.title("wd:Q1")!!.lines.map { it.id })
    }

    @Test fun criticsSortTheList() {
        val a = Title(id = "a", kind = Kind.MOVIE, name = "A", scores = listOf(Score("Metacritic", "100"), Score("Rotten Tomatoes", "97%")))
        val b = Title(id = "b", kind = Kind.MOVIE, name = "B", scores = listOf(Score("Metacritic", "79/100")))
        val c = Title(id = "c", kind = Kind.MOVIE, name = "C")
        assertEquals(100, Critics.meta(a)); assertEquals(79, Critics.meta(b)); assertEquals(97, Critics.tomatoes(a)); assertEquals(null, Critics.meta(c))
        // Top rated is IMDb alone (0.41); titles without a rating go last.
        Imdb.seed(mapOf("tt1" to "8.1", "tt2" to "7.0"))
        val ia = a.copy(imdb = "tt1"); val ib = b.copy(imdb = "tt2")
        assertEquals(listOf("a", "b", "c"), sorted(listOf(c, ib, ia), ListSort.IMDB).map { it.id })
        Imdb.seed(emptyMap())
        // 0.94.30: three plain rows, in this order; saved names never change.
        assertEquals(listOf("ADDED_NEW", "ADDED_OLD", "IMDB"), ListSort.entries.map { it.name })
        assertEquals(listOf("Newest added", "Oldest added", "IMDb rating"), ListSort.entries.map { it.label })
        assertEquals(null, ListSort.entries.firstOrNull { it.name == "YEAR_NEW" })
        // IMDb bands, as the Diary's (0.94.67: 8.6 Great, 7.0 Worth it).
        Imdb.seed(mapOf("tt1" to "8.6", "tt2" to "7.0"))
        assertEquals(listOf("Great", "Worth it", "No IMDb rating"), sections(listOf(c, ib.copy(imdb = "tt2"), a.copy(imdb = "tt1")), ListSort.IMDB).map { it.first })
        Imdb.seed(emptyMap())
    }

    @Test fun whyRoundTrips() {
        val w = Watch(id = "w", titleId = "t", thoughts = "Loved it", why = "The score carries the last hour")
        val back = Watch.fromJson(w.toJson())
        assertEquals("The score carries the last hour", back.why)
        // Older journals have no "why": it reads as empty, nothing else changes.
        val old = w.toJson().apply { remove("why") }
        assertEquals("", Watch.fromJson(old).why)
        assertEquals("Loved it", Watch.fromJson(old).thoughts)
    }

    @Test fun watchlistWaiting() {
        val today = java.time.LocalDate.of(2026, 12, 10)
        fun at(d: java.time.LocalDate) = d.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("On your watchlist since today", Fmt.waiting(at(today), today))
        assertEquals("On your watchlist since 3 December", Fmt.waiting(at(java.time.LocalDate.of(2026, 12, 3)), today))
        assertEquals("On your watchlist since 1 March · 9 months", Fmt.waiting(at(java.time.LocalDate.of(2026, 3, 1)), today))
        assertEquals("On your watchlist since 1 June 2025 · a year and a half", Fmt.waiting(at(java.time.LocalDate.of(2025, 6, 1)), today))
        assertEquals("On your watchlist since 1 January 2023 · 3 years", Fmt.waiting(at(java.time.LocalDate.of(2023, 1, 1)), today))
    }

    // ---------- 0.40: Rewind, lines in the log, Advanced ----------

    @Test fun rewindOnThisDay() {
        val today = java.time.LocalDate.of(2026, 12, 11)
        fun w(id: String, date: java.time.LocalDate, p: Precision = Precision.DAY, watching: Boolean = false) =
            Watch(id = id, titleId = "t", day = date.toEpochDay(), precision = p, watching = watching)
        val ws = listOf(
            w("a", today.minusYears(1)), w("b", today.minusYears(3)), w("now", today),
            w("yr", java.time.LocalDate.of(2024, 1, 1), Precision.YEAR), w("on", today.minusYears(2), watching = true),
            w("near", today.minusYears(1).plusDays(2)),
        )
        val d = Rewind.onThisDay(ws, today)
        assertTrue(d.exact)
        assertEquals(listOf("a", "b"), d.watches.map { it.id }) // this year, year-only and in-progress don't count
        // Nothing on the day: falls back to the same week in earlier years.
        val week = Rewind.onThisDay(ws.filter { it.id == "near" || it.id == "now" }, today)
        assertFalse(week.exact)
        assertEquals(listOf("near"), week.watches.map { it.id })
        assertEquals("A year ago", Rewind.yearsAgo(ws[0], today)); assertEquals("3 years ago", Rewind.yearsAgo(ws[1], today))
        // 29 Feb in a leap year lands on 28 Feb, still within the week of 1 March.
        val leap = Rewind.onThisDay(listOf(w("leap", java.time.LocalDate.of(2024, 2, 29))), java.time.LocalDate.of(2026, 3, 1))
        assertFalse(leap.exact); assertEquals(listOf("leap"), leap.watches.map { it.id })
    }

    @Test fun rewindNumbers() {
        val f = Title(id = "f", kind = Kind.MOVIE, name = "F", runtime = 150, genres = listOf("Drama"))
        val g = Title(id = "g", kind = Kind.MOVIE, name = "G", runtime = 90, genres = listOf("War film"))
        val s = Title(id = "s", kind = Kind.TV, name = "S", runtime = 50, genres = listOf("Drama"))
        val day = java.time.LocalDate.of(2026, 3, 5).toEpochDay()
        val ws = listOf(
            Watch(id = "1", titleId = "f", day = day), Watch(id = "2", titleId = "f", day = day + 40),
            Watch(id = "3", titleId = "g", day = day - 400), Watch(id = "4", titleId = "s", day = day + 1),
            Watch(id = "5", titleId = "s", day = day, watching = true),
        )
        val n = Rewind.numbers(ws, listOf(f, g, s).associateBy { it.id }, setOf("2"))
        assertEquals(2, n.films); assertEquals(1, n.shows) // a show counts as a show (0.81)
        assertEquals((150 * 2 + 90) / 60, n.filmHours)
        assertEquals(0, n.showHours) // no episode counts known
        assertEquals(1, n.rewatches)
        assertEquals(listOf(2026 to 3, 2025 to 1), n.byYear)
        assertEquals(listOf("Drama", "War"), n.topGenres)
        assertEquals(java.time.YearMonth.of(2026, 3) to 2, n.busiest)
    }

    @Test fun spokenLines() {
        fun said(seg: String) = SPOKEN_LINE.find(seg)?.groupValues?.get(1)?.replace(END_QUOTE, "")
        assertEquals("I'm the one who knocks", said("Quote I'm the one who knocks"))
        assertEquals("do not go gentle", said("quote, do not go gentle end quote"))
        assertEquals("we were here", said("QUOTE: we were here unquote"))
        assertEquals(null, said("the quote about the sea was great"))
        assertEquals(null, said("quoted everywhere"))
    }

    @Test fun lineKeepsItsWatch() {
        val l = Line(id = "l", text = "x", watchId = "w9")
        assertEquals("w9", Line.fromJson(l.toJson()).watchId)
        assertFalse(Line(id = "m", text = "y").toJson().has("watchId"))
        assertEquals("", Line.fromJson(JSONObject("""{"id":"o","text":"old"}""")).watchId)
    }

    @Test fun theHeadlineIsOverall() {
        assertEquals("overall", Settings().headline?.id)
        // Old files with a verdict still read.
        assertEquals(77, Watch.fromJson(JSONObject(v015)).scores["overall"])
    }

    // ---------- 0.41: the Diary's card slot ----------

    @Test fun spotlightPicksPendingThenMemory() {
        val today = java.time.LocalDate.of(2026, 12, 11)
        fun w(id: String, daysAgo: Long, scores: Map<String, Int> = emptyMap(), watching: Boolean = false, memos: List<Memo> = emptyList()) =
            Watch(id = id, titleId = "t$id", day = today.minusDays(daysAgo).toEpochDay(), scores = scores, watching = watching, memos = memos)
        val basic = Settings()
        val adv = basic // Memorable is asked for every watch since 0.93.16 (no Advanced switch).
        // A recent watch with no score: rate it.
        val unrated = w("u", 3)
        assertEquals("rate:u", Spotlight.pick(listOf(unrated), basic, today, emptySet())?.key)
        // Rated, and Advanced on: Memorable a few days later comes first.
        val rated = w("r", 3, mapOf("overall" to 80))
        assertEquals("memorable:r", Spotlight.pick(listOf(rated), adv, today, emptySet())?.key)
        assertEquals(null, Spotlight.pick(listOf(w("fresh", 1, mapOf("overall" to 80))), adv, today, emptySet())) // too soon for Memorable
        // Old ones aren't pending.
        assertEquals(null, Spotlight.pick(listOf(w("old", 30)), basic, today, emptySet()))
        // A show still on lives on the Watching shelf (0.76), never in the card slot.
        val on = w("s", 20, watching = true)
        assertEquals(null, Spotlight.pick(listOf(on), basic, today, emptySet()))
        // Then a memory (one with a memo first), then a line, then nothing.
        val memo = w("m", 365 * 2L + 0, memos = listOf(Memo("a.ogg", 42_000, 0)), scores = mapOf("overall" to 90))
        val plain = w("p", 365L, scores = mapOf("overall" to 70))
        val both = listOf(on, plain.copy(day = today.minusYears(1).toEpochDay()), memo.copy(day = today.minusYears(2).toEpochDay()))
        val m = Spotlight.pick(both, basic, today, setOf("watching:s"))
        assertTrue(m is Spot.Memory); assertEquals("m", (m as Spot.Memory).w.id); assertTrue(m.exact)
        val line = Title(id = "l", kind = Kind.MOVIE, name = "L") to Line(id = "q", text = "Hi")
        assertTrue(Spotlight.pick(emptyList(), basic, today, emptySet(), listOf(line)) is Spot.KeptLine)
        assertEquals(null, Spotlight.pick(emptyList(), basic, today, emptySet()))
        assertEquals("yesterday", Spotlight.ago(1)); assertEquals("3 days ago", Spotlight.ago(3))
        val d = java.time.LocalDate.of(2026, 12, 12)
        assertEquals("Today", Spotlight.since(d, d)); assertEquals("Yesterday", Spotlight.since(d.minusDays(1), d))
        assertEquals("3d", Spotlight.since(d.minusDays(3), d)); assertEquals("2w", Spotlight.since(d.minusDays(15), d))
        assertEquals("3mo", Spotlight.since(d.minusMonths(3), d)); assertEquals("2y", Spotlight.since(d.minusYears(2), d))
        assertEquals("S2", Spotlight.season(Watch(titleId = "x", seasons = listOf(2))))
    }

    /** The year line and Rewind count alike: a title once, however often you watched it that year. */
    @Test fun yearCountsTitlesOnce() {
        val film = Title("f", Kind.MOVIE, "Heat", 1995); val show = Title("s", Kind.TV, "Dark", 2017, seasons = 3)
        fun on(id: String, t: Title, m: Int, y: Int = 2026) = Watch(id = id, titleId = t.id, day = java.time.LocalDate.of(y, m, 3).toEpochDay())
        val watches = listOf(on("a", film, 2), on("b", film, 9), on("c", film, 5, 2025), on("d", show, 3).copy(seasons = listOf(1)), on("e", show, 6).copy(seasons = listOf(2)))
        Store.seed(listOf(film, show), watches)
        assertEquals(1, Store.countThisYear(Kind.MOVIE, 2026)); assertEquals(1, Store.countThisYear(Kind.TV, 2026))
        val n = Rewind.numbers(watches.filter { it.year == 2026 }, Store.titles, emptySet())
        assertEquals(n.films to n.shows, Store.countThisYear(Kind.MOVIE, 2026) to Store.countThisYear(Kind.TV, 2026))
    }

    @Test fun diaryYearLine() {
        assertEquals("14 films in 2026", yearLine(14, 0, 2026))
        assertEquals("1 film · 3 shows in 2026", yearLine(1, 3, 2026))
        assertEquals("1 show in 2026", yearLine(0, 1, 2026))
        assertEquals(null, yearLine(0, 0, 2026))
    }

    // ---------- 0.44: memos keep their wave and words ----------

    @Test fun waveBars() {
        assertEquals(emptyList<Int>(), Waves.bars(emptyList()))
        val b = Waves.bars(List(480) { if (it in 200..240) 0.8f else 0.1f }, 48)
        assertEquals(48, b.size)
        assertEquals(100, b.max()) // scaled to the memo's own loudest
        assertTrue(b.min() >= 8) // silence is a line, not nothing
        assertEquals(3, Waves.bars(listOf(0.1f, 0.2f, 0.3f), 48).size) // never more bars than samples
    }

    @Test fun memoKeepsWaveAndTranscript() {
        val m = Memo("a.ogg", 42_000, 5, wave = listOf(8, 50, 100), transcript = "The silence in space.")
        assertEquals(m, Memo.fromJson(m.toJson()))
        val old = Memo.fromJson(JSONObject("""{"file":"b.ogg","durationMs":1,"createdAt":2}"""))
        assertEquals(emptyList<Int>(), old.wave); assertEquals("", old.transcript)
        assertFalse(Memo("c.ogg", 1, 2).toJson().has("wave"))
    }

    // ---------- Said: each note's own words ----------

    private fun note(file: String, words: String) = Memo(file, 1_000, 1, transcript = words)

    @Test fun saidSplitsOldThoughts() {
        // As saved until 1.1.4: every note's words in one text, a full stop between them, typing before and after.
        val a = note("a", "The whole time we are rooting for him. As"); val b = note("b", "I watched it with mom")
        val p = Said.split("Typed first. The whole time we are rooting for him. As. I watched it with mom. Typed last", listOf(a, b))
        assertEquals(mapOf("a" to a.transcript, "b" to b.transcript), p.spoken)
        assertEquals("Typed first.\n\nTyped last", p.typed)
        assertEquals(Said.Parts("Only typed.\n\nTwo paragraphs", emptyMap()), Said.split("Only typed.\n\nTwo paragraphs", listOf(Memo("x", 1, 1))))
    }

    @Test fun saidRoundTrips() {
        val memos = listOf(note("a", "It was good"), note("b", "It was good"), note("c", "Mom didn't like it.\n\nNot at all."), Memo("d", 1, 1))
        val whole = Said.whole("It was good, typed", memos)
        assertEquals("It was good, typed\n\nIt was good\n\nIt was good\n\nMom didn't like it.\n\nNot at all.", whole)
        val p = Said.split(whole, memos)
        assertEquals("It was good, typed", p.typed)
        assertEquals(memos.filter { it.transcript.isNotEmpty() }.associate { it.file to it.transcript }, p.spoken)
        assertEquals("", Said.split(Said.whole("", memos), memos).typed)
    }

    @Test fun saidKeepsHandCorrections() {
        // Corrected in Thoughts back when that was the only place: the corrected words are the note's.
        val m = note("a", "I have come to a conclusion that edivers actually insane by the end of it")
        val p = Said.split("I have come to a conclusion that Teddy was actually insane by the end of it", listOf(m))
        assertEquals("", p.typed); assertEquals("I have come to a conclusion that Teddy was actually insane by the end of it", p.spoken["a"])
        // Never in Thoughts: its own, tidied. Mixed into more typing: left there, never shown twice.
        assertEquals("The organ does it", Said.split("Something else", listOf(note("a", "um the the organ does it"))).spoken["a"])
        val mixed = "I loved the ending and the light on the water and everything the film does with silence before it"
        val q = Said.split(mixed, listOf(note("a", "I loved the ending")))
        assertEquals("I loved the ending", q.spoken["a"]); assertEquals("and the light on the water and everything the film does with silence before it", q.typed)
        val r = Said.split(mixed, listOf(note("a", "loved ending I the")))
        assertTrue(r.spoken.isEmpty()); assertEquals(mixed, r.typed)
        assertEquals(mixed, Said.whole(r.typed, listOf(note("a", "loved ending I the")), setOf("a")))
    }

    @Test fun saidPutsOneNotesWords() {
        val w = Watch(id = "w", titleId = "t", thoughts = "Typed. It was good. Late", memos = listOf(note("a", "It was good"), Memo("b", 1, 1), note("c", "Late")))
        val p = Said.put(w, "b", "New words.")
        assertEquals("Typed.\n\nIt was good\n\nNew words.\n\nLate", p.thoughts)
        assertEquals(listOf("It was good", "New words.", "Late"), p.memos.map { it.transcript })
    }

    @Test fun piecesCutInTheQuiet() {
        val rate = 1_000
        // 60 s of sound with a half-second pause at 20 s and at 41 s.
        val pcm = ShortArray(60 * rate) { i -> if (i in 20_000 until 20_500 || i in 41_000 until 41_500) 3 else if (i % 2 == 0) 4000 else -4000 }
        val cut = Pieces.cut(pcm, rate)
        assertEquals(3, cut.size); assertEquals(0, cut.first().first); assertEquals(pcm.size - 1, cut.last().last)
        assertTrue(cut[1].first in 20_000..20_500); assertTrue(cut[2].first in 41_000..41_500)
        cut.zipWithNext { a, b -> assertEquals(a.last + 1, b.first) }
        assertTrue(cut.all { it.last - it.first < Pieces.MAX_S * rate })
        assertEquals(listOf(0 until 500), Pieces.cut(ShortArray(500), rate)); assertTrue(Pieces.cut(ShortArray(0), rate).isEmpty())
    }

    @Test fun unpacksTheModel() {
        val big = ByteArray(200_000) { (it * 31).toByte() }
        fun entry(name: String, b: ByteArray, type: Char = '0') = ByteArray(512).also { h ->
            name.toByteArray().copyInto(h); "%011o".format(b.size).toByteArray().copyInto(h, 124); h[156] = type.code.toByte()
        } + b + ByteArray((512 - b.size % 512) % 512)
        val tar = entry("m/", ByteArray(0), '5') + entry("m/big.onnx", big) + entry("m/skip.wav", ByteArray(700)) + entry("m/tokens.txt", "a 0".toByteArray()) + ByteArray(1024)
        val zip = java.io.ByteArrayOutputStream().also { o -> org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream(o).use { it.write(tar) } }.toByteArray()
        val dir = java.nio.file.Files.createTempDirectory("t").toFile()
        val sha = TarBz2.unpack(zip.inputStream(), dir, setOf("big.onnx", "tokens.txt"))
        assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest(zip).joinToString("") { "%02x".format(it) }, sha)
        assertEquals(setOf("big.onnx", "tokens.txt"), dir.list()!!.toSet())
        assertTrue(big.contentEquals(java.io.File(dir, "big.onnx").readBytes())); assertEquals("a 0", java.io.File(dir, "tokens.txt").readText())
        dir.deleteRecursively()
    }

    @Test fun saidJoinsPauses() {
        fun all(vararg p: String) = p.fold("") { a, b -> Said.join(a, b) }
        // A pause isn't the end of a sentence.
        assertEquals("As he did like he did surprise his feelings of his wife. And I just feel betrayed", all("as", "he did", "like he did surprise his feelings of his wife", "and I just feel betrayed"))
        assertEquals("This movie the way it was made is because the main turning points", all("this movie the way it was made is because", "the main turning points"))
        // The recognizer's own punctuation is kept as it is.
        assertEquals("It was loud. Too loud? No, I think, it was fine.", all("It was loud.", "Too loud?", "No, I think,", "it was fine."))
        assertEquals("And I liked it", all("and", "I liked it")); assertEquals("Fine", all("fine", "um", " "))
    }

    // ---------- 0.45: insights ----------

    private fun ins(titles: List<Title>, ws: List<Watch>, imdb: Map<String, Double> = emptyMap(), watchlist: List<Title> = emptyList(), span: Span = Span.ALL, today: java.time.LocalDate = java.time.LocalDate.of(2026, 12, 11)) =
        InsightInput(ws.sortedByDescending { it.day }, titles.associateBy { it.id }, "overall", { t -> imdb[t.id] }, watchlist, emptySet(), today, span)

    private fun film(id: String, vararg g: String, credit: String = "", year: Int? = 2010, runtime: Int? = 120) =
        Title(id = id, kind = Kind.MOVIE, name = id.uppercase(), genres = g.toList(), credit = credit, year = year, runtime = runtime)

    private fun seen(t: Title, score: Int?, daysAgo: Long = 10, thoughts: String = "", mem: Int? = null, id: String = "w" + t.id) =
        Watch(id = id, titleId = t.id, day = java.time.LocalDate.of(2026, 12, 11).minusDays(daysAgo).toEpochDay(),
            scores = listOfNotNull(score?.let { "overall" to it }, mem?.let { "memorable" to it }).toMap(), thoughts = thoughts)

    @Test fun peopleSplitCredits() {
        assertEquals(listOf("Joel Coen", "Ethan Coen"), Insights.people("Joel Coen and Ethan Coen"))
        assertEquals(listOf("Christian Linke", "Alex Yee"), Insights.people("Christian Linke, Alex Yee"))
    }

    @Test fun hotTakes() {
        val ts = (1..6).map { film("t$it") }
        val ws = ts.mapIndexed { i, t -> seen(t, listOf(85, 70, 72, 74, 60, 80)[i]) }
        val imdb = mapOf("t1" to 7.0, "t2" to 7.1, "t3" to 7.2, "t4" to 7.3, "t5" to 8.4, "t6" to 7.9)
        val h = Insights.hotTakes(ins(ts, ws, imdb))!!
        assertEquals("Everyone loved it, you didn't: T5, 6.0 to IMDb's 8.4.", h.sentence)
        assertEquals(null, Insights.hotTakes(ins(ts, ws, imdb.filterKeys { it != "t6" && it != "t5" }))) // under 5 with IMDb
    }

    /** Memorable isn't a rescore (0.93.17): nothing compares it with Overall. */
    @Test fun memorableIsNoRescore() {
        val ts = (1..3).map { film("g$it") }
        val ws = listOf(seen(ts[0], 75, mem = 87), seen(ts[1], 80, mem = 82), seen(ts[2], 70, mem = 71))
        assertEquals(null, Insights.changedMind(ins(ts, ws)))
    }

    @Test fun wordsSkipFillerAndTitles() {
        val ts = (1..5).map { film("w$it") }
        val ws = ts.mapIndexed { i, t -> seen(t, 80, thoughts = "The score was haunting and really beautiful. W${i + 1} is just a film, the ending haunting.") }
        val w = Insights.words(ins(ts, ws))!!
        assertTrue(w.sentence, w.sentence.startsWith("Your most-used word is “haunting” (10 times)"))
        val chart = w.chart as Chart.Words
        assertFalse(chart.words.any { it.first in setOf("the", "really", "just", "film", "w1") })
    }

    @Test fun watchlistInsight() {
        // Watchlist: 5 waiting, growing faster than watched.
        val at = java.time.LocalDate.of(2026, 3, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val list = (1..5).map { film("q$it").copy(watchlistAt = at + it) }
        val wl = Insights.watchlist(ins(list, emptyList(), watchlist = list))!!
        assertTrue(wl.sentence, wl.sentence.startsWith("Your watchlist is growing faster than you watch it: 5 added, 0 watched from it."))
        assertTrue(wl.sentence.contains("Q1 has waited longest"))
    }

    // ---------- 0.94.51: the new Rewind ----------

    @Test fun rewindGlance() {
        val ts = (1..4).map { film("y$it", "drama film", runtime = 120) }
        val show = Title(id = "sh", kind = Kind.TV, name = "SH")
        val old = film("old")
        val ws = listOf(seen(ts[0], 80, daysAgo = 5), seen(ts[1], 80, daysAgo = 40), seen(ts[2], 80, daysAgo = 42), seen(show, null, daysAgo = 6),
            seen(old, 80, daysAgo = 400))
        val all = ts + show + old
        // Dec, Nov and Oct have one each: this month is the biggest yet (a tie counts).
        val g = RewindStats.glance(ins(all, ws, span = Span.YEAR))!!
        assertEquals(3, g.films); assertEquals(1, g.shows); assertEquals(6, g.hours); assertEquals(0, g.rewatches)
        assertEquals(12, g.bars.size); assertEquals(11, g.hot); assertEquals(2, g.bars[11])
        assertEquals("December is your biggest month yet.", g.sentence)
        // Every watch this year is a stick, oldest first, the show with no score too.
        assertEquals(listOf(80, 80, null, 80), g.sticks.map { it.score }); assertEquals(java.time.Month.OCTOBER, g.sticks.first().month)
        assertEquals(0, g.goated)
        // Too many to tell apart: none, and the months are drawn.
        val lots = (0..RewindStats.MAX_STICKS).map { seen(ts[0], 95, daysAgo = it % 300L, id = "lot$it") }
        assertEquals(0, RewindStats.glance(ins(all, lots, span = Span.YEAR))!!.sticks.size)
        // One more in October makes it the biggest.
        val more = ws + seen(ts[3], 80, daysAgo = 41) + seen(ts[3], 80, daysAgo = 44, id = "wy4b")
        assertEquals("October was your biggest month: 3 watches.", RewindStats.glance(ins(all, more, span = Span.YEAR))!!.sentence)
        // All time: one bar a year, now last; rewatches as the store counts them.
        val a = RewindStats.glance(InsightInput(ws.sortedByDescending { it.day }, all.associateBy { it.id }, "overall", { null }, emptyList(), setOf("wy1"), java.time.LocalDate.of(2026, 12, 11), Span.ALL))!!
        assertEquals(4, a.films); assertEquals(1, a.rewatches)
        assertEquals(listOf("’25", "’26"), a.labels); assertEquals(listOf(1, 4), a.bars); assertEquals(1, a.hot)
        assertEquals("2026 is your biggest year yet.", a.sentence)
        assertEquals(null, RewindStats.glance(ins(emptyList(), emptyList())))
    }

    @Test fun rewindTasteCountsBands() {
        val ts = (1..7).map { film("b$it") }
        val ws = ts.mapIndexed { i, t -> seen(t, listOf(95, 85, 82, 75, 65, 50, null)[i]) }
        val taste = RewindStats.taste(ins(ts, ws))!!
        assertEquals(listOf(Band.GOAT to 1, Band.TOP to 2, Band.HIGH to 1, Band.MID to 0, Band.LOW to 2), taste.bands) // unrated left out
        assertEquals(6, taste.rated)
        assertEquals(listOf(1, 2, 1, 0, 2), taste.names.map { it.size }); assertEquals(ts[1].name, taste.names[1].first())
        assertEquals("Most of what you've watched was Good or better.", taste.phrase.text)
        assertEquals("Good", taste.phrase.word)
        val goat = ts.take(5).mapIndexed { i, t -> seen(t, listOf(95, 92, 91, 90, 60)[i]) }
        assertEquals("Most of your year was Goated.", RewindStats.taste(ins(ts, goat, span = Span.YEAR))!!.phrase.text)
        // Four rated isn't enough, and last year's watch isn't this year's.
        assertEquals(null, RewindStats.taste(ins(ts, ws.take(4))))
        val year = ws.take(4) + seen(ts[4], 80, daysAgo = 400)
        assertEquals(null, RewindStats.taste(ins(ts, year, span = Span.YEAR)))
        assertEquals("8+", RewindStats.range(Band.TOP)); assertEquals("9+", RewindStats.range(Band.GOAT)); assertEquals("7.5+", RewindStats.range(Band.HIGH)); assertEquals("under 7", RewindStats.range(Band.LOW))
    }

    /** The front page: one plain line for each page, and nothing it can't say. */
    @Test fun rewindFacts() {
        val ts = (1..7).map { film("b$it", "drama film") }
        val ws = ts.mapIndexed { i, t -> seen(t, listOf(95, 85, 82, 75, 65, 50, null)[i]) }
        val input = ins(ts, ws, imdb = ts.associate { it.id to 9.0 })
        val f = RewindData.of(input).facts
        // The taste card has the four best, so the lines take the next films.
        assertEquals(listOf("b1" to 95, "b2" to 85, "b3" to 82, "b4" to 75).map { (n, sc) -> ts.first { it.name == n || it.id.endsWith(n) }.id to sc }, RewindStats.taste(input)!!.best)
        assertEquals(RewindFact("crowd", "Harsher", "Than IMDb", "5 of 6", listOf(ts[5].id, ts[4].id, ts[3].id)), f.taste.last())
        assertEquals(listOf(ts[4].id, ts[0].id, ts[1].id), f.taste.first().posters) // led by one the card doesn't have
        assertEquals(emptyList<RewindFact>(), f.habits) // the rhythm has a card of its own
        assertTrue(f.taste.any { it.id == "genre" && it.value == "Drama" && it.figure == "7" })
        assertEquals(RewindFacts(emptyList(), emptyList()), RewindData.of(ins(emptyList(), emptyList())).facts)
    }

    @Test fun rewindTiles() {
        val a = film("a", "drama film", credit = "Christopher Nolan", year = 2010, runtime = 160)
        val b = film("b", "drama film", credit = "Christopher Nolan", year = 2012, runtime = 160)
        val c = film("c", "drama film", year = 2015, runtime = 160)
        val d = film("d", "drama film", year = 2011, runtime = 110)
        val e = film("e", "science fiction film", year = 1999, runtime = 110)
        val f = film("f", "science fiction film", year = 1998, runtime = 110)
        val ts = listOf(a, b, c, d, e, f)
        val ws = ts.zip(listOf(90, 85, 70, 80, 60, 50)).map { (t, sc) -> seen(t, sc) }
        val tiles = RewindStats.tiles(ins(ts, ws)).associateBy { it.id }
        assertEquals(listOf("genre", "director", "runtime", "decade"), RewindStats.tiles(ins(ts, ws)).map { it.id })
        assertEquals("Drama" to "4 films · 3 at 8+", tiles.getValue("genre").let { it.value to it.sub })
        assertEquals("Christopher Nolan" to "2 films, all 8+", tiles.getValue("director").let { it.value to it.sub })
        assertEquals("2h 30m or longer" to "2 of 3 at 8+", tiles.getValue("runtime").let { it.value to it.sub })
        assertEquals("The 2010s" to "4 films · then the 1990s", tiles.getValue("decade").let { it.value to it.sub })
        // One Nolan isn't a director to speak of; two runtime groups are needed to name a sweet spot.
        val fewer = RewindStats.tiles(ins(ts.drop(1), ws.drop(1))).map { it.id }
        assertEquals(listOf("genre", "decade"), fewer)
    }

    @Test fun rewindSetups() {
        fun at(t: Title, sc: Int, place: String) = seen(t, sc).copy(context = mapOf(HowWatched.SETUP to place))
        val ts = (1..8).map { film("p$it") }
        val ws = listOf(at(ts[0], 90, "cinema"), at(ts[1], 85, "cinema"), at(ts[2], 82, "cinema"),
            at(ts[3], 85, "tv_laptop"), at(ts[4], 70, "tv_laptop"), at(ts[5], 60, "tv_laptop"), at(ts[6], 50, "tv_laptop"),
            at(ts[7], 95, "phone"))
        val s = RewindStats.setups(ins(ts, ws))!!
        assertEquals(listOf(WatchPlace.CINEMA, WatchPlace.TV_LAPTOP), s.rows.map { it.place }) // one on the phone isn't enough
        assertEquals(3 to 3, s.rows[0].great to s.rows[0].rated); assertEquals(1 to 4, s.rows[1].great to s.rows[1].rated)
        assertEquals("Your best nights are at the cinema: 3 of 3 were 8+.", s.phrase.text)
        assertEquals(false, s.even)
        assertEquals(RewindFact("setups", "Cinema", "Best place", "3 of 3", ts.take(3).map { it.id }), RewindData.of(ins(ts, ws)).facts.habits.first())
        assertEquals(null, RewindStats.setups(ins(ts, ws.take(3) + ws.last())))
    }

    @Test fun talkInWords() {
        assertEquals("40 sec", Fmt.talk(40_000))
        assertEquals("6 min", Fmt.talk(6 * 60_000L + 10_000))
        assertEquals("1h 12m", Fmt.talk(72 * 60_000L))
        assertEquals("2h", Fmt.talk(120 * 60_000L))
    }

    // ---------- 0.94.55: rhythm, watchlist, voice ----------

    @Test fun rewindRunsAndMedians() {
        assertEquals(5L to 8L, RewindStats.longestRun(listOf(1L, 2, 3, 5, 6, 7, 8, 10)))
        assertEquals(4L to 5L, RewindStats.longestRun(listOf(1L, 2, 4, 5))) // a tie: the latest
        assertEquals(null, RewindStats.longestRun(listOf(1L, 3, 5)))
        val today = java.time.LocalDate.of(2026, 12, 11)
        fun d(m: Int, day: Int, y: Int = 2026) = java.time.LocalDate.of(y, m, day)
        assertEquals("6 days, 3\u20138 Dec", RewindStats.runText(d(12, 3), d(12, 8), today))
        assertEquals("4 days, 29 Nov \u2013 2 Dec", RewindStats.runText(d(11, 29), d(12, 2), today))
        assertEquals("2 days, 3\u20134 Jan 2025", RewindStats.runText(d(1, 3, 2025), d(1, 4, 2025), today))
        assertEquals(3L, RewindStats.median(listOf(5L, 1, 3)))
        assertEquals(3L, RewindStats.median(listOf(1L, 2, 3, 10))) // 2.5, rounded
        assertEquals(null, RewindStats.median(emptyList()))
    }

    @Test fun rewindRhythm() {
        val ts = (1..12).map { film("h$it") }
        // Six Saturdays, three days in a row (Tue to Thu this week), three more spread out. 11 Dec 2026 is a Friday.
        val ago = listOf(6L, 13, 20, 27, 34, 41, 1, 2, 3, 50, 60, 70)
        val ws = ts.mapIndexed { k, t -> seen(t, 80, daysAgo = ago[k]) }
        val r = RewindStats.rhythm(ins(ts, ws, span = Span.YEAR))!!
        // The whole year (0.94.82): from the Monday on or before 1 January to the week of 31 December.
        assertEquals(53, r.weeks)
        assertEquals(java.time.LocalDate.of(2025, 12, 29), r.start)
        assertEquals(java.time.LocalDate.of(2026, 12, 31).toEpochDay(), r.to)
        assertEquals("Jan \u2013 Dec", r.range)
        assertEquals("3 days, 8\u201310 Dec", r.run)
        assertEquals(6, r.weekdays[5]); assertEquals(5, r.top)
        assertEquals("Saturdays are for films.", r.sentence)
        assertEquals(1, r.counts[java.time.LocalDate.of(2026, 12, 5).toEpochDay()])
        // Saturday and Sunday level at the top: the weekend, with no one day in coral.
        val sundays = listOf(5L, 12, 19, 26, 33, 40).mapIndexed { k, a -> seen(film("s$k"), 80, daysAgo = a, id = "su$k") }
        val weekend = RewindStats.rhythm(ins(ts + (0..5).map { film("s$it") }, ws + sundays, span = Span.YEAR))!!
        assertEquals("Weekends are for films.", weekend.sentence); assertEquals(null, weekend.top)
        assertEquals(52, RewindStats.rhythm(ins(ts, ws, span = Span.ALL))!!.weeks)
        // Under ten dated watches: the heatmap, but no weekday sentence. Under five: nothing.
        val few = RewindStats.rhythm(ins(ts, ws.take(6), span = Span.YEAR))!!
        assertEquals(null, few.sentence); assertTrue(few.weekdays.isEmpty())
        assertEquals(null, RewindStats.rhythm(ins(ts, ws.take(4))))
        // Early in the year the heatmap starts at 1 January, not in last year.
        val jan = (1..5).map { Watch(id = "j$it", titleId = ts[it].id, day = java.time.LocalDate.of(2026, 1, it + 5).toEpochDay()) }
        val early = RewindStats.rhythm(ins(ts, jan, span = Span.YEAR, today = java.time.LocalDate.of(2026, 2, 3)))!!
        assertEquals(java.time.LocalDate.of(2025, 12, 29), early.start)
        assertEquals(java.time.LocalDate.of(2026, 1, 1).toEpochDay(), early.from)
        assertEquals(53, early.weeks)
    }

    @Test fun rewindWatchlist() {
        fun ms(d: java.time.LocalDate) = d.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun d(y: Int, m: Int, day: Int) = java.time.LocalDate.of(y, m, day)
        val a = film("wa").copy(watchlistAt = ms(d(2026, 3, 1)))
        val b = film("wb").copy(watchlistAt = ms(d(2025, 6, 1)))
        val c = film("wc"); val e = film("we"); val f = film("wf")
        val ws = listOf( // all watched 1 Dec 2026
            seen(c, 80).copy(listedAt = ms(d(2026, 11, 1))),
            seen(e, 80).copy(listedAt = ms(d(2026, 11, 21))),
            seen(f, 80).copy(listedAt = ms(d(2026, 9, 12))),
        )
        val w = RewindStats.watchlist(ins(listOf(a, b, c, e, f), ws, watchlist = listOf(a, b), span = Span.YEAR))!!
        assertEquals(4, w.added) // b was added last year
        assertEquals(3, w.watched)
        assertEquals(30L, w.medianDays) // 10, 30 and 80 days
        assertEquals("wb", w.waiting?.id); assertEquals(listOf("wb", "wa"), w.longest.map { it.first.id })
        assertEquals(java.time.temporal.ChronoUnit.DAYS.between(d(2025, 6, 1), d(2026, 12, 11)), w.waitingDays)
        // The page starts with what you watched, and nothing on it says how much is left.
        val page = ins(listOf(a, b, c, e, f), ws, watchlist = listOf(a, b), span = Span.YEAR)
        val detail = RewindDetails.of(page, "watchlist")!!
        assertEquals("You've watched 3 films from your watchlist this year.", detail.phrase!!.text)
        assertEquals(listOf("Watched from it" to "usually after 30 days", RewindDetails.WAITING to "4 added"), detail.groups.map { it.heading to it.aside })
        val row = RewindData.of(page).facts.habits.first { it.id == "watchlist" }
        assertEquals("3", row.figure); assertEquals(setOf("wc", "we", "wf"), row.posters.toSet())
        // Nothing watched yet: no zero, and the films waiting longest.
        val none = ins((1..3).map { a.copy(id = "n$it") }, emptyList(), watchlist = (1..3).map { a.copy(id = "n$it") }, span = Span.YEAR)
        assertEquals("Nothing from your watchlist yet this year.", RewindDetails.of(none, "watchlist")!!.phrase!!.text)
        assertEquals("" to 3, RewindData.of(none).facts.habits.single().let { it.figure to it.posters.size })
        val two = RewindStats.watchlist(ins(listOf(a, c, e), ws.take(2), watchlist = listOf(a), span = Span.YEAR))!!
        assertEquals(null, two.medianDays) // a median wants three
        assertEquals(null, RewindStats.watchlist(ins(listOf(c), ws.take(1), span = Span.YEAR)))
    }

    @Test fun rewindKeyWords() {
        val none = emptySet<String>()
        val texts = listOf(
            "A slow burn that pays off." to none,
            "Another slow burn, gorgeous score." to none,
            "Gorgeous score and gorgeous light." to none,
            "Score again." to none,
        )
        // Phrases that come up in two watches count as one; their words then count only where they stood alone.
        assertEquals(listOf("gorgeous score" to 2, "slow burn" to 2), RewindStats.keyWords(texts))
        // A title's own words never count.
        assertEquals(emptyList<Pair<String, Int>>(), RewindStats.keyWords(listOf("Arrival arrival" to setOf("arrival"))))
    }

    @Test fun rewindVoice() {
        val ts = (1..4).map { film("v$it") }
        val ws = listOf(
            seen(ts[0], 80, thoughts = "haunting score, haunting light").copy(memos = listOf(Memo("a.ogg", 240_000, 0))),
            seen(ts[1], 80, thoughts = "a haunting ending").copy(memos = listOf(Memo("b.ogg", 120_000, 0), Memo("c.ogg", 30_000, 0))),
            seen(ts[2], 80, thoughts = "the light, the score"),
            seen(ts[3], 80, thoughts = "score"),
        )
        val v = RewindStats.voice(ins(ts, ws, span = Span.YEAR))!!
        assertEquals(390_000L, v.totalMs)
        assertEquals("You've talked about films for 7 min this year.", v.phrase!!.text)
        assertEquals("7 min", v.phrase!!.word)
        assertEquals("a.ogg", v.longest!!.second.file)
        assertEquals(listOf(240_000L, 150_000L), v.talked.map { it.ms }); assertEquals("b.ogg", v.talked[1].memo.file)
        assertEquals(listOf("haunting", "score", "light"), v.words.map { it.first })
        assertEquals(", all told.", RewindStats.voice(ins(ts, ws))!!.phrase!!.after)
        assertEquals(null, RewindStats.voice(ins(ts, ws.drop(2))))
    }

    // ---------- 0.94.60: detail pages ----------

    @Test fun rewindDetailChartAndShowAll() {
        // 0.94.70: a page of title groups leads with one bar per group; pages of counts and the crowd have none.
        fun g(h: String, n: Int, titles: Boolean = true) = RewindDetails.Group(h, rows = (1..n).map { RewindDetails.Row("$h$it", titleId = if (titles) "$h$it" else null) })
        fun page(vararg gs: RewindDetails.Group) = RewindDetails.Detail("genre", "Genres", null, gs.toList())
        assertEquals(listOf("Drama" to 7, "Comedy" to 2), RewindDetails.chart(page(g("Drama", 7), g("Comedy", 2))))
        assertEquals(emptyList<Pair<String, Int>>(), RewindDetails.chart(page(g("Drama", 7))))
        assertEquals(emptyList<Pair<String, Int>>(), RewindDetails.chart(page(g("Setup", 3, titles = false), g("With", 2, titles = false))))
        val crowd = page(g("Above", 2), g("Below", 2)).copy(points = listOf(RewindDetails.Point("a", "A", 9.0, 7.0)))
        assertEquals(emptyList<Pair<String, Int>>(), RewindDetails.chart(crowd))
        // The hottest takes: the widest gaps either way, never a small one.
        fun p(id: String, you: Double, imdb: Double) = RewindDetails.Point(id, id, you, imdb)
        val takes = crowd.copy(points = listOf(p("a", 9.0, 8.8), p("b", 6.0, 8.0), p("c", 9.0, 6.5), p("d", 8.0, 7.4)))
        assertEquals(listOf("c", "b", "d"), RewindDetails.takes(takes).map { it.titleId })
        assertEquals(6, RewindDetails.chart(page(*(1..8).map { g("G$it", it) }.toTypedArray())).size)
        // Five rows, then Show all; six show whole (one hidden row isn't worth a tap); opened, all of them.
        assertEquals(5, RewindDetails.shown(g("D", 12), open = false).size)
        assertEquals(12, RewindDetails.shown(g("D", 12), open = true).size)
        assertEquals(6, RewindDetails.shown(g("D", 6), open = false).size)
        assertEquals(3, RewindDetails.shown(g("D", 3), open = false).size)
    }

    /** A year that's over: worked out as of its last day, in the past tense, with nothing about now. Directors are all time. */
    @Test fun rewindPastYear() {
        val a = film("pa", "drama film", credit = "Christopher Nolan"); val b = film("pb", "drama film", credit = "Christopher Nolan"); val c = film("pc", "drama film")
        fun at(id: String, t: Title, y: Int, m: Int) = Watch(id = id, titleId = t.id, day = java.time.LocalDate.of(y, m, 3).toEpochDay(), scores = mapOf("overall" to 80))
        val ws = listOf(at("1", a, 2025, 3), at("2", c, 2025, 3), at("3", c, 2025, 7), at("4", b, 2026, 2))
        val src = InsightInput(ws.sortedByDescending { it.day }, listOf(a, b, c).associateBy { it.id }, "overall", { null }, emptyList(), setOf("3"), java.time.LocalDate.of(2025, 12, 31), Span.YEAR, past = true)
        val g = RewindStats.glance(src)!!
        assertEquals("March was your biggest month: 2 watches.", g.sentence); assertEquals(2, g.hot); assertEquals(2, g.films)
        val year = RewindDetails.of(src, "year")!!
        assertEquals(listOf("Your best", "Watched again", "Where it began"), year.groups.map { it.heading })
        assertEquals(listOf("3"), year.groups[1].rows.map { it.watchId })
        assertEquals("1", year.groups[2].rows.single().watchId)
        assertEquals(2, RewindDetails.of(src, "director")!!.groups.single().rows.size)
    }

    @Test fun rewindDetailBandsAndGroups() {
        val ts = listOf(
            film("a", "drama film", credit = "Christopher Nolan", year = 2014, runtime = 169),
            film("b", "drama film", credit = "Christopher Nolan", year = 2010, runtime = 148),
            film("c", "drama film", year = 2019, runtime = 132),
            film("d", "comedy film", year = 1994, runtime = 95),
            film("e", "drama film", year = 2017, runtime = 101),
            film("f", "comedy film", year = 1999, runtime = 88),
        )
        val ws = ts.mapIndexed { k, t -> seen(t, listOf(92, 88, 81, 75, 64, 50)[k], daysAgo = 10L + k) }
        val bands = RewindDetails.of(ins(ts, ws), "bands")!!
        assertEquals(listOf("Goated", "Great", "Good", "Not for me"), bands.groups.map { it.heading })
        assertEquals("2 films · 8+", bands.groups[1].aside)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), bands.groups.flatMap { g -> g.rows.map { it.rank } }) // one ranking, through every band
        assertEquals(listOf("B", "C"), bands.groups[1].rows.map { it.label })
        assertEquals(88, bands.groups[1].rows[0].score)
        val genre = RewindDetails.of(ins(ts, ws), "genre")!!
        assertEquals("Drama", genre.groups[0].heading)
        assertEquals("4 films · 3 at 8+", genre.groups[0].aside)
        assertEquals(listOf("A", "B", "C", "E"), genre.groups[0].rows.map { it.label }) // best first
        assertEquals(listOf("Christopher Nolan"), RewindDetails.of(ins(ts, ws), "director")!!.groups.map { it.heading })
        val decades = RewindDetails.of(ins(ts, ws), "decade")!!
        assertEquals(listOf("The 2010s", "The 1990s"), decades.groups.map { it.heading })
        assertEquals(listOf("Under 1h 40m", "1h 40m to 2h", "2h to 2h 30m", "2h 30m or longer"), RewindDetails.of(ins(ts, ws), "runtime")!!.groups.map { it.heading })
        assertEquals(null, RewindDetails.of(ins(ts, ws), "nope"))
    }

    @Test fun rewindCrowd() {
        val ts = (1..6).map { film("c$it") }
        val ws = ts.mapIndexed { k, t -> seen(t, listOf(91, 89, 70, 64, 80, 75)[k]) }
        val imdb = mapOf("c1" to 7.6, "c2" to 7.8, "c3" to 7.3, "c4" to 7.3, "c5" to 8.0, "c6" to 7.0)
        val d = RewindDetails.crowd(ins(ts, ws, imdb))!!
        assertEquals("You rate above IMDb on 3 of 6 films. Your hottest take: C1.", d.phrase!!.text)
        assertEquals("c1", d.hot)
        assertEquals(listOf("C1", "C2", "C6"), d.groups[0].rows.map { it.label })
        assertEquals("+1.5", d.groups[0].rows[0].delta)
        assertEquals("IMDb 7.6", d.groups[0].rows[0].sub)
        assertEquals(listOf("C4", "C3"), d.groups[1].rows.map { it.label }) // C5 is level with the crowd
        assertEquals("\u22120.9", d.groups[1].rows[0].delta)
        assertEquals(6, d.points.size)
        assertEquals(null, RewindDetails.crowd(ins(ts, ws.take(4), imdb)))
        // 0.94.77: shows count too, and the sentence says "titles" once both are in.
        val arcane = Title(id = "arc", kind = Kind.TV, name = "Arcane")
        val mixed = RewindDetails.crowd(ins(ts + arcane, ws + seen(arcane, 100), imdb + ("arc" to 9.0)))!!
        assertEquals(7, mixed.points.size)
        assertTrue(mixed.phrase!!.text.startsWith("You rate above IMDb on 4 of 7 titles."))
        assertEquals("Arcane", mixed.groups[0].rows.first { it.titleId == "arc" }.label)
        assertEquals("+2.0", RewindDetails.signed(2.0))
        assertEquals("+0.0", RewindDetails.signed(0.01))
    }

    @Test fun rewindDetailCounts() {
        fun at(t: Title, sc: Int, place: String, focus: String) = seen(t, sc).copy(context = mapOf(HowWatched.SETUP to place, HowWatched.FOCUS to focus))
        val ts = (1..4).map { film("s$it") }
        val ws = listOf(at(ts[0], 90, "cinema", "locked_in"), at(ts[1], 70, "cinema", "half"), at(ts[2], 85, "phone", "locked_in"), at(ts[3], 60, "phone", "half"))
        val d = RewindDetails.of(ins(ts, ws), "setups")!!
        assertEquals(listOf("Setup", "Attention"), d.groups.map { it.heading })
        assertEquals("1 of 2 at 8+", d.groups[0].rows[0].value)
        assertEquals(listOf("Locked in", "Half-watching"), d.groups[1].rows.map { it.label })
        assertEquals("2 of 2 at 8+", d.groups[1].rows[0].value)
        // Rhythm: the streaks, the seven weekdays and the months that have watches.
        val hs = (1..12).map { film("h$it") }
        val ago = listOf(6L, 13, 20, 27, 34, 41, 1, 2, 3, 50, 60, 70)
        val r = RewindDetails.of(ins(hs, hs.mapIndexed { k, t -> seen(t, 80, daysAgo = ago[k]) }), "rhythm")!!
        assertEquals(listOf("Streaks", "Weekdays", "Months"), r.groups.map { it.heading })
        assertEquals("3 days, 8\u201310 Dec", r.groups[0].rows[0].value)
        assertEquals("6 watches", r.groups[1].rows[5].value)
        assertEquals(listOf("December", "November", "October").sorted(), r.groups[2].rows.map { it.label }.sorted())
    }

    // ---------- 0.94.63: the Lines feed ----------

    @Test fun lineStarRoundTrips() {
        val l = Line(id = "s", text = "Hi", createdAt = 5L, starredAt = 1_765_000_000_000L)
        assertEquals(l, Line.fromJson(l.toJson()))
        val plain = Line(id = "p", text = "Hi", createdAt = 5L)
        assertFalse(plain.toJson().has("starredAt"))
        assertEquals(null, Line.fromJson(plain.toJson()).starredAt)
    }

    @Test fun linesFeedSections() {
        val utc = java.time.ZoneOffset.UTC
        fun ms(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).atStartOfDay(utc).toInstant().toEpochMilli()
        val a = film("a"); val b = film("b")
        val all = listOf(
            a to Line(id = "1", text = "one", who = "Cooper", createdAt = ms(2026, 12, 15)),
            b to Line(id = "2", text = "two", createdAt = ms(2026, 12, 2)),
            a to Line(id = "3", text = "three", createdAt = ms(2026, 11, 20), starredAt = 10L),
            b to Line(id = "4", text = "four", createdAt = ms(2025, 11, 3)),
            a to Line(id = "5", text = "five", createdAt = ms(2026, 10, 1), starredAt = 20L),
        )
        val today = java.time.LocalDate.of(2026, 12, 15)
        val s = LinesFeed.sections(all, today, utc)
        assertEquals(listOf(null, "December", "November 2025"), s.map { it.heading })
        assertEquals(listOf("5", "3"), s[0].lines.map { it.second.id }) // most recently starred first, out of their months
        assertEquals(listOf("1", "2"), s[1].lines.map { it.second.id })
        assertEquals("15 Dec", LinesFeed.day(all[0].second, today, utc))
        assertEquals("3 Nov 2025", LinesFeed.day(all[3].second, today, utc))
        assertEquals(listOf("1"), LinesFeed.matching(all, "cooper").map { it.second.id })
        assertEquals(listOf("2", "4"), LinesFeed.matching(all, "B").map { it.second.id })
        assertEquals(5, LinesFeed.matching(all, " ").size)
    }

    /** The Diary's line of the day: two days in three a starred one, the third any; the same one all day. */
    @Test fun lineOfTheDay() {
        val a = film("a")
        val pool = (1..6).map { a to Line(id = "l$it", text = "t$it", starredAt = if (it == 4) 1L else null) }
        val none = pool.map { it.first to it.second.copy(starredAt = null) }
        val days = (0L until 9L).map { LinesFeed.ofDay(pool, it)!!.second.id }
        assertEquals(6, days.count { it == "l4" } - days.filterIndexed { i, _ -> i % 3 == 0 }.count { it == "l4" })
        assertEquals(none.sortedBy { it.second.id }[2], LinesFeed.ofDay(none, 2))
        assertEquals(null, LinesFeed.ofDay(emptyList(), 1))
    }

    /** An entry shows the lines kept with it, and loose ones only when it's the film's one watch. */
    @Test fun linesOnTheirEntry() {
        val t = film("a").copy(lines = listOf(Line(id = "1", text = "x", watchId = "w", createdAt = 2), Line(id = "2", text = "y", createdAt = 1), Line(id = "3", text = "z", watchId = "other")))
        val w = Watch(id = "w", titleId = t.id, day = 0)
        assertEquals(listOf("2", "1"), KeepLine.of(w, t, only = true).map { it.id })
        assertEquals(listOf("1"), KeepLine.of(w, t, only = false).map { it.id })
    }

    @Test fun loggingKeepsWhenItWasListed() {
        val t = film("x").copy(watchlistAt = 1_700_000_000_000)
        Store.seed(listOf(t), emptyList())
        Store.saveWatch(Watch(id = "lx", titleId = "x"))
        assertEquals(1_700_000_000_000, Store.watches.single().listedAt)
        assertEquals(1_700_000_000_000, Watch.fromJson(Store.watches.single().toJson()).listedAt)
    }

    @Test fun yearRecap() {
        val ts = (1..6).map { film("r$it", "drama film", runtime = 120) }
        val ws = ts.mapIndexed { i, t -> seen(t, listOf(85, 70, 72, 74, 60, 92)[i], thoughts = "haunting score, haunting light") } +
            seen(film("old"), 99, daysAgo = 400)
        val all = ts + film("old")
        val imdb = mapOf("r1" to 7.0, "r2" to 7.1, "r3" to 7.2, "r4" to 7.3, "r5" to 8.4, "r6" to 7.9)
        val r = Insights.recap(ws.sortedByDescending { it.day }, all.associateBy { it.id }, "overall", { imdb[it.id] }, 2026)
        assertEquals(6, r.films); assertEquals(0, r.shows); assertEquals(12, r.hours)
        assertEquals("r6", r.top?.first?.id); assertEquals(9.2, r.top!!.second, 0.001) // last year's 9.9 isn't this year's
        assertEquals("R5", r.hotTake?.label)
        assertEquals("haunting", r.word)
        assertEquals(null, r.grew) // no rewatch scored higher
    }

    // ---------- 0.47: Tonight's pool ----------

    @Test fun tonightPools() {
        val a = Title(id = "a", kind = Kind.MOVIE, name = "A", watchlistAt = 5)
        val b = Title(id = "b", kind = Kind.MOVIE, name = "B", watchlistAt = 9, pinnedAt = 1)
        val c = Title(id = "c", kind = Kind.MOVIE, name = "C")
        val d = Title(id = "d", kind = Kind.MOVIE, name = "D")
        val e = Title(id = "e", kind = Kind.TV, name = "E")
        val diary = listOf(
            Watch(id = "c1", titleId = "c", scores = mapOf("overall" to 70), day = 20_000),
            Watch(id = "d1", titleId = "d", scores = mapOf("overall" to 94), day = 20_100),
            Watch(id = "e1", titleId = "e", watching = true), // still watching: unseen
        )
        val lib = library(listOf(a, b, c, d, e), diary, "overall")
        assertEquals(listOf("b", "a", "e"), pooled(lib, Pool.UNSEEN).map { it.title.id })
        assertEquals(listOf("d", "c"), pooled(lib, Pool.SEEN).map { it.title.id }) // by your score
        assertEquals(listOf("d", "c", "b", "a", "e"), pooled(lib, Pool.BOTH).map { it.title.id })
        assertEquals("d1", pooled(lib, Pool.SEEN).first().last?.id)
        // Moods follow the pool.
        val drama = Title(id = "x", kind = Kind.MOVIE, name = "X", genres = listOf("drama film"), poster = "p")
        val mlib = library(listOf(drama, a), listOf(Watch(id = "x1", titleId = "x", scores = mapOf("overall" to 80))), "overall")
        assertEquals(emptyList<String>(), moods(pooled(mlib, Pool.UNSEEN)).map { it.genre })
        assertEquals(listOf("Drama"), moods(pooled(mlib, Pool.SEEN)).map { it.genre })
        assertTrue(lastWatched(Watch(titleId = "x", day = java.time.LocalDate.of(2026, 12, 3).toEpochDay())).endsWith("2026"))
        assertEquals("2019", lastWatched(Watch(titleId = "x", day = java.time.LocalDate.of(2019, 1, 1).toEpochDay(), precision = Precision.YEAR)))
    }

    /** 0.50: a poster's colours ride on the title, survive a round trip and a details refresh, and never bump updatedAt. */
    @Test fun glowIsStoredQuietly() {
        val t = Title("wd:Q1", Kind.MOVIE, "Glow", poster = "https://example/p.jpg", updatedAt = 5)
        Store.seed(listOf(t), emptyList())
        Store.setGlow(t.id, listOf(0xFF336699.toInt(), 0xFFCC8844.toInt()), t.poster)
        val lit = Store.title(t.id)!!
        assertEquals(5, lit.updatedAt)
        assertEquals(listOf(0xFF336699.toInt(), 0xFFCC8844.toInt()), Glow.stored(lit))
        val back = Title.fromJson(lit.toJson())
        assertEquals(lit.glow, back.glow)
        assertEquals(lit.glowOf, back.glowOf)
        // A refresh with the same poster keeps them; a new poster drops them (they no longer belong to it).
        Store.putTitle(t.copy(name = "Glow!"))
        assertEquals(lit.glow, Store.title(t.id)!!.glow)
        Store.putTitle(t.copy(poster = "https://example/other.jpg"))
        assertEquals(emptyList<Int>(), Glow.stored(Store.title(t.id)))
        // A stale call for the old poster is ignored.
        Store.setGlow(t.id, listOf(1), "https://example/p.jpg")
        assertEquals(emptyList<Int>(), Glow.stored(Store.title(t.id)))
        // Without colours, JSON stays as before.
        assertEquals(false, Title("wd:Q2", Kind.MOVIE, "Plain").toJson().has("glow"))
    }

    @Test fun glowMixesBetweenFilms() {
        val a = listOf(androidx.compose.ui.graphics.Color.Red)
        val b = listOf(androidx.compose.ui.graphics.Color.Blue)
        assertEquals(androidx.compose.ui.graphics.Color.Red, mixGlow(a, b, 0f).first)
        assertEquals(androidx.compose.ui.graphics.Color.Blue, mixGlow(a, b, 1f).first)
    }

    /** 0.51: Tonight's glow is taken from page and offset apart, never "page + offset" as a Float. */
    @Test fun nameTurnsOneTitle() {
        assertEquals(6, nameTurn(5, -900f, 24f, 40)); assertEquals(4, nameTurn(5, 900f, 24f, 40))
        assertEquals(5, nameTurn(5, -20f, 24f, 40)); assertEquals(0, nameTurn(0, 900f, 24f, 2)); assertEquals(1, nameTurn(1, -900f, 24f, 2))
    }

    @Test fun glowSpotKeepsPrecision() {
        val big = Int.MAX_VALUE / 2
        assertEquals(big to 0.25f, glowSpot(big, 0.25f))
        assertEquals((big - 1) to 0.75f, glowSpot(big, -0.25f))
        assertEquals(3 to 0f, glowSpot(3, 0f))
    }

    @Test fun tidiesTranscripts() {
        assertEquals("So the movie was really good", Tidy.tidy("um so the the movie was uh really good you know"))
        assertEquals("I think the ending was perfect. And I loved it", Tidy.tidy("I I think, you know, the ending was, um, perfect. and i loved it"))
        assertEquals("The score was 8.5 and the twist landed.", Tidy.tidy("uh, the score was 8.5 and hmm the the twist landed."))
        assertEquals("So yeah, it worked, really", Tidy.tidy("so yeah,, it worked ,really"))
        assertEquals("The umbrella scene. The error was mine", Tidy.tidy("The umbrella scene. Erm the error was mine"))
        assertEquals("I'm not sure I'd watch it again", Tidy.tidy("I'm not sure i'd watch it again"))
    }

    @Test fun keepsRealYouKnow() {
        assertEquals("Do you know what I mean? You know what I mean", Tidy.tidy("do you know what i mean? you know what I mean"))
        assertEquals("I knew you know him", Tidy.tidy("I knew you know him"))
        assertEquals("It was fine", Tidy.tidy("you know, it was fine"))
    }

    @Test fun transcriptInThoughts() {
        val thoughts = "Third time and the docking scene still wrecks me. The organ does half the work."
        assertTrue(Tidy.covered("third time and the docking scene still wrecks me", thoughts))
        // Lightly edited since: still the same words.
        assertTrue(Tidy.covered("third time and the docking scene still wrecks me the organ does half of the work", thoughts))
        assertFalse(Tidy.covered("the tesseract is the one part I'd cut and the ending drags", thoughts))
        assertTrue(Tidy.covered("", thoughts))
    }

    // ---------- 0.76: shows ----------

    @Test fun oldShowWatchesLoadUnchanged() {
        // A 0.75 file: no progress fields. It reads as before, and the shelf works it out from the season and note.
        val old = JSONObject("""{"id":"w","titleId":"t","day":20400,"precision":"DAY","seasons":[2],"whole":false,
            "episodes":"Ep 1–6","watching":true,"scores10":{},"memos":[]}""")
        val w = Watch.fromJson(old)
        assertEquals(null, w.progressSeason); assertEquals(null, w.progressEpisode); assertEquals(null, w.stoppedAt)
        assertEquals(listOf(2), w.seasons); assertEquals("Ep 1–6", w.episodes); assertTrue(w.watching)
        assertEquals(Shows.Progress(2, 6), Shows.progress(w))
        assertEquals("S2 · E6", Shows.progress(w).label)
        assertTrue(Shows.onShelf(w))
        // New fields round-trip; an old title reads with no episode counts.
        val n = w.copy(progressSeason = 3, progressEpisode = 4, stoppedAt = 9L)
        assertEquals(n, Watch.fromJson(JSONObject(n.toJson().toString())))
        assertFalse(Shows.onShelf(n))
        val t = Title(id = "t", kind = Kind.TV, name = "T", seasons = 3, seasonEpisodes = listOf(8, 9, 0))
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
        assertEquals(emptyList<Int>(), Title.fromJson(JSONObject("""{"id":"x","kind":"TV","name":"X"}""")).seasonEpisodes)
    }

    @Test fun showProgress() {
        assertEquals(null, Shows.episodeIn("finale")); assertEquals(3, Shows.episodeIn("episode 3")); assertEquals(4, Shows.episodeIn("E4"))
        assertEquals(Shows.Progress(1, null), Shows.progress(Watch(titleId = "t", watching = true)))
        assertEquals("S1", Shows.Progress(1, null).label)
        val t = Title(id = "t", kind = Kind.TV, name = "T", seasons = 2, seasonEpisodes = listOf(8, 10), runtime = 50)
        // +1 rolls into the next season past a known last episode (0.80), stops at the show's last; unknown counts count up.
        assertEquals(Shows.Progress(2, 1), Shows.bump(t, Shows.Progress(1, 8)))
        assertEquals(Shows.Progress(2, 10), Shows.bump(t, Shows.Progress(2, 10)))
        assertFalse(Shows.done(t, Shows.Progress(1, 8))); assertTrue(Shows.done(t, Shows.Progress(2, 10)))
        // An entry is the show unless it covers only part of it (0.80).
        assertEquals("", Shows.part(Watch(titleId = "t", whole = true), t))
        assertEquals("", Shows.part(Watch(titleId = "t", seasons = listOf(1, 2)), t))
        assertEquals("S2", Shows.part(Watch(titleId = "t", seasons = listOf(2)), t))
        assertEquals("S3–4", Shows.part(Watch(titleId = "t", seasons = listOf(3, 4)), t.copy(seasons = 6)))
        assertEquals("S1, S3", Shows.part(Watch(titleId = "t", seasons = listOf(1, 3)), t.copy(seasons = 6)))
        assertEquals("S1", Shows.part(Watch(titleId = "t", seasons = listOf(1)), null))
        assertTrue(Shows.atEnd(t, Shows.Progress(1, 8))); assertFalse(Shows.atEnd(t, Shows.Progress(1, 7)))
        assertEquals(Shows.Progress(3, 41), Shows.bump(t, Shows.Progress(3, 40)))
        // Next episode rolls into the next season.
        assertEquals(Shows.Progress(2, 1), Shows.next(t, Shows.Progress(1, 8)))
        assertEquals(Shows.Progress(2, 6), Shows.next(t, Shows.Progress(2, 5)))
        assertEquals(Shows.Progress(2, null), Shows.next(t, Shows.Progress(2, null))) // unknown episode: just the season
        // Start after the last finished season; never past the last.
        assertEquals(1, Shows.startSeason(t, emptyList()))
        assertEquals(2, Shows.startSeason(t, listOf(Watch(titleId = "t", seasons = listOf(1)))))
        assertEquals(2, Shows.startSeason(t, listOf(Watch(titleId = "t", whole = true))))
        // Seasons and minutes for Rewind.
        assertEquals(2, Shows.seasonCount(Watch(titleId = "t", whole = true), t))
        assertEquals(1, Shows.seasonCount(Watch(titleId = "t"), t))
        assertEquals(8 * 50, Shows.minutes(Watch(titleId = "t", seasons = listOf(1)), t))
        assertEquals(null, Shows.minutes(Watch(titleId = "t", seasons = listOf(1)), t.copy(seasonEpisodes = emptyList())))
    }

    @Test fun tonightShowsLeadWithNextEpisode() {
        val today = java.time.LocalDate.of(2026, 12, 12)
        val on = Title(id = "a", kind = Kind.TV, name = "Arcane", seasons = 2, seasonEpisodes = listOf(9, 9))
        val fresh = Title(id = "b", kind = Kind.TV, name = "Fresh", watchlistAt = 9)
        val soon = Title(id = "c", kind = Kind.MOVIE, name = "Soon", watchlistAt = 8, released = "2027-03-01", year = 2027)
        val film = Title(id = "d", kind = Kind.MOVIE, name = "Film", watchlistAt = 7)
        val diary = listOf(
            Watch(id = "a1", titleId = "a", seasons = listOf(1)), // season 1 finished
            Watch(id = "a2", titleId = "a", watching = true, progressSeason = 2, progressEpisode = 5),
        )
        val lib = library(listOf(on, fresh, soon, film), diary, "overall")
        val shows = explore(pooled(lib, Pool.UNSEEN), emptySet(), kind = Kind.TV, today = today)
        assertEquals(listOf("a", "b"), shows.map { it.title.id })
        assertEquals("S2 E6", shows.first().next?.short); assertEquals("a2", shows.first().watchId)
        // Films only by default; what isn't out yet stays out.
        assertEquals(listOf("d"), explore(pooled(lib, Pool.UNSEEN), emptySet(), kind = Kind.MOVIE, today = today).map { it.title.id })
        assertFalse(soon.isOut(today)); assertTrue(soon.isOut(java.time.LocalDate.of(2027, 3, 1)))
        assertTrue(film.isOut(today))
    }

    /** The hero's glow (0.89; dark only since 0.93.12): full strength on ink, and never darker than the page. */
    @Test fun heroGlowNeverDarkerThanPage() {
        val ink = Brand.Ink
        val card = androidx.compose.ui.graphics.Color(0xFF1B1B1E)
        assertEquals(0.3f, heroAlpha(androidx.compose.ui.graphics.Color(0xFF2A6FDB), card, ink, 0.3f), 0f)
        listOf(0xFFC8664A, 0xFF2A6FDB, 0xFF111111).forEach { argb ->
            val tint = androidx.compose.ui.graphics.Color(argb)
            val a = heroAlpha(tint, card, ink, 0.3f)
            val drawn = androidx.compose.ui.graphics.Color(
                card.red + (tint.red - card.red) * a, card.green + (tint.green - card.green) * a, card.blue + (tint.blue - card.blue) * a,
            )
            assertTrue("$argb at $a", drawn.luminance() >= ink.luminance() - 1e-4f)
        }
    }

    /** Dark only (0.93.12): muted text clears WCAG AA (4.5:1) on every surface, plain and Pure black. */
    @Test fun mutedTextContrast() {
        fun ratio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
            val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
            return (hi + 0.05f) / (lo + 0.05f)
        }
        listOf(RivediDark, RivediDark.pureBlack()).forEach { s ->
            listOf(s.surface, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest).forEach { bg ->
                assertTrue("muted on $bg: ${ratio(s.onSurfaceVariant, bg)}", ratio(s.onSurfaceVariant, bg) >= 4.5f)
                assertTrue("body on $bg", ratio(s.onSurface, bg) >= 7f)
            }
            // Body text is cream, never pure white.
            assertTrue(s.onSurface != androidx.compose.ui.graphics.Color.White)
        }
    }

    // ---------- 0.94.47: Keep a line ----------

    @Test fun keepLineGuessesTheLatestTitle() {
        val now = 1_800_000_000_000L
        val h = 60 * 60 * 1000L
        val exists = { _: String -> true }
        val logged = Watch(id = "a", titleId = "film", createdAt = now - 3 * h)
        val shelf = Watch(id = "b", titleId = "show", watching = true, updatedAt = now - 1 * h)
        // The show moved on an hour ago beats the film logged three hours ago.
        assertEquals("show", KeepLine.guess(now, null, listOf(shelf), listOf(logged, shelf), exists))
        // A title page opened after both wins.
        assertEquals("opened", KeepLine.guess(now, "opened" to now - 10 * 60 * 1000L, listOf(shelf), listOf(logged), exists))
        // Nothing in the last 12 hours: ask.
        assertEquals(null, KeepLine.guess(now, "old" to now - 13 * h, emptyList(), listOf(logged.copy(createdAt = now - 20 * h)), exists))
        // A title that's gone isn't guessed.
        assertEquals("film", KeepLine.guess(now, "gone" to now - h, emptyList(), listOf(logged)) { it != "gone" })
        // Still-watching watches count through the shelf only.
        assertEquals(null, KeepLine.guess(now, null, emptyList(), listOf(shelf), exists))
    }

    @Test fun keepLineFindsTheWatch() {
        val today = java.time.LocalDate.of(2026, 12, 15)
        val d = { n: Long -> today.minusDays(n).toEpochDay() }
        val old = Watch(id = "old", titleId = "t", day = d(10))
        val recent = Watch(id = "recent", titleId = "t", day = d(1))
        val other = Watch(id = "other", titleId = "x", day = d(0))
        assertEquals("recent", KeepLine.watchFor("t", listOf(old, recent, other), today)?.id)
        assertEquals(null, KeepLine.watchFor("t", listOf(old, other), today))
        // A show you're in the middle of comes first.
        val shelf = Watch(id = "shelf", titleId = "t", watching = true, day = d(30))
        assertEquals("shelf", KeepLine.watchFor("t", listOf(recent, shelf), today)?.id)
        // A year-only date isn't "recent".
        assertEquals(null, KeepLine.watchFor("t", listOf(recent.copy(precision = Precision.YEAR)), today))
        assertEquals("Yesterday", KeepLine.label(recent, today))
        assertEquals("Watching now", KeepLine.label(shelf, today))
    }

    @Test fun keepLineCleansAndSuggests() {
        assertEquals("Do not go gentle", KeepLine.clean("  “Do not go gentle”  "))
        assertEquals("Hello", KeepLine.clean("\"Hello\""))
        assertEquals("It's fine", KeepLine.clean("It's fine"))
        assertEquals("", KeepLine.clean("  "))
        val t = Title("t", Kind.MOVIE, "T", cast = listOf("Anne Hathaway", "Cooper"), lines = listOf(
            Line(text = "a", who = "Cooper", createdAt = 2), Line(text = "b", who = "", createdAt = 3), Line(text = "c", who = "Murph", createdAt = 1),
        ))
        assertEquals(listOf("Cooper", "Murph", "Anne Hathaway"), KeepLine.who(t))
    }

    @Test fun keepLineAdoptsRecentFreeLines() {
        val lines = listOf(
            Line(id = "free", text = "a", createdAt = 100),
            Line(id = "old", text = "b", createdAt = 10),
            Line(id = "kept", text = "c", createdAt = 200, watchId = "w0"),
        )
        val out = KeepLine.adopt(lines, "w1", since = 50)
        assertEquals(listOf("w1", "", "w0"), out.map { it.watchId })
        assertEquals(1, KeepLine.adoptable(lines, since = 50))
        assertEquals(lines, KeepLine.adopt(lines, "w1", since = 1000))
    }
}
