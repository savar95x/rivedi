package dev.savar.rivedi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Analytics over everything you've said and scored (0.45), all on the phone. Pure and tested: each insight is a
 * function that returns null until there's enough to say something true, so the screen never shows "not enough
 * data". 0.94.51: the insight cards left Rewind (see [RewindStats]); what's here feeds the year card and the sections
 * still to come. None of it averages a score (CLAUDE.md, rule 5).
 */
enum class Span(val label: String) { YEAR("This year"), ALL("All time") }

sealed interface Chart {
    /** Horizontal bars, longest = [max]. */
    data class Bars(val rows: List<Bar>, val max: Double) : Chart
    /** Vertical columns with a label under each (scores 1–10, days of the week, months). */
    data class Columns(val labels: List<String>, val counts: List<Int>, val hot: Int? = null) : Chart
    /** You vs the crowd on a 1–10 track. */
    data class Versus(val rows: List<VsRow>) : Chart
    /** A score that moved: from → to. */
    data class Change(val rows: List<ChangeRow>) : Chart
    data class Words(val words: List<Pair<String, Int>>) : Chart
    /** A few big numbers with a label under each. */
    data class Figures(val figures: List<Pair<String, String>>) : Chart
}

data class Bar(val label: String, val value: Double, val text: String, val hot: Boolean = false)
data class VsRow(val label: String, val me: Double, val crowd: Double)
data class ChangeRow(val label: String, val from: Double, val to: Double)

/** A film behind an insight, with what it contributed ("you 8.5 · IMDb 7.3"). */
data class Behind(val titleId: String, val note: String)

/** [film]: the one film the sentence is about (hot take, grew on you, changed your mind), so its card glows in that
 * film's colour (0.50); null when the insight is about many films. */
data class Insight(val id: String, val topic: String, val sentence: String, val chart: Chart, val behind: List<Behind>, val rank: Int, val film: String? = null)

class InsightInput(
    /** The whole diary (not deleted), newest first, as `Store.diary()` gives it. */
    val diary: List<Watch>,
    val titles: Map<String, Title>,
    val headline: String?,
    val imdb: (Title) -> Double?,
    val watchlist: List<Title>,
    val rewatchIds: Set<String>,
    /** The day it's worked out from: today, or 31 December of a year that's [past]. */
    val today: LocalDate,
    val span: Span,
    /** A year that's over: said in the past tense, with nothing about now. */
    val past: Boolean = false,
) {
    /** The same journal over all time. */
    internal fun all() = if (span == Span.ALL) this else InsightInput(diary, titles, headline, imdb, watchlist, rewatchIds, today, Span.ALL)
}

object Insights {
    const val MIN_FILMS = 5
    const val MIN_GROUP = 3
    const val MIN_DIRECTOR = 2

    // ---------- shared ----------

    fun f1(d: Double): String = Scores.text(d)
    private fun inSpan(i: InputView, w: Watch) = i.span == Span.ALL || (w.precision != Precision.UNKNOWN && w.date.year == i.today.year)

    /** Everything the insights share, worked out once per call. */
    private class InputView(src: InsightInput) {
        val span = src.span
        val today = src.today
        val titles = src.titles
        val headline = src.headline
        val imdbOf = src.imdb
        val src = src
        /** Finished watches in the span. */
        val done: List<Watch> = src.diary.filter { !it.watching && src.titles[it.titleId] != null && (span == Span.ALL || (it.precision != Precision.UNKNOWN && it.date.year == today.year)) }
        /** Each title once, with its latest scored watch in the span and that score (1–10). */
        val rated: List<Triple<Title, Watch, Double>> = run {
            val h = headline ?: return@run emptyList()
            done.groupBy { it.titleId }.mapNotNull { (id, ws) ->
                val w = ws.firstOrNull { h in it.scores } ?: return@mapNotNull null
                Triple(src.titles.getValue(id), w, w.scores.getValue(h) / 10.0)
            }
        }
        val dated: List<Watch> = done.filter { it.dated }
    }

    private val cache = object : ThreadLocal<Pair<InsightInput, InputView>>() {}
    private fun view(i: InsightInput): InputView = cache.get()?.takeIf { it.first === i }?.second ?: InputView(i).also { cache.set(i to it) }

    /** Directors as written on the title ("Joel Coen and Ethan Coen" counts for both). */
    fun people(credit: String): List<String> = credit.split(",", " and ", " & ").map { it.trim() }.filter { it.isNotEmpty() }

    // ---------- you vs the crowd ----------

    private fun pairs(i: InputView) = i.rated.mapNotNull { r -> i.imdbOf(r.first)?.let { Triple(named(r.first, r.second), r.third, it) } }

    /** A show is named by the part an entry covers, if only part (0.80): "Arcane · S2"; the whole show is just "Arcane". */
    internal fun named(t: Title, w: Watch): Title =
        if (t.kind == Kind.TV) Shows.part(w, t).takeIf { it.isNotBlank() }?.let { t.copy(name = "${t.name} · $it") } ?: t else t

    fun hotTakes(src: InsightInput): Insight? {
        val i = view(src)
        val p = pairs(i)
        if (p.size < MIN_FILMS) return null
        val loved = p.filter { it.second - it.third >= 1.0 }.sortedByDescending { it.second - it.third }
        val panned = p.filter { it.second - it.third <= -1.0 }.sortedBy { it.second - it.third }
        if (loved.isEmpty() && panned.isEmpty()) return null
        val biggest = (loved + panned).maxBy { abs(it.second - it.third) }
        val (t, me, them) = biggest
        val sentence = if (me > them) "Loved it, the crowd didn't: you gave ${t.name} ${f1(me)}, IMDb ${f1(them)}."
        else "Everyone loved it, you didn't: ${t.name}, ${f1(me)} to IMDb's ${f1(them)}."
        val rows = (loved.take(3) + panned.take(3)).map { VsRow(it.first.name, it.second, it.third) }
        return Insight(
            "hot-takes", "You vs the crowd", sentence, Chart.Versus(rows),
            (loved + panned).map { Behind(it.first.id, "you ${f1(it.second)} · IMDb ${f1(it.third)}") },
            rank = 100,
            film = t.id,
        )
    }

    // ---------- how opinions change ----------

    // 0.93.17: no "grew on you / faded" insight. Memorable says how memorable a film was, whatever its score; it was
    // never a second look at the Overall score (the owner: to change a score, change it). Only rewatches compare scores.

    fun changedMind(src: InsightInput): Insight? {
        val i = view(src)
        val h = i.headline ?: return null
        // Every scored watch of a title, oldest first; counted if its latest watch is in the span.
        val all = src.diary.filter { !it.watching && h in it.scores && src.titles[it.titleId] != null }
        val changes = all.groupBy { it.titleId }.mapNotNull { (id, ws) ->
            if (ws.size < 2 || !inSpan(i, ws.first())) return@mapNotNull null
            val first = ws.last().scores.getValue(h) / 10.0
            val last = ws.first().scores.getValue(h) / 10.0
            Triple(named(src.titles.getValue(id), ws.first()), first, last)
        }.sortedByDescending { abs(it.third - it.second) }
        if (changes.size < 2) return null
        val (t, a, b) = changes.first()
        val sentence = if (abs(b - a) < 0.2) "Rewatches don't change your mind: your scores hold steady."
        else "Rewatching changed your mind most on ${t.name}: ${f1(a)} → ${f1(b)}."
        return Insight(
            "changed", "How opinions change", sentence,
            Chart.Change(changes.take(5).map { ChangeRow(it.first.name, it.second, it.third) }),
            changes.map { Behind(it.first.id, "first ${f1(it.second)} → now ${f1(it.third)}") },
            rank = 50,
            film = t.id.takeIf { abs(b - a) >= 0.2 },
        )
    }

    // ---------- what you say ----------

    /** Words too common to say anything: English filler, and words every film review uses. */
    val STOP: Set<String> = ("a about above after again against all also am an and any are aren't as at be because been before being below " +
        "between both but by can can't cannot could couldn't did didn't do does doesn't doing don't down during each few for from further " +
        "had hadn't has hasn't have haven't having he he'd he'll he's her here here's hers herself him himself his how how's i i'd i'll " +
        "i'm i've if in into is isn't it it's its itself let's me more most mustn't my myself no nor not of off on once only or other " +
        "ought our ours ourselves out over own same shan't she she'd she'll she's should shouldn't so some such than that that's the " +
        "their theirs them themselves then there there's these they they'd they'll they're they've this those through to too under " +
        "until up very was wasn't we we'd we'll we're we've were weren't what what's when when's where where's which while who who's " +
        "whom why why's with won't would wouldn't you you'd you'll you're you've your yours yourself yourselves " +
        "film films movie movies show shows watch watched watching watch scene scenes like really just think thought thing things one " +
        "also bit lot kind know yeah gonna get got much even still make made way well actually pretty little something anything " +
        "everything said says say going goes went come comes came see saw seen time times feel felt part parts lot lots maybe though " +
        "yes okay ok um uh mean guess sort quite whole two first second third back now then again ever never always every").split(" ").toSet()

    private val WORD = Regex("[a-z][a-z']+")

    /** The words of what you wrote and said for a watch: thoughts (which hold your transcripts) and why this score. */
    fun tokens(w: Watch, t: Title?): List<String> {
        val own = t?.name?.lowercase()?.let { n -> WORD.findAll(n).map { it.value }.toSet() }.orEmpty()
        return WORD.findAll((w.thoughts + " " + w.why).lowercase()).map { it.value.trim('\'') }
            .filter { it.length >= 3 && it !in STOP && it !in own }.toList()
    }

    fun words(src: InsightInput): Insight? {
        val i = view(src)
        val texts = i.done.map { it to tokens(it, i.titles[it.titleId]) }.filter { it.second.isNotEmpty() }
        if (texts.size < MIN_FILMS) return null
        val counts = texts.flatMap { it.second }.groupingBy { it }.eachCount()
        val top = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(12)
        if (top.size < 3 || top.first().value < 2) return null
        val (w, n) = top.first()
        return Insight(
            "words", "What you say", "Your most-used word is “$w” ($n times), then “${top[1].key}” and “${top[2].key}”.",
            Chart.Words(top.map { it.key to it.value }),
            texts.filter { w in it.second }.map { Behind(it.first.titleId, "says “$w” ${it.second.count { x -> x == w }}×") }.distinctBy { it.titleId },
            rank = 60,
        )
    }

    fun memoTime(src: InsightInput): Insight? {
        val i = view(src)
        val withMemos = i.done.filter { it.memos.isNotEmpty() }
        if (withMemos.sumOf { it.memos.size } < MIN_GROUP) return null
        val byTitle = withMemos.groupBy { it.titleId }.mapValues { (_, ws) -> ws.sumOf { w -> w.memos.sumOf { it.durationMs } } }
        val total = byTitle.values.sum()
        val top = byTitle.entries.sortedByDescending { it.value }
        val (tid, ms) = top.first()
        val minutes = (total / 60_000.0)
        val name = i.titles.getValue(tid).name
        val films = byTitle.size
        val sentence = "You've talked for ${if (minutes >= 10) minutes.toInt().toString() else f1(minutes)} minutes about $films " +
            (if (films == 1) "title" else "titles") + if (films > 1) ", most about $name (${Fmt.duration(ms)})." else "."
        return Insight(
            "memo-time", "What you say", sentence,
            Chart.Bars(top.take(5).map { (id, v) -> Bar(i.titles.getValue(id).name, v.toDouble(), Fmt.duration(v), hot = id == tid) }, ms.toDouble()),
            top.map { Behind(it.key, Fmt.duration(it.value)) },
            rank = 45,
        )
    }

    // ---------- how and when you watch ----------

    fun weekdays(src: InsightInput): Insight? {
        val i = view(src)
        if (i.dated.size < 10) return null
        val counts = DayOfWeek.entries.map { d -> i.dated.count { it.date.dayOfWeek == d } }
        val top = counts.indices.maxBy { counts[it] }
        val day = DayOfWeek.entries[top].getDisplayName(TextStyle.FULL, Locale.getDefault())
        val even = counts[top] < 1.4 * i.dated.size / 7.0
        val sentence = if (even) "Any night is film night: your watches spread evenly across the week."
        else "$day is your film night: ${counts[top]} of ${i.dated.size} watches."
        return Insight(
            "weekdays", "How and when you watch", sentence,
            Chart.Columns(DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }, counts, hot = if (even) null else top),
            i.dated.filter { it.date.dayOfWeek == DayOfWeek.entries[top] }.map { Behind(it.titleId, Fmt.day(it.date)) },
            rank = 35,
        )
    }

    fun months(src: InsightInput): Insight? {
        val i = view(src)
        if (i.span == Span.YEAR || i.dated.size < 12) return null
        val counts = Month.entries.map { m -> i.dated.count { it.date.month == m } }
        val top = counts.indices.maxBy { counts[it] }
        val name = Month.entries[top].getDisplayName(TextStyle.FULL, Locale.getDefault())
        return Insight(
            "months", "How and when you watch", "You watch the most in $name: ${counts[top]} of ${i.dated.size} watches, across the years.",
            Chart.Columns(Month.entries.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }, counts, hot = top),
            i.dated.filter { it.date.month == Month.entries[top] }.map { Behind(it.titleId, Fmt.day(it.date)) },
            rank = 33,
        )
    }

    fun streaks(src: InsightInput): Insight? {
        val i = view(src)
        val days = i.dated.map { it.day }.distinct().sorted()
        if (days.size < MIN_FILMS) return null
        var best = 1; var run = 1; var bestEnd = days.first()
        var gap = 0L; var gapEnd = days.first()
        for (k in 1 until days.size) {
            val d = days[k] - days[k - 1]
            if (d == 1L) { run++ } else { run = 1 }
            if (run > best) { best = run; bestEnd = days[k] }
            if (d - 1 > gap) { gap = d - 1; gapEnd = days[k] }
        }
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
        val start = LocalDate.ofEpochDay(bestEnd - best + 1)
        val parts = listOfNotNull(
            if (best >= 2) "Your longest run: $best days in a row, from ${fmt.format(start)}." else null,
            if (gap >= 7) "Your longest gap: $gap days without a film." else null,
        )
        if (parts.isEmpty()) return null
        return Insight(
            "streaks", "How and when you watch", parts.joinToString(" "),
            Chart.Figures(listOfNotNull(("$best" to "days in a row").takeIf { best >= 2 }, ("$gap" to "days, longest gap").takeIf { gap >= 7 })),
            i.dated.filter { it.day in (bestEnd - best + 1)..bestEnd }.map { Behind(it.titleId, Fmt.day(it.date)) },
            rank = 30,
        )
    }

    // ---------- watchlist health ----------

    fun watchlist(src: InsightInput): Insight? {
        val i = view(src)
        val list = src.watchlist
        if (list.size < MIN_FILMS) return null
        val zone = ZoneId.systemDefault()
        fun year(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).year
        fun inSpanMs(ms: Long) = i.span == Span.ALL || year(ms) == i.today.year
        val fromList = i.done.filter { it.listedAt != null }
        val added = list.count { it.watchlistAt != null && inSpanMs(it.watchlistAt) } + src.diary.count { it.listedAt != null && inSpanMs(it.listedAt) }
        val watched = fromList.size
        val oldest = list.filter { it.watchlistAt != null && it.watchlistAt > 978_307_200_000L }.minByOrNull { it.watchlistAt!! }
        val waits = fromList.map { ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.listedAt!!).atZone(zone).toLocalDate(), it.date).coerceAtLeast(0) }
        val head = when {
            added > watched -> "Your watchlist is growing faster than you watch it: $added added, $watched watched from it."
            else -> "You're keeping up with your watchlist: $added added, $watched watched from it."
        }
        val since = oldest?.let { YearMonth.from(Instant.ofEpochMilli(it.watchlistAt!!).atZone(zone)).format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())) }
        val tail = oldest?.let { " ${it.name} has waited longest, since $since." }.orEmpty()
        val figures = listOfNotNull(
            "$added" to "added", "$watched" to "watched from it",
            (waits.takeIf { it.size >= MIN_GROUP }?.let { "${Math.round(it.average())}" to "days' wait, on average" }),
        )
        return Insight(
            "watchlist", "Watchlist", head + tail, Chart.Figures(figures),
            list.filter { it.watchlistAt != null }.sortedBy { it.watchlistAt }.map { Behind(it.id, "since " + YearMonth.from(Instant.ofEpochMilli(it.watchlistAt!!).atZone(zone)).format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))) },
            rank = 20,
        )
    }

    // ---------- year in film (0.46) ----------

    /** What the year card shows. Never any review text: only counts, scores and one word. */
    data class YearRecap(
        val year: Int,
        val films: Int,
        /** Shows finished (0.81: shows, not seasons). */
        val shows: Int,
        val hours: Int,
        val top: Pair<Title, Double>?,
        val hotTake: VsRow?,
        val grew: ChangeRow?,
        val word: String?,
    )

    /** The year card's facts for [year], from the same rules as the insights (so a thin year leaves parts out). */
    fun recap(diary: List<Watch>, titles: Map<String, Title>, headline: String?, imdb: (Title) -> Double?, year: Int): YearRecap {
        val input = InsightInput(diary, titles, headline, imdb, emptyList(), emptySet(), LocalDate.of(year, 12, 31), Span.YEAR)
        val i = view(input)
        val ids = i.done.map { it.titleId }.distinct().mapNotNull { titles[it] }
        val films = ids.filter { it.kind == Kind.MOVIE }
        val hours = i.done.filter { titles[it.titleId]?.kind == Kind.MOVIE }.sumOf { titles.getValue(it.titleId).runtime ?: 0 } / 60
        val top = i.rated.sortedWith(compareByDescending<Triple<Title, Watch, Double>> { it.third }.thenByDescending { it.second.day }).firstOrNull()?.let { it.first to it.third }
        val hot = (hotTakes(input)?.chart as? Chart.Versus)?.rows?.maxByOrNull { abs(it.me - it.crowd) }
        // A rewatch you scored higher than before (0.93.17; Memorable isn't a rescore).
        val grew = (changedMind(input)?.chart as? Chart.Change)?.rows?.filter { it.to > it.from }?.maxByOrNull { it.to - it.from }
        val word = (words(input)?.chart as? Chart.Words)?.words?.firstOrNull()?.first
        val shows = ids.count { it.kind == Kind.TV }
        return YearRecap(year, films.size, shows, hours, top, hot, grew, word)
    }
}

