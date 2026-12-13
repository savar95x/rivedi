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
import kotlin.math.sqrt

/**
 * Analytics over everything you've said and scored (0.45), all on the phone. Pure and tested: each insight is a
 * function that returns null until there's enough to say something true (at least 5 films for averages, 3 per group
 * for comparisons, 2 films per director), so the screen never shows "not enough data". One decimal everywhere.
 * [Insights.all] returns them most interesting first.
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
    data class TwoWords(val high: List<String>, val low: List<String>) : Chart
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
    val today: LocalDate,
    val span: Span,
)

object Insights {
    const val MIN_FILMS = 5
    const val MIN_GROUP = 3
    const val MIN_DIRECTOR = 2

    fun all(i: InsightInput): List<Insight> = listOfNotNull(
        hotTakes(i), genres(i), grewOnYou(i), scale(i), loveWords(i), crowd(i), directors(i), talkVsScore(i),
        words(i), runtime(i), context(i), changedMind(i), memoTime(i), decades(i), weekdays(i), months(i), streaks(i),
        filmsVsShows(i), watchlist(i),
    ).sortedByDescending { it.rank }

    fun one(i: InsightInput, id: String): Insight? = all(i).firstOrNull { it.id == id }

    // ---------- shared ----------

    fun f1(d: Double): String = Scores.text(d)
    private fun signed(d: Double) = (if (d >= 0) "+" else "−") + f1(abs(d))
    private fun mean(xs: Collection<Double>) = xs.sum() / xs.size
    private fun sd(xs: Collection<Double>): Double { val m = mean(xs); return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size) }
    private fun quantile(sorted: List<Double>, q: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val p = q * (sorted.size - 1)
        val lo = p.toInt(); val hi = minOf(lo + 1, sorted.lastIndex)
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (p - lo)
    }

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

    // ---------- how you rate ----------

    fun scale(src: InsightInput): Insight? {
        val i = view(src)
        val scores = i.rated.map { it.third }
        if (scores.size < MIN_FILMS) return null
        val m = mean(scores)
        val sorted = scores.sorted()
        val lo = quantile(sorted, 0.25); val hi = quantile(sorted, 0.75)
        val spread = sd(scores)
        val lead = when {
            m >= 7.5 -> "You score generously"
            m <= 5.5 -> "You're a tough marker"
            else -> "You score down the middle"
        }
        val tail = when {
            spread < 0.8 -> ", and keep it tight: most films land between ${f1(lo)} and ${f1(hi)}."
            spread > 1.8 -> ", and use the whole scale: anywhere from ${f1(sorted.first())} to ${f1(sorted.last())}."
            else -> ", most films between ${f1(lo)} and ${f1(hi)}."
        }
        val counts = (1..10).map { b -> scores.count { s -> s.toInt().coerceIn(1, 10) == b } }
        return Insight(
            "scale", "How you rate", "$lead: ${f1(m)} on average$tail",
            Chart.Columns((1..10).map { it.toString() }, counts, hot = counts.indices.maxBy { counts[it] }),
            i.rated.sortedByDescending { it.third }.map { Behind(it.first.id, f1(it.third)) },
            rank = 85,
        )
    }

    fun genres(src: InsightInput): Insight? {
        val i = view(src)
        val byGenre = i.rated.flatMap { r -> Genres.of(r.first).map { it to r } }.groupBy({ it.first }, { it.second })
            .filterValues { it.size >= MIN_GROUP }
        if (byGenre.size < 2) return null
        val avg = byGenre.mapValues { (_, rs) -> mean(rs.map { it.third }) }
        // Most watched by every finished title in the span, rated or not.
        val watched = i.done.map { it.titleId }.distinct().mapNotNull { i.titles[it] }
            .flatMap { Genres.of(it) }.groupingBy { it }.eachCount().filterKeys { it in byGenre }
        val most = watched.maxByOrNull { it.value }?.key ?: return null
        val top = avg.maxBy { it.value }.key
        val sentence = if (most == top) "$top is what you watch most and rate highest: ${f1(avg.getValue(top))} on average."
        else "You watch the most $most, but rate $top highest: ${f1(avg.getValue(top))} on average."
        val rows = avg.entries.sortedByDescending { it.value }.take(6).map { (g, a) -> Bar(g, a, "${f1(a)} · ${byGenre.getValue(g).size}", hot = g == top) }
        return Insight(
            "genres", "How you rate", sentence, Chart.Bars(rows, 10.0),
            byGenre.getValue(top).sortedByDescending { it.third }.map { Behind(it.first.id, "$top · ${f1(it.third)}") },
            rank = 95,
        )
    }

    /** Directors as written on the title ("Joel Coen and Ethan Coen" counts for both). */
    fun people(credit: String): List<String> = credit.split(",", " and ", " & ").map { it.trim() }.filter { it.isNotEmpty() }

    fun directors(src: InsightInput): Insight? {
        val i = view(src)
        val by = i.rated.filter { it.first.kind == Kind.MOVIE }.flatMap { r -> people(r.first.credit).map { it to r } }
            .groupBy({ it.first }, { it.second }).filterValues { it.size >= MIN_DIRECTOR }
        if (by.isEmpty()) return null
        val avg = by.mapValues { (_, rs) -> mean(rs.map { it.third }) }.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenByDescending { by.getValue(it.key).size })
        val (top, a) = avg.first()
        val n = by.getValue(top).size
        return Insight(
            "directors", "How you rate", "$top is your highest-rated director: ${f1(a)} across $n films.",
            Chart.Bars(avg.take(5).map { (d, v) -> Bar(d, v, "${f1(v)} · ${by.getValue(d).size}", hot = d == top) }, 10.0),
            by.getValue(top).sortedByDescending { it.third }.map { Behind(it.first.id, f1(it.third)) },
            rank = 70,
        )
    }

    fun decades(src: InsightInput): Insight? {
        val i = view(src)
        val by = i.rated.filter { it.first.year != null }.groupBy { it.first.year!! / 10 * 10 }.filterValues { it.size >= MIN_GROUP }
        if (by.size < 2) return null
        val avg = by.mapValues { (_, rs) -> mean(rs.map { it.third }) }
        val top = avg.maxBy { it.value }.key
        return Insight(
            "decades", "How you rate", "You favour the ${top}s: ${f1(avg.getValue(top))} on average.",
            Chart.Bars(avg.entries.sortedBy { it.key }.map { (d, v) -> Bar("${d}s", v, "${f1(v)} · ${by.getValue(d).size}", hot = d == top) }, 10.0),
            by.getValue(top).sortedByDescending { it.third }.map { Behind(it.first.id, f1(it.third)) },
            rank = 40,
        )
    }

    // ---------- you vs the crowd ----------

    private fun pairs(i: InputView) = i.rated.mapNotNull { r -> i.imdbOf(r.first)?.let { Triple(named(r.first, r.second), r.third, it) } }

    /** A show is named by the part an entry covers, if only part (0.80): "Arcane · S2"; the whole show is just "Arcane". */
    internal fun named(t: Title, w: Watch): Title =
        if (t.kind == Kind.TV) Shows.part(w, t).takeIf { it.isNotBlank() }?.let { t.copy(name = "${t.name} · $it") } ?: t else t

    fun crowd(src: InsightInput): Insight? {
        val i = view(src)
        val p = pairs(i)
        if (p.size < MIN_FILMS) return null
        val d = mean(p.map { it.second - it.third })
        val sentence = when {
            abs(d) < 0.15 -> "You score almost exactly like IMDb's crowd: within ${f1(abs(d))} on average."
            d > 0 -> "You rate ${f1(d)} higher than IMDb on average."
            else -> "You rate ${f1(-d)} lower than IMDb on average."
        }
        return Insight(
            "crowd", "You vs the crowd", sentence,
            Chart.Figures(listOf(signed(d) to "vs IMDb", f1(mean(p.map { it.second })) to "your average", f1(mean(p.map { it.third })) to "IMDb's")),
            p.sortedByDescending { it.second - it.third }.map { Behind(it.first.id, "you ${f1(it.second)} · IMDb ${f1(it.third)}") },
            rank = 75,
        )
    }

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

    fun grewOnYou(src: InsightInput): Insight? {
        val i = view(src)
        val h = i.headline ?: return null
        val both = i.done.filter { h in it.scores && "memorable" in it.scores && h != "memorable" }
            .distinctBy { it.titleId }.map { Triple(named(i.titles.getValue(it.titleId), it), it.scores.getValue(h) / 10.0, it.scores.getValue("memorable") / 10.0) }
        if (both.size < MIN_GROUP) return null
        val moved = both.sortedByDescending { abs(it.third - it.second) }
        val (t, from, to) = moved.first()
        if (abs(to - from) < 0.2) return null
        val grew = both.count { it.third > it.second }
        val sentence = if (to > from) "${t.name} grew on you most: ${f1(from)} → ${f1(to)} a few days later" + (if (grew * 2 > both.size) ", and most films do." else ".")
        else "${t.name} faded most: ${f1(from)} → ${f1(to)} a few days later" + (if (grew * 2 < both.size) ", and most films do." else ".")
        return Insight(
            "grew", "How opinions change", sentence,
            Chart.Change(moved.take(5).map { ChangeRow(it.first.name, it.second, it.third) }),
            moved.map { Behind(it.first.id, "${f1(it.second)} → ${f1(it.third)}") },
            rank = 90,
            film = t.id,
        )
    }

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

    fun loveWords(src: InsightInput): Insight? {
        val i = view(src)
        val h = i.headline ?: return null
        val docs = i.done.filter { h in it.scores }.map { Triple(it, it.scores.getValue(h) / 10.0, tokens(it, i.titles[it.titleId]).toSet()) }.filter { it.third.isNotEmpty() }
        if (docs.size < MIN_FILMS) return null
        val sorted = docs.map { it.second }.sorted()
        val hiCut = quantile(sorted, 2.0 / 3); val loCut = quantile(sorted, 1.0 / 3)
        val high = docs.filter { it.second >= hiCut }; val low = docs.filter { it.second <= loCut && it.second < hiCut }
        if (high.size < MIN_GROUP || low.size < MIN_GROUP) return null
        fun df(group: List<Triple<Watch, Double, Set<String>>>) = group.flatMap { it.third }.groupingBy { it }.eachCount()
        val dh = df(high); val dl = df(low)
        fun distinctive(a: Map<String, Int>, an: Int, b: Map<String, Int>, bn: Int) = a.filter { it.value >= 2 }
            .map { (w, c) -> w to ((c + 0.5) / an) / (((b[w] ?: 0) + 0.5) / bn) }.filter { it.second > 1.5 }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first }).take(4).map { it.first }
        val hw = distinctive(dh, high.size, dl, low.size); val lw = distinctive(dl, low.size, dh, high.size)
        if (hw.isEmpty() && lw.isEmpty()) return null
        fun q(ws: List<String>) = ws.take(2).joinToString(" and ") { "“$it”" }
        val sentence = when {
            hw.isNotEmpty() && lw.isNotEmpty() -> "When you love a film you say ${q(hw)}; when you don't, ${q(lw)}."
            hw.isNotEmpty() -> "When you love a film you say ${q(hw)}."
            else -> "When a film lets you down you say ${q(lw)}."
        }
        return Insight(
            "love-words", "What you say", sentence, Chart.TwoWords(hw, lw),
            (high.filter { it.third.any { w -> w in hw } } + low.filter { it.third.any { w -> w in lw } })
                .map { Behind(it.first.titleId, f1(it.second) + " · " + it.third.filter { w -> w in hw || w in lw }.joinToString(", ")) },
            rank = 80,
        )
    }

    fun talkVsScore(src: InsightInput): Insight? {
        val i = view(src)
        val h = i.headline ?: return null
        val talked = i.done.filter { h in it.scores && it.memos.isNotEmpty() }.map { Triple(it, it.scores.getValue(h) / 10.0, it.memos.sumOf { m -> m.durationMs }) }
        if (talked.size < MIN_FILMS) return null
        val median = quantile(talked.map { it.second }.sorted(), 0.5)
        val hi = talked.filter { it.second > median }; val lo = talked.filter { it.second <= median }
        if (hi.size < MIN_GROUP || lo.size < MIN_GROUP) return null
        val hm = hi.map { it.third.toDouble() }.average(); val lm = lo.map { it.third.toDouble() }.average()
        val ratio = hm / lm.coerceAtLeast(1.0)
        val sentence = when {
            ratio >= 1.25 -> "You talk longest about films you love: ${Fmt.duration(hm.toLong())} on average above ${f1(median)}, ${Fmt.duration(lm.toLong())} below."
            ratio <= 0.8 -> "You talk longest about films that let you down: ${Fmt.duration(lm.toLong())} on average at ${f1(median)} or below, ${Fmt.duration(hm.toLong())} above."
            else -> "You talk about as long whatever you thought: about ${Fmt.duration(((hm + lm) / 2).toLong())} a film."
        }
        return Insight(
            "talk-score", "What you say", sentence,
            Chart.Bars(listOf(Bar("Above ${f1(median)}", hm, Fmt.duration(hm.toLong()), hot = hm >= lm), Bar("${f1(median)} or below", lm, Fmt.duration(lm.toLong()), hot = lm > hm)), maxOf(hm, lm)),
            talked.sortedByDescending { it.third }.map { Behind(it.first.titleId, "${Fmt.duration(it.third)} · ${f1(it.second)}") },
            rank = 65,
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

    /** Runtime buckets for the sweet spot. */
    private val LENGTHS = listOf("Under 100 min" to (0 until 100), "100–129 min" to (100 until 130), "130–159 min" to (130 until 160), "160 min or more" to (160 until 10_000))

    fun runtime(src: InsightInput): Insight? {
        val i = view(src)
        val films = i.rated.filter { it.first.kind == Kind.MOVIE && it.first.runtime != null }
        val by = LENGTHS.associate { (label, r) -> label to films.filter { it.first.runtime!! in r } }.filterValues { it.size >= MIN_GROUP }
        if (by.size < 2) return null
        val avg = by.mapValues { (_, rs) -> mean(rs.map { it.third }) }
        val (top, a) = avg.maxBy { it.value }
        val second = avg.filterKeys { it != top }.values.max()
        val sentence = if (a - second >= 0.3) "Your sweet spot is ${top.replace(" min", " minutes").replace("Under", "under")}: ${f1(a)} on average."
        else "Length doesn't sway you: short or long, your scores are about the same."
        return Insight(
            "runtime", "How and when you watch", sentence,
            Chart.Bars(LENGTHS.mapNotNull { (l, _) -> avg[l]?.let { v -> Bar(l, v, "${f1(v)} · ${by.getValue(l).size}", hot = l == top && a - second >= 0.3) } }, 10.0),
            by.getValue(top).sortedByDescending { it.third }.map { Behind(it.first.id, "${Fmt.runtime(it.first.runtime)} · ${f1(it.third)}") },
            rank = 55,
        )
    }

    fun filmsVsShows(src: InsightInput): Insight? {
        val i = view(src)
        val ids = i.done.map { it.titleId }.distinct().mapNotNull { i.titles[it] }
        val films = ids.count { it.kind == Kind.MOVIE }; val shows = ids.count { it.kind == Kind.TV }
        if (films + shows < MIN_FILMS) return null
        val fr = i.rated.filter { it.first.kind == Kind.MOVIE }.map { it.third }
        val sr = i.rated.filter { it.first.kind == Kind.TV }.map { it.third }
        val sentence = if (fr.size >= MIN_GROUP && sr.size >= MIN_GROUP) {
            val f = mean(fr); val s = mean(sr)
            when {
                abs(f - s) < 0.3 -> "Films and shows score about the same with you: ${f1(f)} and ${f1(s)}."
                s > f -> "Shows score higher with you: ${f1(s)} to ${f1(f)} for films."
                else -> "Films score higher with you: ${f1(f)} to ${f1(s)} for shows."
            }
        } else if (shows == 0) "All films: $films of them." else if (films == 0) "All shows: $shows of them."
        else "Mostly ${if (films >= shows) "films" else "shows"}: $films " + (if (films == 1) "film" else "films") + ", $shows " + (if (shows == 1) "show" else "shows") + "."
        return Insight(
            "films-shows", "How and when you watch", sentence,
            Chart.Bars(listOf(Bar("Films", films.toDouble(), "$films", hot = films >= shows), Bar("Shows", shows.toDouble(), "$shows", hot = shows > films)), maxOf(films, shows).toDouble()),
            ids.map { Behind(it.id, it.kind.label) },
            rank = 25,
        )
    }

    /**
     * Where and with whom (0.93.16: only Where / With, read through [HowWatched], old detail included): at the cinema vs
     * elsewhere, or alone vs with others, whichever splits your scores most. Only once both sides of a split hold
     * [MIN_FILMS] rated watches, and the gap is at least 0.3: otherwise nothing.
     */
    fun context(src: InsightInput): Insight? {
        val i = view(src)
        data class Split(val cinema: Boolean, val a: List<Triple<Title, Watch, Double>>, val b: List<Triple<Title, Watch, Double>>)
        val placed = i.rated.filter { HowWatched.place(it.second) != null }
        val withWho = i.rated.filter { HowWatched.company(it.second) != null }
        val splits = listOfNotNull(
            placed.partition { HowWatched.place(it.second) == WatchPlace.CINEMA }.let { (a, b) -> Split(true, a, b).takeIf { a.size >= MIN_FILMS && b.size >= MIN_FILMS } },
            withWho.partition { HowWatched.company(it.second) == WatchCompany.ALONE }.let { (a, b) -> Split(false, a, b).takeIf { a.size >= MIN_FILMS && b.size >= MIN_FILMS } },
        )
        if (splits.isEmpty()) return null
        val s = splits.maxBy { abs(mean(it.a.map { x -> x.third }) - mean(it.b.map { x -> x.third })) }
        val am = mean(s.a.map { it.third }); val bm = mean(s.b.map { it.third }); val d = am - bm
        val (aLabel, bLabel) = if (s.cinema) "at the cinema" to "elsewhere" else "watching alone" to "with others"
        // A difference too small to matter isn't an insight: hide it rather than say "barely matters".
        if (abs(d) < 0.3) return null
        val sentence = "You rate ${f1(abs(d))} ${if (d > 0) "higher" else "lower"} $aLabel: ${f1(am)} to ${f1(bm)} $bLabel."
        fun what(w: Watch) = if (s.cinema) HowWatched.place(w)?.label.orEmpty() else HowWatched.company(w)?.label.orEmpty()
        return Insight(
            "context", "How and when you watch", sentence,
            Chart.Bars(listOf(Bar(aLabel.replaceFirstChar { it.uppercase() }, am, "${f1(am)} · ${s.a.size}", hot = d > 0), Bar(bLabel.replaceFirstChar { it.uppercase() }, bm, "${f1(bm)} · ${s.b.size}", hot = d < 0)), 10.0),
            (s.a + s.b).sortedByDescending { it.third }.map { Behind(it.first.id, "${what(it.second)} · ${f1(it.third)}") },
            rank = 50,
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
        val grew = (grewOnYou(input)?.chart as? Chart.Change)?.rows?.filter { it.to > it.from }?.maxByOrNull { it.to - it.from }
        val word = (words(input)?.chart as? Chart.Words)?.words?.firstOrNull()?.first
        val shows = ids.count { it.kind == Kind.TV }
        return YearRecap(year, films.size, shows, hours, top, hot, grew, word)
    }
}

