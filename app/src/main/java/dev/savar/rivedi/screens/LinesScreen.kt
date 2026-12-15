package dev.savar.rivedi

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
import kotlin.random.Random

/** The lines page's search and view, kept while the app is open, and the deck's shuffle for this session. */
object LinesPrefs {
    var query by mutableStateOf("")
    /** 0 All, 1 By film (0.94.63). */
    var view by mutableStateOf(0)
    /** Each launch deals the deck in a new order, so a different line comes up first. */
    var seed by mutableStateOf(Random.nextInt())
    /** Set once Shuffle is pressed on Rewind: until then a starred line comes up first. */
    var shuffled by mutableStateOf(false)
}

/** Films with lines, the one you added to most recently first, with how many lines each holds. */
internal fun linesByFilm(all: List<Pair<Title, Line>>): List<Pair<Title, Int>> =
    all.groupBy { it.first.id }.values
        .map { group -> group.first().first to group.size }
        .sortedByDescending { (t, _) -> t.lines.maxOfOrNull { it.createdAt } ?: 0L }

/** Every line once, in an order fixed by [seed]. */
internal fun deal(all: List<Pair<Title, Line>>, seed: Int): List<Pair<Title, Line>> =
    all.sortedBy { it.second.id }.shuffled(Random(seed))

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

    /** Lines that match a search, in the words, who said them, the note or the film. */
    fun matching(all: List<Pair<Title, Line>>, query: String): List<Pair<Title, Line>> {
        val q = Query(query)
        return if (q.blank) all else all.filter { (t, l) -> q.hits(haystack(listOf(l.text, l.who, l.note, t.name))) }
    }

    /** Rewind's line (0.94.63): a starred line in the pool comes up first; once you shuffle, any line can. */
    fun first(pool: List<Pair<Title, Line>>, seed: Int, shuffled: Boolean): Pair<Title, Line>? {
        val starred = pool.filter { it.second.starredAt != null }
        return deal(if (!shuffled && starred.isNotEmpty()) starred else pool, seed).firstOrNull()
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
 * All your lines (0.38 as a tab; a page since 0.40, opened from Rewind). 0.94.63, the owner's mockup 5: a search, then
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
                        Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                }
                item("views") {
                    // 0.94.77 (the owner: the padding under the search read off): room above and below the view line.
                    QuietSwitch(listOf("All ${shown.size}", "By film ${films.size}"), LinesPrefs.view, Modifier.padding(bottom = 8.dp)) { LinesPrefs.view = it }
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
                            if (sec.heading != null) {
                                Text(
                                    sec.heading, style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(start = CONTENT_INSET, top = 20.dp, bottom = 10.dp),
                                )
                            } else Spacer(Modifier.height(8.dp))
                        }
                        sec.lines.forEachIndexed { i, (t, l) ->
                            item(key = "$key:" + l.id) {
                                Box(Modifier.padding(bottom = if (i == sec.lines.lastIndex) 0.dp else ListGap)) {
                                    FeedRow(
                                        t, l, LinesFeed.day(l, today), groupShape(i, sec.lines.size),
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
 * A line in the feed (0.94.63): the words in the serif (starred lines large and italic since 0.94.77, the rest upright), then a tiny poster, who said it and the film, the
 * star (coral when starred, the card's one coral) and the day it was kept. Tap opens it in Keep a line; hold to delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedRow(
    t: Title,
    l: Line,
    day: String,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    onStar: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(color = scheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 8.dp)) {
                // 0.94.77 (the owner: every line in the serif's italic, so none stood out): starred lines keep the large
                // italic; the rest are the serif upright, a size down.
                val starred = l.starredAt != null
                Text(
                    "\u201C" + l.text + "\u201D",
                    style = if (starred) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
                    fontFamily = QuoteFont,
                    fontStyle = if (starred) FontStyle.Italic else FontStyle.Normal,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp),
                )
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Poster(t, 18.dp, corner = 3.dp, showName = false)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            if (l.who.isNotBlank()) {
                                append(l.who)
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurfaceVariant)); append(" \u00B7 "); pop()
                            }
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurfaceVariant)); append(t.name); pop()
                        },
                        style = MaterialTheme.typography.labelLarge,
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
                    Text(day, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(end = 12.dp))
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
            Poster(t, maxWidth, corner = 14.dp, showName = true, shared = "lines:" + t.id)
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Badge("$n") }
        }
        Text(t.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

/** "— Cooper · Interstellar (2014)", or just the film. */
private fun attribution(t: Title, l: Line): String =
    listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, t.name + (t.year?.let { " ($it)" } ?: "")).joinToString(" · ")

/** "— Cooper · The docking scene", for a film's own page where the film needn't be named again. */
/** "Kept 14 Nov 2023" (0.94.82, the owner: the date belongs on the film's lines page, not on Rewind's line card). */
internal fun keptOn(l: Line, today: java.time.LocalDate = java.time.LocalDate.now()): String {
    val d = java.time.Instant.ofEpochMilli(l.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    return "Kept " + java.time.format.DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", java.util.Locale.getDefault()).format(d)
}

private fun byline(l: Line): String =
    listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, l.note.ifBlank { null }).joinToString(" · ")

/**
 * A line in a list. [preview]: two lines and an ellipsis, tap goes to [onClick]. Otherwise tap opens a long line
 * in full and folds it again. Hold for edit and delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineRow(
    l: Line,
    by: String,
    shape: androidx.compose.ui.graphics.Shape,
    preview: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var long by remember { mutableStateOf(false) }
    Box {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .combinedClickable(onClick = { if (preview) onClick() else if (long || open) open = !open }, onLongClick = { menu = true })
                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Text(
                    "“" + l.text + "”",
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = QuoteFont,
                    maxLines = if (open) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!open) long = it.hasVisualOverflow },
                )
                if (by.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(by, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
        }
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
        Page(t.name, onBack = { nav.back() }, subtitle = if (lines.size == 1) "1 line" else "${lines.size} lines") { pad ->
            LazyColumn(Modifier.fillMaxSize().padding(pad), state = rememberKeptListState("film-lines"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)) {
                item("film") {
                    // One key both ways (0.95.2): the poster you came from (Rewind's line card, a film in Lines) grows
                    // into this one, and this one grows into the title page.
                    Pill(onClick = { nav.open(Route.TitlePage(t.id, from = "lines:" + t.id)) }, shape = RoundedCornerShape(24.dp)) {
                        Poster(t, 44.dp, corner = 6.dp, showName = false, shared = "lines:" + t.id)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            YearLine(t)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item("gap") { Spacer(Modifier.height(16.dp)) }
                lines.forEachIndexed { i, l ->
                    item(key = l.id) {
                        Box(Modifier.padding(bottom = if (i == lines.lastIndex) 0.dp else ListGap)) {
                            LineRow(
                                l, by = listOf(byline(l), keptOn(l)).filter { it.isNotBlank() }.joinToString(" · "), shape = groupShape(i, lines.size), preview = false,
                                onClick = {},
                                onEdit = { nav.open(Route.KeepLine(t.id, lineId = l.id)) },
                                onDelete = { Store.deleteLine(t.id, l.id) },
                            )
                        }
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
