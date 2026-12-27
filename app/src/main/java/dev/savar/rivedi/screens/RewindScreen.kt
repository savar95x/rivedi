package dev.savar.rivedi

import androidx.compose.foundation.clickable
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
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
 * The third tab (0.40): the period beside the title ([RewindPeriod]), then your year, one memory (on this day), your
 * taste with your best posters, your rhythm, a line with a fan of posters for each other answer ([RewindFacts]), and your words. The
 * Diary is your words, so it has no posters; this looks back at the films, so it does. The other charts are on the pages. Everything but the memory follows the period and hides until it has something true to
 * say. Counts only: no averaged score anywhere (CLAUDE.md, rule 5).
 */
@Composable
fun RewindScreen() {
    val nav = LocalNav.current
    val today = remember { LocalDate.now() }
    val diary = remember(Store.watches, Store.titles) { Store.diary() }
    val day = remember(diary) { Rewind.onThisDay(diary, today) }
    val year = InsightPrefs.year
    val past = year != null && year < today.year
    val data = rememberRewind(year)
    fun detail(id: String) = nav.open(Route.RewindDetail(id))

    val header = rememberQuickBarState()
    val period: (@Composable () -> Unit)? = if (diary.isEmpty()) null else ({ RewindPeriod() })
    Page("Rewind", serif = true, header = header, actions = { TabMenu() }, titleEnd = period) { pad ->
        val list = rememberKeptListState("rewind")
        androidx.compose.runtime.SideEffect { header.list = list }
        TopOnReselect(list)
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = headerHeight(), bottom = 32.dp),
        ) {
            if (diary.isEmpty()) {
                val restore = Drive.restore.shown
                if (restore != null) {
                    item("restore") { RestoringJournal(restore) }
                    return@LazyColumn
                }
                item("empty") {
                    Empty(
                        Icons.Rounded.History,
                        "Nothing to look back on yet",
                        "What you watched on this day and your numbers gather here as you log.",
                        null, {},
                    )
                }
                return@LazyColumn
            }

            // Always first: the numbers arrive a moment later, and without it they'd land above the top of the page.
            item("top") { Spacer(Modifier.height(8.dp)) }

            data?.glance?.let { g ->
                item("glance") { YearCard(g) { detail("year") } }
            }

            // One memory: a card for the first, and any others from the same day as rows under it. It's about today, so not
            // in a year that's over.
            if (day.watches.isNotEmpty() && !past) {
                item("day:head") {
                    Heading(if (day.exact) "On this day" else "This week, years ago", day.watches.singleOrNull()?.let { Rewind.yearsAgo(it, today).replaceFirstChar { c -> c.lowercase() } }.orEmpty())
                }
                day.watches.forEachIndexed { i, w ->
                    val t = Store.titles[w.titleId] ?: return@forEachIndexed
                    item(key = "otd:" + w.id) {
                        if (i == 0) OnThisDayHero(t, w, if (day.watches.size > 1) Rewind.yearsAgo(w, today) else null, dated = !day.exact)
                        else ListRowContent(t, w, fullRail(w), DIARY_SHAPE, best = false, onClick = { nav.open(Route.Entry(w.id)) }, modifier = Modifier, onLongClick = null)
                    }
                }
            }

            // Then the answers, a line each with the films behind it. The charts are on the pages they open.
            fun group(name: String, facts: List<RewindFact>) {
                itemsIndexed(facts, key = { k, _ -> "$name:$k" }) { k, fact ->
                    FactRow(fact, groupShape(k, facts.size), Modifier.padding(bottom = if (k == facts.lastIndex) 0.dp else ListGap)) { detail(fact.id) }
                }
            }
            val facts = data?.facts
            if (data?.taste != null || !facts?.taste.isNullOrEmpty()) {
                item("taste:head") { Heading("Your taste") }
                data?.taste?.let { t -> item("taste") { TasteCard(t) { detail("bands") } } }
                if (data?.taste != null && facts?.taste?.isNotEmpty() == true) item("taste:gap") { Spacer(Modifier.height(8.dp)) }
                group("taste", facts?.taste.orEmpty())
            }
            val rhythm = data?.rhythm
            if (rhythm != null || !facts?.habits.isNullOrEmpty()) {
                item("habits:head") { Heading("Your habits") }
                rhythm?.let { item("rhythm") { RhythmCard(it) { detail("rhythm") } } }
                if (rhythm != null && !facts?.habits.isNullOrEmpty()) item("habits:gap") { Spacer(Modifier.height(8.dp)) }
                group("habits", facts?.habits.orEmpty())
            }
            data?.voice?.let { v -> item("words:head") { Heading("Your words") }; item("words") { WordsCard(v) { detail("voice") } } }

        }
    }
}

private val CARD = RoundedCornerShape(28.dp)


/** Over each part of Rewind, as over every list; at its end a fact, or a way to all of them. */
@Composable
private fun Heading(name: String, aside: String = "", onAside: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 24.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp), maxLines = 1, modifier = Modifier.weight(1f).padding(start = CARD_PAD))
        if (aside.isEmpty()) return@Row
        Row(
            Modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).then(if (onAside != null) Modifier.clickable(onClick = onAside).padding(start = 12.dp, end = 8.dp) else Modifier.padding(end = CARD_PAD)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(aside, style = countStyle(), color = scheme.onSurfaceVariant, maxLines = 1)
            if (onAside != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp).size(20.dp))
        }
    }
}

/** One answer: the films behind it held like cards, the answer over the two words it answers, and its count. */
@Composable
private fun FactRow(f: RewindFact, shape: Shape, modifier: Modifier, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = shape, color = scheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = CARD_PAD, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PosterFan(f.posters.mapNotNull { Store.title(it) }, 42.dp, scheme.surfaceContainer)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                // Always one line: a long name is set smaller, never wrapped.
                Text(
                    f.value, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 19.sp, stepSize = 0.5.sp),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
                )
                Text(f.about, style = rowSub(), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (f.figure.isNotEmpty()) Text(f.figure, style = countStyle().copy(fontSize = 17.sp), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** What a box has to say, in a line or two: the voice of the page. Sans, like every word here; the monospace is for numbers and dates. */
@Composable
private fun Headline(text: String, modifier: Modifier = Modifier, size: Int = 23) = Text(
    text, modifier = modifier.fillMaxWidth(),
    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = (size * 1.26f).sp, letterSpacing = (-0.4).sp, lineBreak = LineBreak.Heading),
)

/** Every count on Rewind and its pages. */
@Composable
internal fun countStyle() = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont, letterSpacing = (-0.3).sp)

/** Your year first, the page's largest words and figures, and the months (or years). */
@Composable
private fun YearCard(g: RewindStats.Glance, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = CARD_PAD, end = CARD_PAD, top = 20.dp, bottom = 20.dp)) {
            g.sentence?.let { Headline(it, Modifier.padding(bottom = 22.dp), size = 27) }
            Row(Modifier.padding(bottom = 26.dp)) {
                listOf(g.films to "film", g.shows to "show", g.hours to "hour").forEach { (n, w) ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text("$n", style = MaterialTheme.typography.displayMedium.copy(fontFamily = MonoFont, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-1.8).sp), maxLines = 1)
                        Text(if (n == 1) w else w + "s", style = rowSub(), color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            CountBars(g, height = 88.dp)
        }
    }
}

/** Your taste in one look: what most of it was, your four best building up to the first, and how all of it fell. */
@Composable
private fun TasteCard(taste: RewindStats.Taste, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CARD_PAD)) {
            Headline(taste.phrase.before + taste.phrase.unbroken + taste.phrase.after, Modifier.padding(bottom = 20.dp))
            // One picture, not four films to press: the whole card opens one page.
            val best = taste.best.mapNotNull { (id, _) -> Store.title(id) }
            BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = "Your best: " + best.joinToString { it.name } }) {
                val front = maxWidth * 0.36f
                PosterStack(best, front, shows = if (best.size > 1) (maxWidth - front) / (best.size - 1) else 0.dp, ground = scheme.surfaceContainer)
            }
            BandStrip(taste, Modifier.padding(top = 20.dp))
        }
    }
}

/** When you watch: the sentence ("Fridays are for films."), a circle for each weekday, and every day of the year. */
@Composable
private fun RhythmCard(r: RewindStats.Rhythm, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = CARD_PAD, end = CARD_PAD, top = 22.dp, bottom = 22.dp)) {
            r.sentence?.let {
                Headline(it, Modifier.padding(bottom = 20.dp))
            }
            RhythmCharts(r)
        }
    }
}

/** Your voice and your words in one box, since they open one page: how long you talked, and what you keep saying, larger the more you say it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordsCard(v: RewindStats.Voice, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CARD_PAD)) {
            val memo = v.longest?.second?.takeIf { v.totalMs >= 60_000 }
            if (memo != null) {
                Headline("You talked for " + Fmt.talk(v.totalMs).replace(' ', '\u00a0') + ".", Modifier.padding(bottom = 18.dp))
                WaveBars(rememberWave(memo), Modifier.fillMaxWidth().height(44.dp), played = Brand.Coral)
            }
            if (memo != null && v.words.isNotEmpty()) Spacer(Modifier.height(20.dp))
            if (v.words.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                val sizes = listOf(27, 23, 20, 18, 16, 15)
                val shades = listOf(1f, 0.9f, 0.78f, 0.68f, 0.6f, 0.56f)
                v.words.take(sizes.size).forEachIndexed { k, (word, _) ->
                    Text(word, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium, fontSize = sizes[k].sp, lineHeight = (sizes[k] * 1.3f).sp, letterSpacing = (-0.3).sp), color = scheme.onSurface.copy(alpha = shades[k]))
                }
            }
        }
    }
}

/** Which days you watch, then every day of the year. */
@Composable
internal fun RhythmCharts(r: RewindStats.Rhythm) {
    if (r.weekdays.isNotEmpty()) { WeekCircles(r); Spacer(Modifier.height(24.dp)) }
    DayGrid(r)
}
