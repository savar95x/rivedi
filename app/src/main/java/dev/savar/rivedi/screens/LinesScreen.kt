package dev.savar.rivedi

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import kotlin.random.Random

/** The lines tab's search, kept while the app is open, and the deck's shuffle for this session. */
object LinesPrefs {
    var query by mutableStateOf("")
    /** Each launch deals the deck in a new order, so a different line comes up first. */
    var seed by mutableStateOf(Random.nextInt())
}

/** Films with lines, the one you added to most recently first, with how many lines each holds. */
internal fun linesByFilm(all: List<Pair<Title, Line>>): List<Pair<Title, Int>> =
    all.groupBy { it.first.id }.values
        .map { group -> group.first().first to group.size }
        .sortedByDescending { (t, _) -> t.lines.maxOfOrNull { it.createdAt } ?: 0L }

/** Every line once, in an order fixed by [seed]. */
internal fun deal(all: List<Pair<Title, Line>>, seed: Int): List<Pair<Title, Line>> =
    all.sortedBy { it.second.id }.shuffled(Random(seed))

/**
 * All your lines (0.38 as a tab; a page since 0.40, opened from Rewind, which holds the deck): the films as a
 * poster grid, each with its count, opening that film's lines under one header. Typing in the search turns the
 * page into a flat list of the lines that match.
 */
@Composable
fun LinesScreen() {
    val nav = LocalNav.current
    val all = remember(Store.titles) { Store.lines() }
    val q = Query(LinesPrefs.query)
    val shown = remember(all, LinesPrefs.query) {
        if (q.blank) all else all.filter { (t, l) -> q.hits(haystack(listOf(l.text, l.who, l.note, t.name))) }
    }
    val films = remember(all) { linesByFilm(all) }
    var editing by remember { mutableStateOf<Pair<Title, Line>?>(null) }
    editing?.let { (t, l) -> LineDialog(t, l, onDismiss = { editing = null }) { Store.saveLine(t.id, it); editing = null } }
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
                            "Keep the lines that stayed with you when you log, or add one here.",
                            "Add a line",
                            { nav.open(Route.PickForLine) },
                        )
                    }
                    return@LazyColumn
                }
                item("search") {
                    SearchField(
                        LinesPrefs.query, { LinesPrefs.query = it },
                        "Search ${all.size} " + if (all.size == 1) "line" else "lines",
                        Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                }
                if (q.blank) {
                    item("films") {
                        Text(
                            if (films.size == 1) "By film" else "By film · ${films.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = CONTENT_INSET, top = 8.dp, bottom = 12.dp),
                        )
                    }
                    films.chunked(3).forEach { row ->
                        item(key = "row:" + row.first().first.id) {
                            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (t, n) -> FilmCell(t, n, Modifier.weight(1f)) { nav.open(Route.FilmLines(t.id)) } }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                } else {
                    item("result") { ResultLine(shown.size, all.size, if (all.size == 1) "line" else "lines") }
                    shown.forEachIndexed { i, (t, l) ->
                        item(key = l.id) {
                            Box(Modifier.padding(bottom = if (i == shown.lastIndex) 0.dp else ListGap)) {
                                LineRow(
                                    l, by = attribution(t, l), shape = groupShape(i, shown.size), preview = true,
                                    onClick = { nav.open(Route.FilmLines(t.id)) },
                                    onEdit = { editing = t to l },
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
            text = "Add a line",
            onClick = { nav.open(Route.PickForLine) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/**
 * Quotes read in Newsreader (bundled, Latin only; other scripts fall back to the system font): FontFamily.Serif
 * is sans on OxygenOS, so a real serif ships with the app. Regular for lists, italic for the deck.
 */
internal val QuoteFont = FontFamily(
    Font(R.font.quote_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.quote_italic, FontWeight.Normal, FontStyle.Italic),
)

/** One line per card, swiped sideways; the next card peeks in from the right. Tap for that film's lines. */
@Composable
internal fun Deck(deck: List<Pair<Title, Line>>, onOpen: (Title) -> Unit) {
    val pager = rememberPagerState { deck.size }
    HorizontalPager(
        state = pager,
        contentPadding = PaddingValues(end = if (deck.size > 1) 28.dp else 0.dp),
        pageSpacing = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) { page ->
        val (t, l) = deck[page]
        QuoteCard(t, l, "${page + 1} / ${deck.size}".takeIf { deck.size > 1 }) { onOpen(t) }
    }
}

@Composable
private fun QuoteCard(t: Title, l: Line, count: String?, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // Short lines get room to be big; long ones step down so more of them fits.
    val style = when {
        l.text.length <= 50 -> type.headlineMedium
        l.text.length <= 120 -> type.headlineSmall
        else -> type.titleLarge
    }
    Surface(
        onClick = onOpen,
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().height(252.dp),
    ) {
        Column(Modifier.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text("“", style = type.displayMedium, fontFamily = QuoteFont, color = scheme.primary, modifier = Modifier.height(44.dp))
                Spacer(Modifier.weight(1f))
                if (count != null) Text(count, style = type.labelMedium, color = scheme.onSecondaryContainer.copy(alpha = 0.6f), modifier = Modifier.padding(top = 10.dp))
            }
            Text(
                l.text,
                style = style,
                fontFamily = QuoteFont,
                fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                attribution(t, l),
                style = type.labelLarge,
                color = scheme.onSecondaryContainer.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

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

/** "— Cooper · Interstellar (2014)", or just the film. */
private fun attribution(t: Title, l: Line): String =
    listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, t.name + (t.year?.let { " ($it)" } ?: "")).joinToString(" · ")

/** "— Cooper · The docking scene", for a film's own page where the film needn't be named again. */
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
    var editing by remember { mutableStateOf<Line?>(null) }
    var adding by remember { mutableStateOf(false) }
    if (t == null) {
        Page("Lines", onBack = { nav.back() }, serif = true) { }
        return
    }
    editing?.let { l -> LineDialog(t, l, onDismiss = { editing = null }) { Store.saveLine(t.id, it); editing = null } }
    if (adding) LineDialog(t, null, onDismiss = { adding = false }) { Store.saveLine(t.id, it); adding = false }
    val lines = t.lines.sortedByDescending { it.createdAt }
    val fab = rememberFabState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        Page(t.name, onBack = { nav.back() }, subtitle = if (lines.size == 1) "1 line" else "${lines.size} lines") { pad ->
            LazyColumn(Modifier.fillMaxSize().padding(pad), state = rememberKeptListState("film-lines"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)) {
                item("film") {
                    Pill(onClick = { nav.open(Route.TitlePage(t.id)) }, shape = RoundedCornerShape(24.dp)) {
                        Poster(t, 44.dp, corner = 6.dp, showName = false)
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
                                l, by = byline(l), shape = groupShape(i, lines.size), preview = false,
                                onClick = {},
                                onEdit = { editing = l },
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
            text = "Add a line",
            onClick = { adding = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** Add or edit a line: the words, then who said it and where, both optional. */
@Composable
fun LineDialog(t: Title, line: Line?, onDismiss: () -> Unit, onSave: (Line) -> Unit) {
    var text by remember { mutableStateOf(line?.text.orEmpty()) }
    var who by remember { mutableStateOf(line?.who.orEmpty()) }
    var note by remember { mutableStateOf(line?.note.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (line == null) "A line from ${t.name}" else "Edit line") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text, { text = it }, label = { Text("The line") }, minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    who, { who = it.take(60) }, label = { Text("Who said it") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    note, { note = it.take(80) }, label = { Text("Where (optional)") }, placeholder = { Text("The docking scene") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = text.trim().removeSurrounding("\"").removeSurrounding("“", "”").trim()
                    onSave((line ?: Line(text = clean)).copy(text = clean, who = who.trim(), note = note.trim()))
                },
                enabled = text.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Which film is the line from? Everything you've logged (most recent first), then your watchlist, with a search.
 * Picking one asks for the line; saving comes back here to Lines.
 */
@Composable
fun PickForLinePage() {
    val nav = LocalNav.current
    var query by remember { mutableStateOf("") }
    val titles = remember(Store.titles) {
        val logged = Store.diary().mapNotNull { Store.title(it.titleId) }.distinctBy { it.id }
        logged + Store.watchlist().filter { w -> logged.none { it.id == w.id } }
    }
    val shown = remember(titles, query) { Query(query).let { q -> if (q.blank) titles else titles.filter { q.hits(haystack(titleText(it))) } } }
    var chosen by remember { mutableStateOf<Title?>(null) }
    chosen?.let { t -> LineDialog(t, null, onDismiss = { chosen = null }) { Store.saveLine(t.id, it); chosen = null; nav.back() } }
    Page("Which film?", onBack = { nav.back() }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = rememberKeptListState("lines-2"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("search") { SearchField(query, { query = it }, "Search your titles", Modifier.padding(top = 4.dp, bottom = 12.dp)) }
            shown.forEachIndexed { i, t ->
                item(key = t.id) {
                    Box(Modifier.padding(bottom = if (i == shown.lastIndex) 0.dp else ListGap)) {
                        Pill(onClick = { chosen = t }, shape = groupShape(i, shown.size)) {
                            Poster(t, 40.dp, corner = 6.dp, showName = false)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                YearLine(t)
                            }
                        }
                    }
                }
            }
        }
    }
}
