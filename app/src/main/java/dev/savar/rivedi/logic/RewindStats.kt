package dev.savar.rivedi

import java.time.Month
import java.time.format.TextStyle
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
    }

    /** The span's watches, worked out once per call. */
    private class View(src: InsightInput) {
        val titles = src.titles
        val today = src.today
        val span = src.span
        /** Finished watches in the span (a watch whose year is known counts in that year, as the year page counts). */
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
    )

    /** The hero card: the four figures the year page counts, the months (or years) as bars, and one line about them. */
    fun glance(src: InsightInput): Glance? {
        val i = View(src)
        if (i.done.isEmpty()) return null
        val n = Rewind.numbers(i.done, i.titles, src.rewatchIds)
        val (bars, labels, hot, sentence) = if (i.span == Span.YEAR) {
            val dated = i.done.filter { it.dated }
            val counts = Month.entries.map { m -> dated.count { it.date.month == m } }
            val now = i.today.monthValue - 1
            val top = counts.indices.maxWith(compareBy<Int> { counts[it] }.thenBy { it })
            fun name(k: Int) = Month.entries[k].getDisplayName(TextStyle.FULL, Locale.getDefault())
            val line = when {
                dated.size < 2 -> null
                counts[now] >= counts[top] -> "${name(now)} is your biggest month yet."
                else -> "${name(top)} was your biggest month: ${counts[top]} ${if (counts[top] == 1) "watch" else "watches"}."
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
        return Glance(n.films, n.shows, n.filmHours + n.showHours, n.rewatches, bars, labels, hot, sentence)
    }

    private data class Quad(val a: List<Int>, val b: List<String>, val c: Int, val d: String?)

    // ---------- 4. Your taste ----------

    data class Taste(
        /** Goated to Not my type, each with how many titles landed there; unrated left out. */
        val bands: List<Pair<Band, Int>>,
        val rated: Int,
        val phrase: Phrase,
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
        return Taste(counts, i.rated.size, Phrase(before, lead.label, after))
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
        return listOfNotNull(genre(i), director(i), sweetSpot(i), decade(i))
    }

    private fun greatLine(n: Int, g: Int, noun: String) = if (g > 0) "$n $noun · $g Great or better" else "$n $noun"

    private fun genre(i: View): Tile? {
        val by = i.seen.flatMap { t -> Genres.of(t).map { it to t } }.groupBy({ it.first }, { it.second })
        val (g, ts) = by.entries.maxWithOrNull(compareBy<Map.Entry<String, List<Title>>> { it.value.size }.thenByDescending { it.key }) ?: return null
        if (ts.size < Insights.MIN_GROUP) return null
        return Tile("genre", "Most watched", g, greatLine(ts.size, ts.count { it.id in i.great }, noun(ts)), ts.map { it.id })
    }

    private fun director(i: View): Tile? {
        val by = i.seen.filter { it.kind == Kind.MOVIE }.flatMap { t -> Insights.people(t.credit).map { it to t } }.groupBy({ it.first }, { it.second })
        val (d, ts) = by.entries.maxWithOrNull(
            compareBy<Map.Entry<String, List<Title>>> { it.value.size }.thenBy { e -> e.value.count { it.id in i.great } }.thenByDescending { it.key },
        ) ?: return null
        if (ts.size < Insights.MIN_DIRECTOR) return null
        val g = ts.count { it.id in i.great }
        val sub = if (g == ts.size) "${ts.size} films, all Great+" else greatLine(ts.size, g, "films")
        return Tile("director", "Your director", d, sub, ts.map { it.id })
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
        return Tile("runtime", "Sweet spot", label, "$g of ${rs.size} Great or better", rs.sortedByDescending { it.third }.map { it.first.id })
    }

    private fun decade(i: View): Tile? {
        val by = i.seen.filter { it.year != null }.groupBy { it.year!! / 10 * 10 }
        val ranked = by.entries.sortedWith(compareByDescending<Map.Entry<Int, List<Title>>> { it.value.size }.thenByDescending { it.key })
        val top = ranked.firstOrNull() ?: return null
        if (top.value.size < Insights.MIN_GROUP) return null
        val next = ranked.getOrNull(1)
        val sub = "${top.value.size} ${noun(top.value)}" + (next?.let { " · then the ${it.key}s" } ?: "")
        return Tile("decade", "Decade", "The ${top.key}s", sub, top.value.map { it.id })
    }

    /** A band's range in scores, for the legend: "9.0+", "8.0–8.9", "under 6.0". */
    fun range(b: Band): String = when (b) {
        Band.GOAT -> Scores.text(90) + "+"
        Band.TOP -> Scores.text(80) + "\u2013" + Scores.text(89)
        Band.HIGH -> Scores.text(70) + "\u2013" + Scores.text(79)
        Band.MID -> Scores.text(60) + "\u2013" + Scores.text(69)
        Band.LOW -> "under " + Scores.text(60)
        Band.NONE -> ""
    }

    // ---------- 5. How you watch ----------

    data class SetupRow(val place: WatchPlace, val great: Int, val rated: Int) {
        val share: Double get() = great.toDouble() / rated
    }

    data class Setups(val rows: List<SetupRow>, val phrase: Phrase)

    /** Where a film lands: "at the cinema", "on a TV or laptop". */
    internal fun where(p: WatchPlace): String = when (p) {
        WatchPlace.CINEMA -> "at the cinema"
        WatchPlace.HOME_THEATRE -> "in your home theatre"
        WatchPlace.TV_LAPTOP -> "on a TV or laptop"
        WatchPlace.PHONE -> "on your phone"
    }

    /** Per setup, how many rated titles were Great or better, best first. Only once two setups hold 3 or more. */
    fun setups(src: InsightInput): Setups? {
        val i = View(src)
        val rows = WatchPlace.entries.mapNotNull { p ->
            val rs = i.rated.filter { HowWatched.place(it.second) == p }
            rs.takeIf { it.size >= Insights.MIN_GROUP }?.let { SetupRow(p, it.count { r -> r.third >= 80 }, it.size) }
        }.sortedWith(compareByDescending<SetupRow> { it.share }.thenByDescending { it.rated }.thenBy { it.place.ordinal })
        if (rows.size < 2) return null
        val best = rows.first()
        val phrase = if (best.share - rows.last().share < 0.15) Phrase("Where you watch barely changes how a film lands with you.")
        else Phrase("Your best nights are ${where(best.place)}: ${best.great} of ${best.rated} were Great or better.")
        return Setups(rows, phrase)
    }

    // ---------- 3. A line you kept ----------

    /** The lines the card deals from: those kept in the span, or every line when the span has none. */
    fun linePool(all: List<Pair<Title, Line>>, span: Span, year: Int): List<Pair<Title, Line>> {
        if (span == Span.ALL) return all
        val zone = java.time.ZoneId.systemDefault()
        return all.filter { java.time.Instant.ofEpochMilli(it.second.createdAt).atZone(zone).year == year }.ifEmpty { all }
    }
}

/** Everything Rewind shows for a span, worked out together off the main thread. */
data class RewindData(
    val glance: RewindStats.Glance?,
    val taste: RewindStats.Taste?,
    val tiles: List<RewindStats.Tile>,
    val setups: RewindStats.Setups?,
) {
    companion object {
        fun of(i: InsightInput) = RewindData(RewindStats.glance(i), RewindStats.taste(i), RewindStats.tiles(i), RewindStats.setups(i))
    }
}
