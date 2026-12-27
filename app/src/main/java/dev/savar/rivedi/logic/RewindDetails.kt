package dev.savar.rivedi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * The detail pages behind Rewind's sections and taste tiles (0.94.60), pure and tested in ModelTest. Each page is a
 * sentence and groups of rows: a title (poster, a muted line, its score as the pill) or a plain count. Counts and
 * single scores only: nothing here averages a score (CLAUDE.md, rule 5).
 */
object RewindDetails {
    /** A row: a title when [titleId] is set (poster row), otherwise a plain line with [value] on the right. */
    data class Row(
        val label: String,
        val sub: String = "",
        val titleId: String? = null,
        /** Your score in tenths, shown as the pill through `Scores.text`. */
        val score: Int? = null,
        /** "+1.5" against IMDb. */
        val delta: String? = null,
        val value: String? = null,
        /** The watch behind the row: it's then drawn as the Diary draws it. */
        val watchId: String? = null,
        /** Its place in a list sorted by score, shown where the Diary has the day; 0 when it has no score. */
        val rank: Int? = null,
        /** How you watch: how many were 8+, and of how many, drawn as a dot each. */
        val dots: Pair<Int, Int>? = null,
    )

    data class Group(val heading: String, val aside: String = "", val rows: List<Row>)

    /** One rated film against IMDb, for the scatter: both 0–10. */
    data class Point(val titleId: String, val name: String, val you: Double, val imdb: Double)

    data class Detail(
        val id: String,
        val title: String,
        val phrase: RewindStats.Phrase?,
        val groups: List<Group>,
        val points: List<Point> = emptyList(),
        /** The hottest take, the one coral dot. */
        val hot: String? = null,
    )

    /** Your widest gaps from IMDb, either way, the widest first: up to four, each half a point or more. */
    fun takes(d: Detail): List<Point> = d.points.filter { abs(it.you - it.imdb) >= 0.5 }
        .sortedWith(compareByDescending<Point> { it.titleId == d.hot }.thenByDescending { abs(it.you - it.imdb) }).take(4)

    /** How many groups a page's chart shows, and how many rows a group shows before "Show all" (0.94.70). */
    const val CHART = 6
    const val ROWS = 5

    /**
     * The bar chart a detail page leads with (0.94.70): one bar per group, its length the group's titles. Only for
     * pages whose groups are all titles (bands, genres, directors, runtime, decades); the crowd has its scatter,
     * the watchlist's two lists aren't rivals, and pages of counts are their own chart. Empty when there's nothing to compare.
     */
    fun chart(d: Detail): List<Pair<String, Int>> =
        if (d.id == "watchlist" || d.id == "year" || d.points.isNotEmpty() || d.groups.size < 2 || d.groups.any { g -> g.rows.any { it.titleId == null } }) emptyList()
        else d.groups.take(CHART).map { it.heading to it.rows.size }

    /** A group's rows as the page first shows them: [ROWS], unless it's open or only one more would hide. */
    fun shown(g: Group, open: Boolean): List<Row> = if (open || g.rows.size <= ROWS + 1) g.rows else g.rows.take(ROWS)

    val IDS = listOf("year", "bands", "genre", "director", "runtime", "decade", "setups", "rhythm", "watchlist", "voice", "crowd")

    fun title(id: String): String = when (id) {
        "year" -> "Your year"
        "bands" -> "Score bands"
        "genre" -> "Genres"
        "director" -> "Directors"
        "runtime" -> "Runtime"
        "decade" -> "Decades"
        "setups" -> "How you watch"
        "rhythm" -> "Your rhythm"
        "watchlist" -> "Watchlist"
        "voice" -> "Your voice"
        "crowd" -> "You and the crowd"
        else -> "Rewind"
    }

    fun of(src: InsightInput, id: String): Detail? = when (id) {
        "year" -> year(src)
        "bands" -> bands(src)
        "director" -> grouped(src.all(), id)
        "genre", "runtime", "decade" -> grouped(src, id)
        "setups" -> setups(src)
        "rhythm" -> rhythm(src)
        "watchlist" -> watchlist(src)
        "voice" -> voice(src)
        "crowd" -> crowd(src)
        else -> null
    }

    // ---------- shared ----------

    private fun day(d: LocalDate, today: LocalDate): String =
        DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.getDefault()).format(d)

    /** When you last watched it in the span, in words: "3 Dec", "a 2019 watch" for a year only. */
    private fun watched(w: Watch?, today: LocalDate): String = when {
        w == null -> ""
        w.dated -> day(w.date, today)
        w.year != null -> "Watched in ${w.year}"
        else -> ""
    }

    private fun greats(n: Int, g: Int, noun: String) = if (g > 0) "$n $noun · $g at ${Band.GREAT}" else "$n $noun"

    /** Each title of a group with its latest score in the span, best first, numbered from [from]. */
    private fun titleRows(i: RewindStats.View, ts: List<Title>, from: Int = 1): List<Row> {
        val score = i.rated.associate { it.first.id to it.third }
        val last = i.done.groupBy { it.titleId }.mapValues { (_, ws) -> ws.maxWith(compareBy<Watch> { it.day }.thenBy { it.createdAt }) }
        return ts.distinctBy { it.id }
            .sortedWith(compareByDescending<Title> { score[it.id] ?: -1 }.thenByDescending { last[it.id]?.day ?: 0 }.thenBy { it.name })
            .mapIndexed { k, t -> Row(t.name, watched(last[t.id], i.today), titleId = t.id, score = score[t.id], watchId = last[t.id]?.id, rank = if (score[t.id] != null) from + k else 0) }
    }

    // ---------- pages ----------

    /** The year (or all of them): your ten best, what you went back to, and where it began. The months are its chart. */
    private fun year(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        val g = RewindStats.glance(src) ?: return null
        val best = titleRows(i, i.rated.sortedWith(compareByDescending<Triple<Title, Watch, Int>> { it.third }.thenByDescending { it.second.day }).take(BEST).map { it.first })
        fun rows(ws: List<Watch>) = ws.map { w -> Row(i.titles.getValue(w.titleId).name, watched(w, i.today), titleId = w.titleId, watchId = w.id) }
        val again = i.done.filter { it.id in src.rewatchIds }.sortedByDescending { it.day }
        val first = i.done.filter { it.dated }.minWithOrNull(compareBy<Watch> { it.day }.thenBy { it.createdAt })
        return Detail(
            "year", title("year"), g.sentence?.let { RewindStats.Phrase(it) },
            listOf(Group("Your best", rows = best), Group("Watched again", if (again.isEmpty()) "" else "${again.size}", rows(again)), Group("Where it began", rows = rows(listOfNotNull(first))))
                .filter { it.rows.isNotEmpty() },
        )
    }

    private const val BEST = 10

    /** Score bands: each band's films, best first, numbered from your best down. */
    private fun bands(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        val taste = RewindStats.taste(src) ?: return null
        var from = 1
        val groups = taste.bands.filter { it.second > 0 }.map { (b, n) ->
            val ts = i.rated.filter { Band.of(it.third) == b }.map { it.first }
            Group(b.label, "$n ${RewindStats.noun(ts)} · ${RewindStats.range(b)}", titleRows(i, ts, from)).also { from += n }
        }
        return Detail("bands", title("bands"), taste.phrase, groups)
    }

    /** Genres, directors, runtime or decades: each group with its count and how many were 8+, then its titles. */
    private fun grouped(src: InsightInput, id: String): Detail? {
        val i = RewindStats.View(src)
        val tile = RewindStats.tiles(src).firstOrNull { it.id == id }
        val by: List<Pair<String, List<Title>>> = when (id) {
            "genre" -> i.seen.flatMap { t -> Genres.of(t).map { it to t } }.groupBy({ it.first }, { it.second }).toList()
            "director" -> i.seen.filter { it.kind == Kind.MOVIE }.flatMap { t -> Insights.people(t.credit).map { it to t } }
                .groupBy({ it.first }, { it.second }).toList().filter { it.second.size >= Insights.MIN_DIRECTOR }
            "runtime" -> RewindStats.LENGTHS.map { (label, r) -> label to i.seen.filter { it.kind == Kind.MOVIE && (it.runtime ?: 0) > 0 && it.runtime!! in r } }
                .filter { it.second.isNotEmpty() }
            else -> i.seen.filter { it.year != null }.groupBy { it.year!! / 10 * 10 }.toList().sortedByDescending { it.first }
                .map { (d, ts) -> "The ${d}s" to ts }
        }
        val ranked = if (id == "runtime") by else by.sortedWith(
            compareByDescending<Pair<String, List<Title>>> { it.second.size }.thenByDescending { p -> p.second.count { it.id in i.great } }.thenBy { it.first },
        )
        if (ranked.isEmpty()) return null
        val groups = ranked.take(12).map { (name, ts) ->
            Group(name, greats(ts.size, ts.count { it.id in i.great }, RewindStats.noun(ts)), titleRows(i, ts))
        }
        val phrase = tile?.let {
            when (id) {
                "genre" -> RewindStats.Phrase(if (src.past) "You watched the most " else "You watch the most ", it.value, ".")
                "director" -> RewindStats.Phrase("Your director is ", it.value, ".")
                "runtime" -> RewindStats.Phrase(if (src.past) "Your sweet spot was " else "Your sweet spot is ", it.value.replaceFirstChar { c -> c.lowercase() }, ": ${it.sub}.")
                else -> RewindStats.Phrase(if (src.past) "You watched the most from " else "You watch the most from ", "the " + it.value.removePrefix("The "), ".")
            }
        }
        return Detail(id, title(id), phrase, groups)
    }

    /** How you watch: Setup, Attention and With, each choice with how many of its films were 8+. */
    private fun setups(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        fun <T> group(heading: String, of: (Watch) -> T?, label: (T) -> String): Group? {
            val rows = i.rated.mapNotNull { r -> of(r.second)?.let { it to r } }.groupBy({ it.first }, { it.second })
                .map { (k, rs) -> Triple(k, rs.count { it.third >= 80 }, rs.size) }
                .sortedWith(compareByDescending<Triple<T, Int, Int>> { it.third }.thenByDescending { it.second })
                .map { (k, g, n) -> Row(label(k), if (n == 1) "1 rated" else "$n rated", value = "$g of $n at ${Band.GREAT}", dots = g to n) }
            return rows.takeIf { it.isNotEmpty() }?.let { Group(heading, rows = it) }
        }
        val groups = listOfNotNull(
            group("Setup", HowWatched::place) { it.label },
            group("Attention", HowWatched::attention) { it.label },
            group("With", HowWatched::company) { it.label },
        )
        if (groups.isEmpty()) return null
        return Detail("setups", title("setups"), RewindStats.setups(src)?.phrase, groups)
    }

    /** Rhythm: streaks, then the weekdays and months as counts. */
    private fun rhythm(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        val r = RewindStats.rhythm(src) ?: return null
        val dated = i.done.filter { it.dated }
        val days = dated.map { it.day }.distinct().sorted()
        var gap = 0L; var gapEnd = days.firstOrNull() ?: 0L
        for (k in 1 until days.size) if (days[k] - days[k - 1] - 1 > gap) { gap = days[k] - days[k - 1] - 1; gapEnd = days[k] }
        val streaks = listOfNotNull(
            r.run?.let { Row("Longest run", value = it) },
            gap.takeIf { it >= 7 }?.let {
                Row("Longest gap", value = "$it days, until ${day(LocalDate.ofEpochDay(gapEnd), i.today)}")
            },
            Row("Days you watched", value = days.size.toString()),
        )
        val week = DayOfWeek.entries.map { d -> d to dated.count { it.date.dayOfWeek == d } }
        val months = Month.entries.map { m -> m to dated.count { it.date.month == m } }
        fun times(n: Int) = if (n == 1) "1 watch" else "$n watches"
        return Detail(
            "rhythm", title("rhythm"), r.sentence?.let { RewindStats.Phrase(it) },
            listOf(
                Group("Streaks", rows = streaks),
                Group("Weekdays", rows = week.map { (d, n) -> Row(d.getDisplayName(TextStyle.FULL, Locale.getDefault()), value = times(n)) }),
                Group("Months", rows = months.filter { it.second > 0 }.map { (m, n) -> Row(m.getDisplayName(TextStyle.FULL, Locale.getDefault()), value = times(n)) }),
            ).filter { it.rows.isNotEmpty() },
        )
    }

    /**
     * Watchlist: what you watched from it, latest first, then the three waiting longest, each heading with its one number. It's about
     * what you got to, never how much is left: a list of a thousand is normal, and the Watchlist itself has the rest.
     */
    private fun watchlist(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        val w = RewindStats.watchlist(src) ?: return null
        val zone = ZoneId.systemDefault()
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun days(n: Long) = if (n == 1L) "1 day" else "$n days"
        val year = i.span == Span.YEAR
        val score = i.rated.associate { it.first.id to it.third }
        val seen = i.done.filter { it.listedAt != null && it.dated }.groupBy { it.titleId }.map { (_, ws) -> ws.minBy { it.day } }
            .sortedByDescending { it.day }.mapNotNull { x ->
                val t = i.titles[x.titleId] ?: return@mapNotNull null
                val n = ChronoUnit.DAYS.between(date(x.listedAt!!), x.date).coerceAtLeast(0)
                Row(t.name, (if (n == 0L) "Added that day" else "Waited " + days(n)) + " · " + day(x.date, i.today), titleId = t.id, score = score[t.id])
            }
        val waiting = w.longest.map { (t, n) -> Row(t.name, if (n == 0L) "Added today" else "Waiting " + days(n), titleId = t.id) }
        val phrase = if (w.seen.isEmpty()) RewindStats.Phrase(if (src.past) "Nothing from your watchlist ${i.within}." else if (year) "Nothing from your watchlist yet this year." else "Nothing from your watchlist yet.")
        else RewindStats.Phrase("You've watched ", "${w.watched} ${RewindStats.noun(w.seen)}", if (year) " from your watchlist ${i.within}." else " from your watchlist.")
        return Detail(
            "watchlist", title("watchlist"), phrase,
            listOf(Group("Watched from it", w.medianDays?.let { "usually after " + days(it) }.orEmpty(), seen), Group(WAITING, "${w.added} added", waiting)).filter { it.rows.isNotEmpty() },
        )
    }

    /** The watchlist page's three posters. */
    const val WAITING = "Waiting the longest"

    /** Voice: memo time per month, the longest memos, and all the words you keep coming back to. */
    private fun voice(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        val v = RewindStats.voice(src) ?: return null
        val memos = i.done.flatMap { w -> w.memos.map { w to it } }
        val byMonth = memos.filter { it.first.dated }.groupBy { java.time.YearMonth.from(it.first.date) }.toSortedMap(compareByDescending { it })
            .map { (ym, ms) ->
                Row(
                    DateTimeFormatter.ofPattern(if (ym.year == i.today.year) "MMMM" else "MMMM yyyy", Locale.getDefault()).format(ym),
                    value = Fmt.talk(ms.sumOf { it.second.durationMs }),
                )
            }
        val longest = memos.sortedByDescending { it.second.durationMs }.take(8).mapNotNull { (w, m) ->
            val t = i.titles[w.titleId] ?: return@mapNotNull null
            Row(t.name, Fmt.duration(m.durationMs) + (if (w.dated) " · " + day(w.date, i.today) else ""), titleId = t.id)
        }
        val texts = i.done.map { w ->
            val own = i.titles[w.titleId]?.name?.lowercase()?.let { n -> Regex("[a-z][a-z']+").findAll(n).map { it.value }.toSet() }.orEmpty()
            (w.thoughts + " " + w.why) to own
        }.filter { it.first.isNotBlank() }
        val words = RewindStats.keyWords(texts, take = 30).map { (w, n) -> Row(w, value = if (n == 1) "once" else "$n times") }
        return Detail(
            "voice", title("voice"), v.phrase,
            listOf(Group("Memo time by month", rows = byMonth), Group("Longest memos", rows = longest), Group("Words you keep coming back to", rows = words))
                .filter { it.rows.isNotEmpty() },
        )
    }

    /** "+1.5", "−0.9": your score against IMDb's, one decimal, never an average. */
    internal fun signed(d: Double): String {
        val t = Math.round(abs(d) * 10).toInt()
        return (if (d < 0) "−" else "+") + Scores.text(t)
    }

    /**
     * You and the crowd: each rated film or show beside its IMDb rating. "You rate above IMDb on 29 of 46 films. Your hottest
     * take: Sinners." The hottest take is the widest gap either way; the groups list every film higher, then lower.
     */
    fun crowd(src: InsightInput): Detail? {
        val i = RewindStats.View(src)
        // Films and shows both (0.94.77, the owner's ask: Arcane, his top-rated, was missing); a show's IMDb is the series'.
        val pairs = i.rated.mapNotNull { r -> src.imdb(r.first)?.let { Triple(r.first, r.third, it) } }
        if (pairs.size < Insights.MIN_FILMS) return null
        fun gap(p: Triple<Title, Int, Double>) = p.second / 10.0 - p.third
        val above = pairs.count { gap(it) > 0.05 }
        val hot = pairs.maxWith(compareBy<Triple<Title, Int, Double>> { abs(gap(it)) }.thenBy { gap(it) }).takeIf { abs(gap(it)) >= 0.5 }
        fun row(p: Triple<Title, Int, Double>) = Row(p.first.name, "IMDb " + Scores.text(p.third), titleId = p.first.id, score = p.second, delta = signed(gap(p)))
        val higher = pairs.filter { gap(it) > 0.05 }.sortedByDescending { gap(it) }.map(::row)
        val lower = pairs.filter { gap(it) < -0.05 }.sortedBy { gap(it) }.map(::row)
        val noun = RewindStats.noun(pairs.map { it.first })
        val phrase = RewindStats.Phrase(
            "You rate above IMDb on $above of ${pairs.size} $noun." + if (hot != null) " Your hottest take: " else "",
            hot?.first?.name.orEmpty(),
            if (hot != null) "." else "",
        )
        return Detail(
            "crowd", title("crowd"), phrase,
            listOf(Group("Higher than the crowd", rows = higher), Group("Lower than the crowd", rows = lower)).filter { it.rows.isNotEmpty() },
            pairs.map { Point(it.first.id, it.first.name, it.second / 10.0, it.third) },
            hot?.first?.id,
        )
    }
}
