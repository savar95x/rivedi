package dev.savar.rivedi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * The new Rewind page's numbers (0.94.51), pure and tested in ModelTest. Every section counts films; none averages a
 * score (CLAUDE.md, rule 5). Each returns null, or leaves a part out, until there's enough to say something true, so
 * the page never shows "not enough data". The span is [InsightInput.span]: this year or all time.
 */
object RewindStats {
    /** A sentence with one word to set apart (coral, bold): "Most of your year was " + "Great" + " or better.". */
    data class Phrase(val before: String, val word: String = "", val after: String = "") {
        val text: String get() = before + word + after

        /** [word] with its spaces kept together, so "Worth it" or "28 min" never splits over two lines; long ones may. */
        val unbroken: String get() = if (word.length <= 16) word.replace(' ', '\u00a0') else word
    }

    /** The span's watches, worked out once per call. */
    internal class View(src: InsightInput) {
        val titles = src.titles
        val today = src.today
        val span = src.span
        val past = src.past
        /** "this year", "in 2025". */
        val within = if (past) "in ${today.year}" else "this year"
        /** Finished watches in the span (a watch whose year is known counts in that year, as the year's story card counts). */
        val done: List<Watch> = src.diary.filter { !it.watching && src.titles[it.titleId] != null && (span == Span.ALL || it.year == today.year) }
        /** Each title watched in the span, once. */
        val seen: List<Title> = done.map { it.titleId }.distinct().map { src.titles.getValue(it) }
        /** Each title once, with its latest scored watch in the span and that score in tenths. */
        val rated: List<Triple<Title, Watch, Int>> = src.headline?.let { h ->
            done.groupBy { it.titleId }.mapNotNull { (id, ws) ->
                val w = ws.filter { h in it.scores }.maxWithOrNull(compareBy<Watch> { it.day }.thenBy { it.createdAt }) ?: return@mapNotNull null
                Triple(src.titles.getValue(id), w, w.scores.getValue(h))
            }
        }.orEmpty()
        val great: Set<String> = rated.filter { it.third >= 80 }.map { it.first.id }.toSet()
        private val scores: Map<String, Int> = rated.associate { it.first.id to it.third }

        /** These titles' ids, each once, your best first: the one whose poster stands for them. */
        fun best(ids: Iterable<String>): List<String> = ids.distinct().sortedByDescending { scores[it] ?: -1 }
    }

    /** "films", "shows" or "titles", for a group of titles. */
    internal fun noun(ts: Collection<Title>, n: Int = ts.size): String = when {
        ts.all { it.kind == Kind.MOVIE } -> if (n == 1) "film" else "films"
        ts.all { it.kind == Kind.TV } -> if (n == 1) "show" else "shows"
        else -> if (n == 1) "title" else "titles"
    }

    // ---------- 1. Your year so far ----------

    data class Glance(
        val films: Int,
        val shows: Int,
        val hours: Int,
        val rewatches: Int,
        /** Finished watches per month (this year) or per year (all time), oldest first. */
        val bars: List<Int>,
        val labels: List<String>,
        /** The bar for now: this month, or this year. */
        val hot: Int,
        val sentence: String?,
        /** This year only: every finished watch, oldest first, for the page's main chart. Empty past [MAX_STICKS]. */
        val sticks: List<Stick> = emptyList(),
        /** How many of [sticks] are 9 or more. */
        val goated: Int = 0,
        /** One year, not all time. */
        val year: Boolean = false,
    )

    /** One watch in the main chart: your score in tenths, and its month (null when only the year is known). */
    data class Stick(val watchId: String, val score: Int?, val month: Month?)

    /** More than this and the sticks would be hairlines: the months are drawn as bars instead. */
    const val MAX_STICKS = 80

    /** The hero card: the figures the year's story card counts, the months (or years) as bars, and one line about them. */
    fun glance(src: InsightInput): Glance? {
        val i = View(src)
        if (i.done.isEmpty()) return null
        val n = Rewind.numbers(i.done, i.titles, src.rewatchIds)
        val (bars, labels, hot, sentence) = if (i.span == Span.YEAR) {
            val dated = i.done.filter { it.dated }
            val counts = Month.entries.map { m -> dated.count { it.date.month == m } }
            val top = counts.indices.maxWith(compareBy<Int> { counts[it] }.thenBy { it })
            // A year that's over has no month for now: its biggest is lit instead.
            val now = if (i.past) top else i.today.monthValue - 1
            fun name(k: Int) = Month.entries[k].getDisplayName(TextStyle.FULL, Locale.getDefault())
            val line = when {
                dated.size < 2 || counts[top] < 2 -> null
                !i.past && counts[now] >= counts[top] -> "${name(now)} is your biggest month yet."
                else -> "${name(top)} was your biggest month: ${counts[top]} watches."
            }
            Quad(counts, Month.entries.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }, now, line)
        } else {
            val years = i.done.mapNotNull { it.year }
            val first = (years.minOrNull() ?: i.today.year).coerceAtLeast(i.today.year - 11)
            val range = (first..i.today.year).toList()
            val counts = range.map { y -> years.count { it == y } }
            val now = range.lastIndex
            val top = counts.indices.maxWith(compareBy<Int> { counts[it] }.thenBy { it })
            val line = when {
                years.distinct().size < 2 -> null
                counts[now] >= counts[top] -> "${range[now]} is your biggest year yet."
                else -> "${range[top]} was your biggest year: ${counts[top]} ${if (counts[top] == 1) "watch" else "watches"}."
            }
            Quad(counts, range.map { "’" + (it % 100).toString().padStart(2, '0') }, now, line)
        }
        val sticks = if (i.span == Span.YEAR && i.done.size <= MAX_STICKS) i.done
            .sortedWith(compareBy<Watch> { it.dated }.thenBy { it.day }.thenBy { it.createdAt })
            .map { w -> Stick(w.id, src.headline?.let { w.scores[it] }, if (w.dated) w.date.month else null) }
        else emptyList()
        return Glance(n.films, n.shows, n.filmHours + n.showHours, n.rewatches, bars, labels, hot, sentence, sticks, sticks.count { (it.score ?: 0) >= 90 }, i.span == Span.YEAR)
    }

    private data class Quad(val a: List<Int>, val b: List<String>, val c: Int, val d: String?)

    // ---------- 4. Your taste ----------

    data class Taste(
        /** Goated to Not for me, each with how many titles landed there; unrated left out. */
        val bands: List<Pair<Band, Int>>,
        val rated: Int,
        val phrase: Phrase,
        /** The titles in each of [bands], best first, by name. */
        val names: List<List<String>> = emptyList(),
        /** Your highest scored, best first, up to four, each with its score in tenths. */
        val best: List<Pair<String, Int>> = emptyList(),
    )

    private val SCORED = listOf(Band.GOAT, Band.TOP, Band.HIGH, Band.MID, Band.LOW)

    /** How your titles fell across the bands, counted, and the band most of them reached. */
    fun taste(src: InsightInput): Taste? {
        val i = View(src)
        if (i.rated.size < Insights.MIN_FILMS) return null
        val counts = SCORED.map { b -> b to i.rated.count { Band.of(it.third) == b } }
        // The highest band that more than half of them reached.
        var sum = 0
        val lead = counts.first { (_, c) -> sum += c; 2 * sum > i.rated.size }.first
        val before = if (i.span == Span.YEAR) "Most of your year was " else "Most of what you've watched was "
        val after = if (lead == Band.GOAT || lead == Band.LOW) "." else " or better."
        return Taste(counts, i.rated.size, Phrase(before, lead.label, after),
            SCORED.map { b -> i.rated.filter { Band.of(it.third) == b }.sortedWith(compareByDescending<Triple<Title, Watch, Int>> { it.third }.thenByDescending { it.second.day }).map { it.first.name } },
            i.rated.sortedWith(compareByDescending<Triple<Title, Watch, Int>> { it.third }.thenByDescending { it.second.day }).take(4).map { it.first.id to it.third })
    }

    /** A taste tile: what it's about, the answer, a line of counts, and the titles behind it (for posters). */
    data class Tile(val id: String, val label: String, val value: String, val sub: String, val titles: List<String>)

    /** Runtime buckets for the sweet spot, in minutes. */
    internal val LENGTHS = listOf(
        "Under 1h 40m" to (0 until 100),
        "1h 40m to 2h" to (100 until 120),
        "2h to 2h 30m" to (120 until 150),
        "2h 30m or longer" to (150 until 100_000),
    )

    /** The four tiles, in order, each only once it clears its bar: most watched genre, director, sweet spot, decade. */
    fun tiles(src: InsightInput): List<Tile> {
        val i = View(src)
        return listOfNotNull(genre(i), director(View(src.all())), sweetSpot(i), decade(i))
    }

    private fun greatLine(n: Int, g: Int, noun: String) = if (g > 0) "$n $noun · $g at ${Band.GREAT}" else "$n $noun"

    private fun genre(i: View): Tile? {
        val by = i.seen.flatMap { t -> Genres.of(t).map { it to t } }.groupBy({ it.first }, { it.second })
        val (g, ts) = by.entries.maxWithOrNull(compareBy<Map.Entry<String, List<Title>>> { it.value.size }.thenByDescending { it.key }) ?: return null
        if (ts.size < Insights.MIN_GROUP) return null
        return Tile("genre", "Most watched", g, greatLine(ts.size, ts.count { it.id in i.great }, noun(ts)), i.best(ts.map { it.id }))
    }

    /** Over all time, whatever the span: hardly anyone sees two films by one director in a year. */
    private fun director(i: View): Tile? {
        val by = i.seen.filter { it.kind == Kind.MOVIE }.flatMap { t -> Insights.people(t.credit).map { it to t } }.groupBy({ it.first }, { it.second })
        val (d, ts) = by.entries.maxWithOrNull(
            compareBy<Map.Entry<String, List<Title>>> { it.value.size }.thenBy { e -> e.value.count { it.id in i.great } }.thenByDescending { it.key },
        ) ?: return null
        if (ts.size < Insights.MIN_DIRECTOR) return null
        val g = ts.count { it.id in i.great }
        val sub = if (g == ts.size) "${ts.size} films, all ${Band.GREAT}" else greatLine(ts.size, g, "films")
        return Tile("director", "Your director", d, sub, i.best(ts.map { it.id }))
    }

    private fun sweetSpot(i: View): Tile? {
        val films = i.rated.filter { it.first.kind == Kind.MOVIE && (it.first.runtime ?: 0) > 0 }
        val by = LENGTHS.mapNotNull { (label, r) -> films.filter { it.first.runtime!! in r }.takeIf { it.size >= Insights.MIN_GROUP }?.let { label to it } }
        if (by.size < 2) return null
        val (label, rs) = by.withIndex().maxWith(
            compareBy<IndexedValue<Pair<String, List<Triple<Title, Watch, Int>>>>> { (_, p) -> p.second.count { it.third >= 80 }.toDouble() / p.second.size }
                .thenBy { it.value.second.size }.thenByDescending { it.index },
        ).value
        val g = rs.count { it.third >= 80 }
        if (g == 0) return null
        return Tile("runtime", "Sweet spot", label, "$g of ${rs.size} at ${Band.GREAT}", rs.sortedByDescending { it.third }.map { it.first.id })
    }

    private fun decade(i: View): Tile? {
        val by = i.seen.filter { it.year != null }.groupBy { it.year!! / 10 * 10 }
        val ranked = by.entries.sortedWith(compareByDescending<Map.Entry<Int, List<Title>>> { it.value.size }.thenByDescending { it.key })
        val top = ranked.firstOrNull() ?: return null
        if (top.value.size < Insights.MIN_GROUP) return null
        val next = ranked.getOrNull(1)
        val sub = "${top.value.size} ${noun(top.value)}" + (next?.let { " · then the ${it.key}s" } ?: "")
        return Tile("decade", "Decade", "The ${top.key}s", sub, i.best(top.value.map { it.id }))
    }

    /** A band's range in scores, for the legend: "9+", "8+", "7.5+", "7+", "under 7". */
    fun range(b: Band): String = when (b) {
        Band.GOAT -> "9+"
        Band.TOP -> "8+"
        Band.HIGH -> "7.5+"
        Band.MID -> "7+"
        Band.LOW -> "under 7"
        Band.NONE -> ""
    }

    // ---------- 5. How you watch ----------

    data class SetupRow(val place: WatchPlace, val great: Int, val rated: Int) {
        val share: Double get() = great.toDouble() / rated
    }

    data class Setups(val rows: List<SetupRow>, val phrase: Phrase, /** Where you watch makes no real difference. */ val even: Boolean,
        /** The titles you watched in the best of [rows], your best first. */ val titles: List<String> = emptyList())

    /** Where a film lands: "at the cinema", "on a TV or laptop". */
    internal fun where(p: WatchPlace): String = when (p) {
        WatchPlace.CINEMA -> "at the cinema"
        WatchPlace.HOME_THEATRE -> "in your home theatre"
        WatchPlace.TV_LAPTOP -> "on a TV or laptop"
        WatchPlace.PHONE -> "on your phone"
    }

    /** Per setup, how many rated titles were 8+, best first. Only once two setups hold 3 or more. */
    fun setups(src: InsightInput): Setups? {
        val i = View(src)
        val rows = WatchPlace.entries.mapNotNull { p ->
            val rs = i.rated.filter { HowWatched.place(it.second) == p }
            rs.takeIf { it.size >= Insights.MIN_GROUP }?.let { SetupRow(p, it.count { r -> r.third >= 80 }, it.size) }
        }.sortedWith(compareByDescending<SetupRow> { it.share }.thenByDescending { it.rated }.thenBy { it.place.ordinal })
        if (rows.size < 2) return null
        val best = rows.first()
        val even = best.share - rows.last().share < 0.15
        val phrase = if (even) Phrase("Where you watch barely changes how a film lands with you.")
        else Phrase("Your best nights are ${where(best.place)}: ${best.great} of ${best.rated} were ${Band.GREAT}.")
        return Setups(rows, phrase, even, i.best(i.rated.filter { HowWatched.place(it.second) == best.place }.map { it.first.id }))
    }

    // ---------- 3. A line you kept ----------

    // ---------- 6. Your rhythm (0.94.55) ----------

    data class Rhythm(
        /** The first day of the heatmap, a Monday; [weeks] columns of seven days from it, the last ending this week. */
        val start: LocalDate,
        val weeks: Int,
        /** Finished watches per day (epoch day → count), only for days inside the span. */
        val counts: Map<Long, Int>,
        val today: LocalDate,
        /** Days before this one (epoch day) are outside the span and draw as nothing: the year began. */
        val from: Long,
        /** The span's last day (epoch day): 31 December this year, today for All time. Days after today draw faint. */
        val to: Long,
        /** "Jul – Dec", "Dec 2025 – Dec 2026". */
        val range: String,
        /** "6 days, 3–8 Dec"; null under two days in a row. */
        val run: String?,
        /** Dated watches per weekday, Monday first; empty until there are enough to say something. */
        val weekdays: List<Int>,
        /** The busiest weekday (0 = Monday), or null when the week is even. */
        val top: Int?,
        val sentence: String?,
        /** Different days you watched something. */
        val days: Int = 0,
    )

    private fun weeks(start: LocalDate, end: LocalDate) = (ChronoUnit.DAYS.between(start, end) / 7 + 1).toInt()

    /**
     * The heatmap of when you watch, the longest run of days in a row, and the busiest weekday. This year: the whole
     * year, 1 January to 31 December (0.94.82, the owner: "why is the whole year not over there?"), the days still to
     * come drawn faint. All time: the last 52 weeks; the run and the weekdays count every year.
     */
    fun rhythm(src: InsightInput): Rhythm? {
        val i = View(src)
        val dated = i.done.filter { it.dated }
        if (dated.size < Insights.MIN_FILMS) return null
        val today = i.today
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val jan1 = today.withDayOfYear(1)
        val year = i.span == Span.YEAR
        val dec31 = today.withDayOfYear(today.lengthOfYear())
        val start = if (year) jan1.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else monday.minusWeeks(51)
        val from = if (year) jan1 else start
        val last = if (year) dec31 else today
        val counts = dated.groupingBy { it.day }.eachCount().filterKeys { it >= from.toEpochDay() && it <= today.toEpochDay() }
        val mon = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
        val monYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
        val range = if (from.year == today.year) "${mon.format(from)} \u2013 ${mon.format(last)}" else "${monYear.format(from)} \u2013 ${monYear.format(last)}"
        val days = dated.map { it.day }.distinct().sorted()
        val run = longestRun(days)?.let { (a, b) -> runText(LocalDate.ofEpochDay(a), LocalDate.ofEpochDay(b), today) }
        val enough = dated.size >= 10
        val week = if (enough) DayOfWeek.entries.map { d -> dated.count { it.date.dayOfWeek == d } } else emptyList()
        // One busiest day gets the sentence and the coral; Saturday and Sunday level at the top are the weekend.
        val most = week.maxOrNull() ?: 0
        val tops = week.indices.filter { week[it] == most }
        val clear = enough && most >= 1.4 * dated.size / 7.0
        val top = tops.singleOrNull()?.takeIf { clear }
        val are = if (i.past) "were" else "are"
        val sentence = when {
            !enough -> null
            top != null -> DayOfWeek.entries[top].getDisplayName(TextStyle.FULL, Locale.getDefault()) + "s $are for films."
            clear && tops == listOf(5, 6) -> "Weekends $are for films."
            else -> if (i.past) "Any night was film night." else "Any night is film night."
        }
        val lastMonday = last.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return Rhythm(start, weeks(start, lastMonday), counts, if (i.past) today.plusDays(1) else today, from.toEpochDay(), last.toEpochDay(), range, run, week, top, sentence, days.size)
    }

    /** The longest run of consecutive days in sorted, distinct epoch days, the latest on a tie; null under two days. */
    internal fun longestRun(days: List<Long>): Pair<Long, Long>? {
        if (days.isEmpty()) return null
        var best = 1; var bestEnd = days.first(); var run = 1
        for (k in 1 until days.size) {
            run = if (days[k] - days[k - 1] == 1L) run + 1 else 1
            if (run >= best) { best = run; bestEnd = days[k] }
        }
        return if (best >= 2) (bestEnd - best + 1) to bestEnd else null
    }

    /** "6 days, 3–8 Dec"; "4 days, 29 Nov – 2 Dec"; a year after it when it isn't this year's. */
    internal fun runText(a: LocalDate, b: LocalDate, today: LocalDate): String {
        val n = ChronoUnit.DAYS.between(a, b) + 1
        val mon = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
        val span = if (a.month == b.month && a.year == b.year) "${a.dayOfMonth}\u2013${b.dayOfMonth} ${mon.format(b)}"
        else "${a.dayOfMonth} ${mon.format(a)} \u2013 ${b.dayOfMonth} ${mon.format(b)}"
        return "$n days, $span" + if (b.year != today.year) " ${b.year}" else ""
    }

    // ---------- 7. Watchlist (0.94.55) ----------

    data class WatchStats(
        val added: Int,
        /** Titles finished in the span that came off the watchlist. */
        val watched: Int,
        /** The median days from adding to watching, once three titles show it. */
        val medianDays: Long?,
        /** Still on the list, added longest ago, and how many days it has waited. */
        val waiting: Title?,
        val waitingDays: Long,
        /** The three that have waited longest, [waiting] first, and their days. */
        val longest: List<Pair<Title, Long>> = emptyList(),
        /** What you watched from it, the latest first. */
        val seen: List<Title> = emptyList(),
    )

    /** The middle value, or the mean of the two middle ones, rounded: half of them waited less, half longer. */
    internal fun median(xs: List<Long>): Long? {
        if (xs.isEmpty()) return null
        val s = xs.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else Math.round((s[m - 1] + s[m]) / 2.0)
    }

    fun watchlist(src: InsightInput): WatchStats? {
        val i = View(src)
        val zone = ZoneId.systemDefault()
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun inSpan(ms: Long) = i.span == Span.ALL || date(ms).year == i.today.year
        val added = src.watchlist.count { it.watchlistAt != null && inSpan(it.watchlistAt) } +
            src.diary.filter { it.listedAt != null && inSpan(it.listedAt) }.distinctBy { it.titleId }.size
        val fromList = i.done.filter { it.listedAt != null && it.dated }.groupBy { it.titleId }.map { (_, ws) -> ws.minBy { it.day } }
        if (added + fromList.size < Insights.MIN_GROUP) return null
        val waits = fromList.map { ChronoUnit.DAYS.between(date(it.listedAt!!), it.date).coerceAtLeast(0) }
        // How long something has waited is about today, so a year that's over doesn't say.
        val longest = if (i.past) emptyList() else src.watchlist.filter { it.watchlistAt != null && it.watchlistAt > 978_307_200_000L }.sortedBy { it.watchlistAt!! }.take(3)
            .map { it to ChronoUnit.DAYS.between(date(it.watchlistAt!!), i.today).coerceAtLeast(0) }
        return WatchStats(
            added, fromList.size,
            median(waits).takeIf { waits.size >= Insights.MIN_GROUP },
            longest.firstOrNull()?.first, longest.firstOrNull()?.second ?: 0, longest,
            fromList.sortedByDescending { it.day }.map { i.titles.getValue(it.titleId) },
        )
    }

    // ---------- 8. Your voice (0.94.55) ----------

    data class Voice(
        val totalMs: Long,
        /** "You've talked about films for " + "4h 12m" + " this year."; null with no memos. */
        val phrase: Phrase?,
        /** The longest single memo, and its watch. */
        val longest: Pair<Watch, Memo>?,
        /** Up to seven words or two-word phrases you keep coming back to, most said first. */
        val words: List<Pair<String, Int>>,
        /** The titles you talked about most, longest first, up to four. */
        val talked: List<Talked> = emptyList(),
        val notes: Int = 0,
    )

    /** A title and how long you talked about it, over all its watches; [memo] is the longest, for its waveform. */
    data class Talked(val titleId: String, val name: String, val ms: Long, val memo: Memo)

    private val WORD = Regex("[a-z][a-z']+")
    private val CLAUSE = Regex("[.,;:!?()\"\\n\u2014\u2013-]+")

    /**
     * Words and two-word phrases you keep coming back to across what you wrote and said (thoughts, which hold your
     * transcripts, and why this score). Insights' stop-words and the title's own words are left out. A phrase counts
     * once it comes up twice, in two different watches; its words then count only where they stood alone.
     */
    internal fun keyWords(texts: List<Pair<String, Set<String>>>, take: Int = 7): List<Pair<String, Int>> {
        fun ok(w: String, own: Set<String>) = w.length >= 3 && w !in Insights.STOP && w !in own
        val uni = HashMap<String, Int>()
        val bi = HashMap<String, Int>()
        val biIn = HashMap<String, MutableSet<Int>>()
        texts.forEachIndexed { k, (text, own) ->
            // A phrase never runs across a comma or a full stop.
            for (clause in text.lowercase().split(CLAUSE)) {
                val ws = WORD.findAll(clause).map { it.value.trim('\'') }.toList()
                ws.filter { ok(it, own) }.forEach { uni[it] = (uni[it] ?: 0) + 1 }
                val ps = ws.zipWithNext().filter { (a, b) -> ok(a, own) && ok(b, own) && a != b }
                ps.forEach { (a, b) -> val p = "$a $b"; bi[p] = (bi[p] ?: 0) + 1; biIn.getOrPut(p) { HashSet() } += k }
            }
        }
        val phrases = bi.filter { (p, n) -> n >= 2 && biIn.getValue(p).size >= 2 }
        phrases.forEach { (p, n) -> p.split(" ").forEach { w -> uni[w] = (uni[w] ?: 0) - n } }
        return (uni.filter { it.value >= 2 } + phrases).entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(take).map { it.key to it.value }
    }

    fun voice(src: InsightInput): Voice? {
        val i = View(src)
        val memos = i.done.flatMap { w -> w.memos.map { w to it } }
        val total = memos.sumOf { it.second.durationMs }
        val texts = i.done.map { w ->
            val own = i.titles[w.titleId]?.name?.lowercase()?.let { n -> WORD.findAll(n).map { it.value }.toSet() }.orEmpty()
            (w.thoughts + " " + w.why) to own
        }.filter { it.first.isNotBlank() }
        val words = if (texts.size >= Insights.MIN_GROUP) keyWords(texts, take = 12).takeIf { it.size >= 3 }.orEmpty() else emptyList()
        if (total < 60_000 && words.isEmpty()) return null
        val talked = memos.groupBy { it.first.titleId }.map { (id, ms) ->
            Talked(id, i.titles.getValue(id).name, ms.sumOf { it.second.durationMs }, ms.maxBy { it.second.durationMs }.second)
        }.filter { it.ms > 0 }.sortedWith(compareByDescending<Talked> { it.ms }.thenBy { it.name }).take(4)
        val phrase = if (total >= 60_000) Phrase("You've talked about films for ", Fmt.talk(total), if (i.span == Span.YEAR) " ${i.within}." else ", all told.") else null
        return Voice(total, phrase, memos.maxByOrNull { it.second.durationMs }, words, talked, memos.size)
    }

}

/**
 * One line of Rewind's front page: a short answer ("Drama", "2h 30m+"), the two words it answers ("Top genre", "Best
 * length") and a count. Short enough for one line each at any text size. [id] is the page it opens, [posters] up to three titles behind it, held as a
 * fan: one poster alone looks like a way to that film.
 */
data class RewindFact(val id: String, val value: String, val about: String, val figure: String = "", val posters: List<String> = emptyList())

/** The lines under Rewind's cards, one for each page that has no card of its own. Only lines with something true to say. */
data class RewindFacts(val taste: List<RewindFact>, val habits: List<RewindFact>) {
    companion object {
        fun of(d: RewindData, crowd: RewindDetails.Detail?): RewindFacts {
            // Each fan leads with a film no other leads with, while there is one; behind it, simply the best of the rest.
            val used = d.taste?.best.orEmpty().map { it.first }.toHashSet()
            fun pick(ids: List<String>): List<String> {
                val front = ids.firstOrNull { it !in used } ?: ids.firstOrNull() ?: return emptyList()
                used += front
                return (listOf(front) + ids).distinct().take(3)
            }
            val taste = d.tiles.map { t ->
                val many = t.sub.substringBefore(' ') // "7" of "7 films · 5 at 8+", "5 films, all 8+"
                val posters = pick(t.titles)
                when (t.id) {
                    "genre" -> RewindFact(t.id, t.value, "Top genre", many, posters)
                    "director" -> RewindFact(t.id, t.value, if (d.glance?.year == true) "Top director, all time" else "Top director", many, posters)
                    "runtime" -> RewindFact(t.id, t.value.replace(" or longer", "+").replace(" to ", " \u2013 "), "Best length", t.sub.substringBefore(" at "), posters)
                    else -> RewindFact(t.id, t.value, "Top decade", many, posters)
                }
            } + listOfNotNull(crowd?.let { c ->
                val above = c.points.count { it.you - it.imdb > 0.05 }
                val below = c.points.count { it.imdb - it.you > 0.05 }
                // The film you differ on most, the way the line says.
                if (above >= below) RewindFact("crowd", "Kinder", "Than IMDb", "$above of ${c.points.size}", pick(c.points.sortedByDescending { it.you - it.imdb }.map { it.titleId }))
                else RewindFact("crowd", "Harsher", "Than IMDb", "$below of ${c.points.size}", pick(c.points.sortedByDescending { it.imdb - it.you }.map { it.titleId }))
            })
            val habits = listOfNotNull(
                d.setups?.let { s ->
                    val posters = pick(s.titles)
                    val best = s.rows.first()
                    if (s.even) RewindFact("setups", "Anywhere", "Best place", posters = posters)
                    else RewindFact("setups", best.place.label, "Best place", "${best.great} of ${best.rated}", posters)
                },
                d.watchlist?.let { w ->
                    // Never "2 of 150": a list is meant to be longer than anyone can watch, and it isn't a target.
                    if (w.seen.isNotEmpty()) RewindFact("watchlist", "Watchlist", "Watched from it", "${w.watched}", pick(w.seen.map { it.id }))
                    else if (w.longest.isNotEmpty()) RewindFact("watchlist", "Watchlist", "Waiting the longest", posters = pick(w.longest.map { it.first.id }))
                    else null
                },
            )
            return RewindFacts(taste, habits)
        }
    }
}

/** Everything Rewind shows for a span, worked out together off the main thread. */
data class RewindData(
    val glance: RewindStats.Glance?,
    val taste: RewindStats.Taste?,
    val tiles: List<RewindStats.Tile>,
    val setups: RewindStats.Setups?,
    val rhythm: RewindStats.Rhythm? = null,
    val watchlist: RewindStats.WatchStats? = null,
    val voice: RewindStats.Voice? = null,
    /** The front page's lines, under its cards. */
    val facts: RewindFacts = RewindFacts(emptyList(), emptyList()),
) {
    companion object {
        fun of(i: InsightInput) = RewindData(
            RewindStats.glance(i), RewindStats.taste(i), RewindStats.tiles(i), RewindStats.setups(i),
            RewindStats.rhythm(i), RewindStats.watchlist(i), RewindStats.voice(i),
        ).let { it.copy(facts = RewindFacts.of(it, RewindDetails.crowd(i))) }
    }
}
