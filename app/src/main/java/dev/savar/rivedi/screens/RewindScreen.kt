package dev.savar.rivedi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Looking back (0.40), pure logic: what you watched on this day in earlier years, and your numbers. Tested in
 * ModelTest; the screen below only lays it out. There is no averaged score here on purpose (see CLAUDE.md, rule 5).
 */
object Rewind {
    /** Watches on today's date in earlier years, newest first. [exact] is false when it fell back to this week. */
    data class OnThisDay(val exact: Boolean, val watches: List<Watch>)

    fun onThisDay(diary: List<Watch>, today: LocalDate): OnThisDay {
        val earlier = diary.filter { it.dated && !it.watching && it.date.year < today.year }
        val exact = earlier.filter { it.date.monthValue == today.monthValue && it.date.dayOfMonth == today.dayOfMonth }
        if (exact.isNotEmpty()) return OnThisDay(true, exact.sortedByDescending { it.day })
        // Nothing on the day itself: the same week (three days either side), in any earlier year.
        val week = earlier.filter { w ->
            val sameDay = runCatching { w.date.withYear(today.year) }.getOrNull() ?: return@filter false
            abs(ChronoUnit.DAYS.between(today, sameDay)) <= 3
        }
        return OnThisDay(false, week.sortedByDescending { it.day })
    }

    data class Numbers(
        val films: Int,
        /** Shows finished (0.81: shows count as shows, not seasons). */
        val shows: Int,
        /** Hours of film (runtime × film watches). */
        val filmHours: Int,
        /** Hours of shows (0.76): only seasons whose episodes TVmaze counted and whose runtime is known. */
        val showHours: Int = 0,
        val rewatches: Int,
        /** Year → finished watches that year, newest first; undated watches aren't in it. */
        val byYear: List<Pair<Int, Int>>,
        /** The three genres you've watched most, by finished watches. */
        val topGenres: List<String>,
        /** The month with the most finished watches, and how many (null with none dated). */
        val busiest: Pair<YearMonth, Int>?,
    )

    fun numbers(diary: List<Watch>, titles: Map<String, Title>, rewatchIds: Set<String>): Numbers {
        val done = diary.filter { !it.watching && titles[it.titleId] != null }
        val kindOf = { w: Watch -> titles.getValue(w.titleId).kind }
        val films = done.filter { kindOf(it) == Kind.MOVIE }
        return Numbers(
            films = films.map { it.titleId }.distinct().size,
            shows = done.filter { kindOf(it) == Kind.TV }.map { it.titleId }.distinct().size,
            filmHours = films.sumOf { titles.getValue(it.titleId).runtime ?: 0 } / 60,
            showHours = done.filter { kindOf(it) == Kind.TV }.sumOf { Shows.minutes(it, titles.getValue(it.titleId)) ?: 0 } / 60,
            rewatches = done.count { it.id in rewatchIds },
            byYear = done.mapNotNull { it.year }.groupingBy { it }.eachCount().toList().sortedByDescending { it.first },
            topGenres = done.flatMap { Genres.of(titles.getValue(it.titleId)) }.groupingBy { it }.eachCount()
                .toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(3).map { it.first },
            busiest = done.filter { it.dated }.groupingBy { YearMonth.from(it.date) }.eachCount()
                .maxWithOrNull(compareBy<Map.Entry<YearMonth, Int>> { it.value }.thenBy { it.key })?.let { it.key to it.value },
        )
    }

    fun yearsAgo(w: Watch, today: LocalDate): String {
        val n = today.year - w.date.year
        return if (n == 1) "A year ago" else "$n years ago"
    }
}

/**
 * The third tab (0.40, replacing Lines): looking back. On this day, the lines you've kept (the deck, with all of
 * them a tap away), and your numbers. The owner's later analysis goes here too.
 */
@Composable
fun RewindScreen(onPast: () -> Unit) {
    val nav = LocalNav.current
    val today = remember { LocalDate.now() }
    val diary = remember(Store.watches, Store.titles) { Store.diary() }
    val day = remember(diary) { Rewind.onThisDay(diary, today) }
    val lines = remember(Store.titles) { Store.lines() }
    val deck = remember(lines, LinesPrefs.seed) { deal(lines, LinesPrefs.seed) }
    val insights = rememberInsights(InsightPrefs.span)

    Page("Rewind", serif = true, actions = { TabMenu(onPast) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = rememberKeptListState("rewind"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            if (diary.isEmpty() && lines.isEmpty()) {
                item("empty") {
                    Empty(
                        Icons.Rounded.History,
                        "Nothing to look back on yet",
                        "What you watched on this day, the lines you kept and your numbers gather here as you log.",
                        null, {},
                    )
                }
                return@LazyColumn
            }

            if (day.watches.isNotEmpty()) {
                item("day:head") { Heading(if (day.exact) "On this day" else "This week, years ago") }
                day.watches.forEachIndexed { i, w ->
                    val t = Store.titles[w.titleId] ?: return@forEachIndexed
                    item(key = "otd:" + w.id) {
                        // The same hero as the Diary's card slot (0.89): how long ago, the name, the day, the score.
                        Box(Modifier.padding(bottom = if (i == day.watches.lastIndex) 0.dp else 8.dp)) {
                            MemoryHero(t, w, Rewind.yearsAgo(w, today))
                        }
                    }
                }
                // No "2 years ago" caption under the group (0.81): the heading and the rows' dates already say it.
            }

            if (lines.isNotEmpty()) {
                item("lines:head") {
                    Heading(
                        "Lines",
                        trailing = if (lines.size == 1) "1 line" else "All ${lines.size}",
                        onTrailing = { nav.open(Route.AllLines) },
                    )
                }
                item("lines:deck") { Deck(deck) { t -> nav.open(Route.FilmLines(t.id)) } }
            }

            // Insights (0.45): the most interesting first, each hidden until there's enough to say something true.
            if (diary.isNotEmpty()) {
                item("insights:head") {
                    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Insights",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f).padding(start = CONTENT_INSET),
                        )
                        SpanSwitch(InsightPrefs.span) { InsightPrefs.span = it }
                    }
                }
                val shown = insights
                if (shown != null) {
                    shown.forEach { ins ->
                        item(key = "ins:" + ins.id) {
                            Box(Modifier.padding(bottom = 12.dp)) {
                                InsightCard(ins) { nav.open(Route.InsightDetail(ins.id, InsightPrefs.span)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())

@Composable
private fun Heading(label: String, trailing: String? = null, onTrailing: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).padding(start = CONTENT_INSET),
        )
        if (trailing != null) {
            TextButton(onClick = onTrailing) {
                Text(trailing)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
        }
    }
}

