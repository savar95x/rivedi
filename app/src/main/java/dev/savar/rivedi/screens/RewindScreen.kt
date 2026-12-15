@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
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
 * The third tab (0.40), one page since 0.94.51 (the owner's mockups): the period line ("2026   All time"), your year
 * at a glance, on this day, a line you kept, your taste and how you watch. Every section follows the period and hides
 * until it has something true to say. Counts only: no averaged score anywhere (CLAUDE.md, rule 5).
 */
@Composable
fun RewindScreen(onPast: () -> Unit) {
    val nav = LocalNav.current
    val today = remember { LocalDate.now() }
    val diary = remember(Store.watches, Store.titles) { Store.diary() }
    val day = remember(diary) { Rewind.onThisDay(diary, today) }
    val lines = remember(Store.titles) { Store.lines() }
    val span = InsightPrefs.span
    val pool = remember(lines, span) { RewindStats.linePool(lines, span, today.year) }
    val line = remember(pool, LinesPrefs.seed, LinesPrefs.shuffled) { LinesFeed.first(pool, LinesPrefs.seed, LinesPrefs.shuffled) }
    val data = rememberRewind(span)
    fun detail(id: String) = nav.open(Route.RewindDetail(id))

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

            item("period") {
                QuietSwitch(listOf(today.year.toString(), "All time"), if (span == Span.YEAR) 0 else 1, Modifier.padding(bottom = 12.dp)) { k ->
                    InsightPrefs.span = if (k == 0) Span.YEAR else Span.ALL
                }
            }

            data?.glance?.let { g ->
                item("glance") {
                    val year = if (span == Span.YEAR) today.year else diary.filter { !it.watching }.mapNotNull { it.year }.maxOrNull() ?: today.year
                    GlanceCard(g) { nav.open(Route.YearPage(year)) }
                }
            }

            if (day.watches.isNotEmpty()) {
                item("day:head") { Heading(if (day.exact) "On this day" else "This week, years ago") }
                day.watches.forEachIndexed { i, w ->
                    val t = Store.titles[w.titleId] ?: return@forEachIndexed
                    item(key = "otd:" + w.id) {
                        // The same hero as the Diary's card slot (0.89), and how long you talked about it (0.94.51).
                        Box(Modifier.padding(bottom = if (i == day.watches.lastIndex) 0.dp else 8.dp)) {
                            MemoryHero(t, w, Rewind.yearsAgo(w, today), talked = true)
                        }
                    }
                }
            }

            if (line != null) {
                item("line:head") {
                    Heading(
                        "A line you kept",
                        trailing = if (lines.size == 1) "1 line" else "All ${lines.size}",
                        onTrailing = { nav.open(Route.AllLines) },
                    )
                }
                item("line") {
                    val (t, l) = line
                    LineCard(
                        t, l, today,
                        onOpen = { nav.open(Route.FilmLines(t.id)) },
                        onShuffle = if (pool.size > 1) ({ LinesPrefs.seed = nextDeal(pool, LinesPrefs.seed, l.id); LinesPrefs.shuffled = true }) else null,
                        onShare = { nav.open(Route.LineCard(t.id, l.id)) },
                    )
                }
            }

            val taste = data?.taste
            val tiles = data?.tiles.orEmpty()
            if (taste != null || tiles.isNotEmpty()) {
                item("taste:head") { Heading("Your taste", aside = if (span == Span.YEAR) today.year.toString() else "All time") }
                taste?.let { item("taste") { TasteCard(it) { detail("bands") } } }
                if (tiles.size >= 2) {
                    tiles.chunked(2).forEachIndexed { k, pair ->
                        item("tiles:$k") {
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { tile -> TasteTile(tile, Modifier.weight(1f).fillMaxHeight()) { detail(tile.id) } }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else if (tiles.isNotEmpty()) {
                    // Fewer than two clear their bar: plain rows instead of a grid of one.
                    item("tiles:rows") {
                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(ListGap)) {
                            tiles.forEachIndexed { k, tile -> TasteRow(tile, groupShape(k, tiles.size)) { detail(tile.id) } }
                        }
                    }
                }
            }

            if (data?.crowd == true && (taste != null || tiles.isNotEmpty())) {
                // The way into You and the crowd: a quiet row at the end of Your taste (0.94.60).
                item("crowd") { QuietRow("You and the crowd") { detail("crowd") } }
            }

            data?.setups?.let { s -> item("setups") { Box(Modifier.padding(top = 8.dp)) { SetupsCard(s) { detail("setups") } } } }

            // Phase 2 (0.94.55): when you watch, the watchlist, and your voice.
            data?.rhythm?.let { r ->
                item("rhythm:head") { Heading("Your rhythm", aside = r.range) }
                item("rhythm") { RhythmCard(r) { detail("rhythm") } }
                if (r.sentence != null) item("weekdays") { Box(Modifier.padding(top = 8.dp)) { WeekdaysCard(r) { detail("rhythm") } } }
            }
            data?.watchlist?.let { w ->
                item("watchlist") { Box(Modifier.padding(top = 16.dp)) { WatchlistCard(w, onOpen = { detail("watchlist") }) { id -> nav.open(Route.TitlePage(id)) } } }
            }
            data?.voice?.let { v ->
                item("voice:head") { Heading("Your voice") }
                item("voice") { VoiceCard(v) { detail("voice") } }
            }
        }
    }
}

/** The next seed whose deal starts with a different line, so Shuffle always changes the card. */
internal fun nextDeal(pool: List<Pair<Title, Line>>, seed: Int, now: String? = deal(pool, seed).firstOrNull()?.second?.id): Int {
    var s = seed
    repeat(16) { s += 1; if (deal(pool, s).firstOrNull()?.second?.id != now) return s }
    return s
}

private val CARD = RoundedCornerShape(28.dp)

/** A card's topic in small grey spaced capitals (0.51): "HOW YOU WATCH". */
@Composable
private fun Topic(text: String) = Text(
    text.uppercase(Locale.getDefault()),
    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
)

/** An insight's sentence in the serif, its one word set apart in coral. */
@Composable
private fun PhraseText(p: RewindStats.Phrase) {
    val coral = Accent.text
    val text = remember(p, coral) {
        buildAnnotatedString {
            append(p.before)
            if (p.word.isNotEmpty()) withStyle(SpanStyle(color = coral)) { append(p.word) }
            append(p.after)
        }
    }
    Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont))
}

/** 1. Your year so far: four figures, the months (or years) as bars with now in coral, one line about them. */
@Composable
private fun GlanceCard(g: RewindStats.Glance, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            Column(Modifier.padding(start = 24.dp, end = 20.dp, top = 22.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Figure(g.films, if (g.films == 1) "film" else "films", big = true, Modifier.weight(1.2f))
                    Figure(g.shows, if (g.shows == 1) "show" else "shows", big = false, Modifier.weight(1f))
                    Figure(g.hours, if (g.hours == 1) "hour" else "hours", big = false, Modifier.weight(1f))
                    Figure(g.rewatches, if (g.rewatches == 1) "rewatch" else "rewatches", big = false, Modifier.weight(1.2f))
                }
                Spacer(Modifier.height(24.dp))
                val max = (g.bars.maxOrNull() ?: 0).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.bars.forEachIndexed { k, n ->
                        Box(
                            Modifier.weight(1f).height(6.dp + 58.dp * (n.toFloat() / max)).clip(RoundedCornerShape(6.dp))
                                .background(if (k == g.hot) Accent.fill else scheme.surfaceContainerHighest),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.labels.forEachIndexed { k, l ->
                        Text(
                            l,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (k == g.hot) scheme.onSurface else scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = scheme.surface)
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 16.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(g.sentence ?: "Your year at a glance", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Figure(n: Int, label: String, big: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(n.toString(), style = if (big) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** 3. A line you kept: the line in the serif's italic, lit by its film's glow (one film, so the glow is allowed). */
@Composable
private fun LineCard(t: Title, line: Line, today: LocalDate, onOpen: () -> Unit, onShuffle: (() -> Unit)?, onShare: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val kept = remember(line.createdAt) {
        val d = Instant.ofEpochMilli(line.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.getDefault()).format(d)
    }
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, contentColor = scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.heroGlow(t, scheme.surfaceContainer, scheme.surface)) {
            Column(Modifier.padding(start = 24.dp, end = 16.dp, top = 24.dp, bottom = 18.dp)) {
                Text(
                    "“" + line.text.trim() + "”",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 24.sp, lineHeight = 31.sp),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Poster(t, 28.dp, corner = 6.dp, showName = false)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (line.who.isNotBlank()) Text(line.who.trim(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // A long film name gives way first, so the day it was kept always shows.
                        Row {
                            Text(t.name, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Text(" · kept $kept", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                        }
                    }
                    if (onShuffle != null) {
                        RoundButton(onShuffle) { Icon(Icons.Rounded.Shuffle, "Another line", Modifier.size(20.dp)) }
                        Spacer(Modifier.width(8.dp))
                    }
                    RoundButton(onShare) { Icon(Icons.Rounded.Share, "Share this line", Modifier.size(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(44.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** The bands from Goated down, in neutral steps: the sentence's word is the card's one coral. */
@Composable
private fun bandShade(k: Int) = MaterialTheme.colorScheme.onSurface.copy(alpha = listOf(0.8f, 0.58f, 0.4f, 0.26f, 0.16f)[k.coerceIn(0, 4)])

/** 4. Your taste: where your titles landed across the bands, counted, never averaged. */
@Composable
private fun TasteCard(taste: RewindStats.Taste, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 12.dp)) {
            PhraseText(taste.phrase)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                taste.bands.forEachIndexed { k, (_, n) ->
                    if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(bandShade(k)))
                }
            }
            Spacer(Modifier.height(8.dp))
            taste.bands.forEachIndexed { k, (b, n) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(bandShade(k)))
                    Spacer(Modifier.width(14.dp))
                    Text(b.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                    Text(RewindStats.range(b), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
                    Text(n.toString(), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A taste tile: its topic, the answer, the counts; the director's tile shows a few of their posters. */
@Composable
private fun TasteTile(tile: RewindStats.Tile, modifier: Modifier, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainer, modifier = modifier.heightIn(min = 132.dp)) {
        Column(Modifier.padding(start = 18.dp, end = 16.dp, top = 18.dp, bottom = 18.dp)) {
            Topic(tile.label)
            Spacer(Modifier.height(12.dp))
            if (tile.id == "director") {
                val ts = tile.titles.mapNotNull { Store.title(it) }.take(3)
                if (ts.isNotEmpty()) {
                    Box(Modifier.height(42.dp).width(28.dp + 18.dp * (ts.size - 1))) {
                        ts.forEachIndexed { k, t -> Poster(t, 28.dp, Modifier.offset(x = 18.dp * k), corner = 6.dp, showName = false) }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            Text(tile.value, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(tile.sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A taste tile as a plain row, when it's the only one that clears its bar. */
@Composable
private fun TasteRow(tile: RewindStats.Tile, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Topic(tile.label)
                Spacer(Modifier.height(4.dp))
                Text(tile.value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Text(tile.sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/** 5. How you watch: per setup, how many were Great or better, as a share bar; the leading setup's bar in coral. */
@Composable
private fun SetupsCard(s: RewindStats.Setups, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 14.dp)) {
            Topic("How you watch")
            Spacer(Modifier.height(10.dp))
            PhraseText(s.phrase)
            Spacer(Modifier.height(14.dp))
            s.rows.forEachIndexed { k, r ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.place.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("${r.great} of ${r.rated}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(scheme.surfaceContainerHighest)) {
                        Box(
                            Modifier.fillMaxWidth(r.share.toFloat().coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                                .background(if (k == 0) Accent.fill else scheme.onSurface.copy(alpha = 0.4f)),
                        )
                    }
                }
            }
        }
    }
}

/** 6. Your rhythm: a square for each day, weeks as columns, in neutral steps; today in coral; the longest run under it. */
@Composable
private fun RhythmCard(r: RewindStats.Rhythm, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val empty = scheme.surfaceContainerHighest
    val steps = listOf(scheme.onSurface.copy(alpha = 0.3f), scheme.onSurface.copy(alpha = 0.58f), scheme.onSurface.copy(alpha = 0.9f))
    val coral = Accent.fill
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
            // Seven rows, Monday at the top; the cell's side follows the card's width so 26 or 52 weeks both fit.
            val gapK = 0.28f
            Canvas(Modifier.fillMaxWidth().aspectRatio((r.weeks + (r.weeks - 1) * gapK) / (7 + 6 * gapK))) {
                val cell = minOf(size.width / (r.weeks + (r.weeks - 1) * gapK), size.height / (7 + 6 * gapK))
                val gap = cell * gapK
                val start = r.start.toEpochDay()
                val today = r.today.toEpochDay()
                for (col in 0 until r.weeks) for (row in 0 until 7) {
                    val d = start + col * 7 + row
                    if (d > today || d < r.from) continue
                    val n = r.counts[d] ?: 0
                    val c = when {
                        d == today -> coral
                        n == 0 -> empty
                        else -> steps[(n - 1).coerceAtMost(2)]
                    }
                    drawRoundRect(c, Offset(col * (cell + gap), row * (cell + gap)), Size(cell, cell), CornerRadius(cell * 0.22f))
                }
            }
            if (r.run != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    buildAnnotatedString {
                        append("Longest run")
                        withStyle(SpanStyle(color = scheme.onSurfaceVariant)) { append(" \u00b7 " + r.run) }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/** The busiest weekday in the serif, and the seven days as columns, the busiest in coral. */
@Composable
private fun WeekdaysCard(r: RewindStats.Rhythm, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val names = remember { java.time.DayOfWeek.entries.map { it.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) } }
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 18.dp)) {
            PhraseText(RewindStats.Phrase(r.sentence.orEmpty()))
            Spacer(Modifier.height(18.dp))
            val max = (r.weekdays.maxOrNull() ?: 0).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                r.weekdays.forEachIndexed { k, n ->
                    Box(
                        Modifier.weight(1f).height(14.dp + 58.dp * (n.toFloat() / max)).clip(RoundedCornerShape(8.dp))
                            .background(if (k == r.top) Accent.fill else scheme.surfaceContainerHighest),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEachIndexed { k, l ->
                    Text(
                        l, style = MaterialTheme.typography.labelMedium,
                        color = if (k == r.top) scheme.onSurface else scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 7. Watchlist: added, watched from it, the median wait; then the title that has waited longest. Neutral, no coral. */
@Composable
private fun WatchlistCard(w: RewindStats.WatchStats, onOpen: () -> Unit, onTitle: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)) {
            Topic("Watchlist")
            Spacer(Modifier.height(12.dp))
            Row {
                Stat(w.added.toString(), "added", Modifier.weight(1f))
                Stat(w.watched.toString(), "watched from it", Modifier.weight(1.4f))
                if (w.medianDays != null) Stat("${w.medianDays}d", "add \u2192 watch", Modifier.weight(1.2f)) else Spacer(Modifier.weight(1.2f))
            }
            w.waiting?.let { t ->
                Spacer(Modifier.height(18.dp))
                Surface(onClick = { onTitle(t.id) }, shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(t, 32.dp, corner = 6.dp, showName = false)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Waiting the longest \u00b7 " + if (w.waitingDays == 1L) "1 day" else "${w.waitingDays} days",
                                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/**
 * 8. Your voice: how long you've talked, in the serif with the time in coral (voice is coral's); the longest memo,
 * playable here; the words you keep coming back to, the top three larger and cream. Worked out on the phone, off the
 * main thread, from what's already on it; nothing is sent anywhere.
 */
@Composable
private fun VoiceCard(v: RewindStats.Voice, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = CARD, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 20.dp)) {
                v.phrase?.let { PhraseText(it) }
                v.longest?.let { (w, m) ->
                    val t = Store.titles[w.titleId]
                    if (t != null) {
                        if (v.phrase != null) Spacer(Modifier.height(18.dp))
                        LongestMemo(t, m)
                    }
                }
            }
            if (v.words.isNotEmpty()) {
                if (v.phrase != null || v.longest != null) HorizontalDivider(thickness = 1.dp, color = scheme.surface)
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 22.dp)) {
                    Topic("Words you keep coming back to")
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        v.words.forEachIndexed { k, (word, _) ->
                            Text(
                                word,
                                style = if (k < 3) MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont) else MaterialTheme.typography.titleMedium.copy(fontFamily = QuoteFont),
                                color = if (k < 3) Brand.Cream else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The longest memo as a row: a cream play button, the film and length, its waveform (played part coral). */
@Composable
private fun LongestMemo(t: Title, m: Memo) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val loaded = Player.playing == m.file
    val playing = loaded && !Player.paused
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = { play(ctx, nav, scope, m, here) { here = true } },
            enabled = here || Drive.on,
            shape = CircleShape, color = Brand.Cream, contentColor = Brand.Ink,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause memo" else "Play memo", Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append("Longest \u00b7 " + t.name + " ")
                    withStyle(SpanStyle(color = scheme.onSurfaceVariant)) { append(Fmt.duration(m.durationMs)) }
                },
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            WaveBars(rememberWave(m), Modifier.fillMaxWidth().height(26.dp), progress = if (loaded) Player.progress else null, rest = scheme.onSurfaceVariant.copy(alpha = 0.45f), played = if (loaded) Brand.Coral else scheme.onSurfaceVariant)
        }
    }
}

/** A quiet way on: words and a chevron at the list's inset, no card (0.94.60). */
@Composable
private fun QuietRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick).heightIn(min = 48.dp).padding(start = CONTENT_INSET, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Heading(label: String, trailing: String? = null, onTrailing: () -> Unit = {}, aside: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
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
        } else if (aside != null) {
            Text(aside, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = CONTENT_INSET))
        }
    }
}
