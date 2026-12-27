package dev.savar.rivedi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The lines page's search and view, kept while the app is open. */
object LinesPrefs {
    var query by mutableStateOf("")
    /** 0 All, 1 By film (0.94.63). */
    var view by mutableStateOf(0)
}

/** Films with lines, the one you added to most recently first, with how many lines each holds. */
internal fun linesByFilm(all: List<Pair<Title, Line>>): List<Pair<Title, Int>> =
    all.groupBy { it.first.id }.values
        .map { group -> group.first().first to group.size }
        .sortedByDescending { (t, _) -> t.lines.maxOfOrNull { it.createdAt } ?: 0L }

/** The Lines feed (0.94.63), pure and tested in ModelTest. */
internal object LinesFeed {
    /** A month of lines under its heading, or the starred lines pinned at the top with no heading. */
    data class Section(val heading: String?, val lines: List<Pair<Title, Line>>)

    /** Starred lines first, most recently starred on top, then every other line by the month it was kept, newest first. */
    fun sections(all: List<Pair<Title, Line>>, today: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Section> {
        val (starred, rest) = all.partition { it.second.starredAt != null }
        val pinned = starred.sortedByDescending { it.second.starredAt }
        val months = rest.sortedByDescending { it.second.createdAt }
            .groupBy { java.time.YearMonth.from(java.time.Instant.ofEpochMilli(it.second.createdAt).atZone(zone)) }
            .map { (ym, ls) -> Section(month(ym, today), ls) }
        return listOfNotNull(pinned.takeIf { it.isNotEmpty() }?.let { Section(null, it) }) + months
    }

    /** "December", or "November 2025" outside this year. */
    fun month(ym: java.time.YearMonth, today: java.time.LocalDate): String =
        java.time.format.DateTimeFormatter.ofPattern(if (ym.year == today.year) "MMMM" else "MMMM yyyy", java.util.Locale.getDefault()).format(ym)

    /** The day a line was kept: "15 Dec", with the year outside this one. */
    fun day(l: Line, today: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(l.createdAt).atZone(zone).toLocalDate()
        return java.time.format.DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", java.util.Locale.getDefault()).format(d)
    }

    /** The day a line was kept, on the timeline: under its month just the number; [full] with the month (and an earlier year). */
    fun rail(l: Line, today: java.time.LocalDate, full: Boolean, up: Boolean, down: Boolean): Rail {
        val d = java.time.Instant.ofEpochMilli(l.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return Rail(
            "${d.dayOfMonth}", again = false, up, down,
            month = if (full) d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()).take(3) else null,
            year = if (full && d.year != today.year) "${d.year}" else null,
        )
    }

    /** Lines that match a search, in the words, who said them, the note or the film. */
    fun matching(all: List<Pair<Title, Line>>, query: String): List<Pair<Title, Line>> {
        val q = Query(query)
        return if (q.blank) all else all.filter { (t, l) -> q.hits(haystack(listOf(l.text, l.who, l.note, t.name))) }
    }

    /**
     * The Diary's line of the day: the same one all day. With starred lines, two days in three bring a starred one
     * and the third any line, so starred lines come up more often without the others disappearing.
     */
    fun ofDay(lines: List<Pair<Title, Line>>, day: Long): Pair<Title, Line>? {
        if (lines.isEmpty()) return null
        val all = lines.sortedBy { it.second.id }
        val starred = all.filter { it.second.starredAt != null }
        return if (starred.isNotEmpty() && Math.floorMod(day, 3L) != 0L) starred[Math.floorMod(day, starred.size.toLong()).toInt()]
        else all[Math.floorMod(day, all.size.toLong()).toInt()]
    }
}

/**
 * All your lines (0.38 as a tab; a page since 0.40, opened from the Diary's menu). 0.94.63, the owner's mockup 5: a search, then
 * two views as a quiet line. All: starred lines pinned at the top, then every line under the month it was kept, newest
 * first; a tap opens it in Keep a line. By film: the poster grid, each film opening its own lines.
 */
@Composable
fun LinesScreen() {
    val nav = LocalNav.current
    val all = remember(Store.titles) { Store.lines() }
    val today = remember { java.time.LocalDate.now() }
    val shown = remember(all, LinesPrefs.query) { LinesFeed.matching(all, LinesPrefs.query) }
    val sections = remember(shown, today) { LinesFeed.sections(shown, today) }
    val films = remember(shown) { linesByFilm(shown) }
    val searching = LinesPrefs.query.isNotBlank()
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page("Lines", onBack = { nav.back() }, serif = true) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                state = rememberKeptListState("lines"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
            ) {
                if (all.isEmpty()) {
                    item("empty") {
                        Empty(
                            Icons.Rounded.FormatQuote,
                            "No lines yet",
                            "Keep the lines that stayed with you. Long-press Rivedi's icon to keep one while you watch.",
                            "Keep a line",
                            { nav.open(Route.KeepLine()) },
                        )
                    }
                    return@LazyColumn
                }
                item("search") {
                    SearchField(
                        LinesPrefs.query, { LinesPrefs.query = it },
                        "Search ${all.size} " + (if (all.size == 1) "line" else "lines") + ", films, people",
                        Modifier.padding(top = 8.dp, bottom = 8.dp),
                    )
                }
                item("views") {
                    SwitchBar(listOf(SwitchOption("All", count = shown.size), SwitchOption("By film", count = films.size)), LinesPrefs.view, Modifier.padding(bottom = 8.dp)) { LinesPrefs.view = it }
                }
                if (searching && shown.isEmpty()) {
                    item("result") { ResultLine(0, all.size, if (all.size == 1) "line" else "lines") }
                } else if (LinesPrefs.view == 1) {
                    item("films:gap") { Spacer(Modifier.height(8.dp)) }
                    films.chunked(3).forEach { row ->
                        item(key = "row:" + row.first().first.id) {
                            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (t, n) -> FilmCell(t, n, Modifier.weight(1f)) { nav.open(Route.FilmLines(t.id)) } }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                } else {
                    sections.forEach { sec ->
                        val key = sec.heading ?: "starred"
                        item("head:$key") {
                            if (sec.heading != null) GroupHeading(sec.heading, top = 24.dp, start = DIARY_INSET)
                            else Row(Modifier.padding(start = DIARY_INSET, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Star, null, tint = Accent.fill, modifier = Modifier.size(18.dp))
                                Text("Starred", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        sec.lines.forEachIndexed { i, (t, l) ->
                            item(key = "$key:" + l.id) {
                                FeedRow(
                                    t, l, LinesFeed.rail(l, today, full = sec.heading == null, up = i > 0, down = i < sec.lines.lastIndex),
                                    onClick = { nav.open(Route.KeepLine(t.id, lineId = l.id)) },
                                    onStar = { Store.starLine(t.id, l.id, l.starredAt == null) },
                                    onDelete = { Store.deleteLine(t.id, l.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
        FoldingFab(
            expanded = fab.expanded,
            icon = Icons.Rounded.FormatQuote,
            text = "Keep a line",
            onClick = { nav.open(Route.KeepLine()) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/**
 * A line in the feed (1.1.0): its day on the timeline, as in the Diary, the words in the serif, then who said it, the film
 * and the star. No box and no poster. Tap opens it in Keep a line; hold to delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedRow(t: Title, l: Line, rail: Rail, film: Boolean = true, onClick: () -> Unit, onStar: () -> Unit, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val hair = scheme.onSurface.copy(alpha = 0.14f)
    var menu by remember { mutableStateOf(false) }
    // The day sits level with the line's first words: the timeline runs past it from there.
    val above = 14.dp
    val under = above + 24.dp + (if (rail.month != null) 13.dp else 0.dp) + (if (rail.year != null) 13.dp else 0.dp)
    Box {
        Row(
            Modifier.fillMaxWidth().clip(DIARY_SHAPE).combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .drawBehind {
                    val x = (DIARY_INSET + RAIL / 2).toPx()
                    if (rail.up) drawLine(hair, Offset(x, 0f), Offset(x, above.toPx()), 1.dp.toPx())
                    if (rail.down) drawLine(hair, Offset(x, under.toPx()), Offset(x, size.height), 1.dp.toPx())
                }
                .padding(start = DIARY_INSET, top = 12.dp),
        ) {
            Column(Modifier.padding(top = 5.dp, end = RAIL_SPACE).width(RAIL), horizontalAlignment = Alignment.CenterHorizontally) { DayMark(rail) }
            Column(Modifier.weight(1f)) {
                Text(
                    "\u201C" + l.text + "\u201D",
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 27.sp, letterSpacing = 0.sp),
                    fontFamily = QuoteFont,
                    maxLines = if (film) 4 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            if (l.who.isNotBlank()) {
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurface)); append(l.who); pop()
                            }
                            // On the film's own page, the note you made of it instead of the film again.
                            val rest = if (film) t.name else l.note
                            if (rest.isNotBlank()) append(if (l.who.isNotBlank()) " \u00B7 $rest" else rest)
                        },
                        style = rowSub(), color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.IconButton(onClick = onStar) {
                        val on = l.starredAt != null
                        Icon(
                            if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (on) "Unstar" else "Star",
                            tint = if (on) Accent.fill else scheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onClick() })
            DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
        }
    }
}

/**
 * Quotes read in Newsreader (bundled, Latin only; other scripts fall back to the system font): FontFamily.Serif
 * is sans on OxygenOS, so a real serif ships with the app. Regular for lists, italic for a line on its own card.
 */
internal val QuoteFont = FontFamily(
    Font(R.font.quote_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.quote_italic, FontWeight.Normal, FontStyle.Italic),
)

/** A film in the grid: its poster with the count of lines kept from it, and the name. */
@Composable
private fun FilmCell(t: Title, n: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp, 14.dp, 6.dp, 6.dp)).clickable(onClick = onClick).padding(bottom = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Poster(t, maxWidth, corner = 14.dp, showName = true)
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Badge("$n") }
        }
        Text(t.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * One film's lines under a single header (0.39), newest first, so the film and year aren't repeated on every
 * line. The header row opens the film itself; the button adds another line from it.
 */
@Composable
fun FilmLinesPage(titleId: String) {
    val nav = LocalNav.current
    val t = Store.title(titleId)
    if (t == null) {
        Page("Lines", onBack = { nav.back() }, serif = true) { }
        return
    }
    val lines = t.lines.sortedByDescending { it.createdAt }
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        // "Lines" in the serif, the film in the card under it (1.0.7): the name stood twice, once in the sans.
        Page("Lines", onBack = { nav.back() }, serif = true) { pad ->
            LazyColumn(Modifier.fillMaxSize().padding(pad), state = rememberKeptListState("film-lines"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)) {
                item("film") {
                    Row(
                        Modifier.fillMaxWidth().clip(DIARY_SHAPE).clickable { nav.open(Route.TitlePage(t.id)) }.padding(horizontal = DIARY_INSET, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = 0.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            YearLine(t, Modifier.padding(top = 3.dp), extra = if (lines.size == 1) "1 line" else "${lines.size} lines", style = rowSub().copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp))
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item("gap") { Spacer(Modifier.height(8.dp)) }
                lines.forEachIndexed { i, l ->
                    item(key = l.id) {
                        // The page to read them on: whole, however long.
                        FeedRow(
                            t, l, LinesFeed.rail(l, java.time.LocalDate.now(), full = true, up = i > 0, down = i < lines.lastIndex), film = false,
                            onClick = { nav.open(Route.KeepLine(t.id, lineId = l.id)) },
                            onStar = { Store.starLine(t.id, l.id, l.starredAt == null) },
                            onDelete = { Store.deleteLine(t.id, l.id) },
                        )
                    }
                }
            }
        }
        FoldingFab(
            expanded = fab.expanded,
            icon = Icons.Rounded.FormatQuote,
            text = "Keep a line",
            onClick = { nav.open(Route.KeepLine(t.id)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}
