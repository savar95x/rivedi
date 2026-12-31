@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.savar.rivedi

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.ensureActive
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.AutoStories // chapters v1
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.Normalizer

// Finding things in a long list: search, filters, headers that stay put, a scrubber that says where you are, and
// sections that fold away. Shared by the Diary, the Watchlist and the Library so all three browse the same way.

// ---------------------------------------------------------------------------------------------------------------
// Filtering (pure, unit-tested)

/** One way to narrow a list, e.g. Genre: its options in display order, each with how many items it would leave. */
data class Facet(val id: String, val label: String, val options: List<Option>) {
    data class Option(val key: String, val label: String, val count: Int)
}

/** Chosen options per facet id. Within a facet any chosen option matches; across facets every facet must match. */
typealias Picks = Map<String, Set<String>>

internal fun Picks.active(): Picks = filterValues { it.isNotEmpty() }
internal fun Picks.toggle(facet: String, key: String): Picks {
    val now = this[facet].orEmpty()
    return this + (facet to if (key in now) now - key else now + key)
}

/** The items that match every facet in [picks]; [keys] gives an item's values for a facet id. */
internal fun <T> List<T>.narrow(picks: Picks, keys: (T, String) -> Collection<String>): List<T> {
    val on = picks.active()
    if (on.isEmpty()) return this
    return filter { item -> on.all { (facet, chosen) -> keys(item, facet).any { it in chosen } } }
}

/**
 * Builds a facet from the items in play. Counts are taken with the *other* facets applied (how many you'd see if you
 * also ticked this), the usual way for filters so a count never promises an empty list. Options with nothing left
 * are dropped unless already chosen. [order] sorts options; by default the most common first.
 */
internal fun <T> facetOf(
    id: String,
    label: String,
    items: List<T>,
    picks: Picks,
    keys: (T, String) -> Collection<String>,
    optionLabel: (String) -> String = { it },
    order: Comparator<Facet.Option>? = null,
): Facet {
    val pool = items.narrow(picks - id, keys)
    val counts = LinkedHashMap<String, Int>()
    pool.forEach { item -> keys(item, id).toSet().forEach { counts[it] = (counts[it] ?: 0) + 1 } }
    picks[id].orEmpty().forEach { counts.putIfAbsent(it, 0) }
    val opts = counts.map { (k, n) -> Facet.Option(k, optionLabel(k), n) }
    return Facet(id, label, opts.sortedWith(order ?: compareByDescending<Facet.Option> { it.count }.thenBy { it.label }))
}

/** Lowercase, no accents, letters and digits only: "Amélie!" → "amelie". */
internal fun fold(s: String): String {
    // One pass over the decomposed text, no regexes: this runs over whole transcripts when a search starts.
    val d = if (s.all { it.code < 128 }) s else Normalizer.normalize(s, Normalizer.Form.NFD)
    val out = StringBuilder(d.length)
    var space = true
    for (c in d) {
        when {
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
            c.isLetterOrDigit() -> { out.append(c.lowercaseChar()); space = false }
            !space -> { out.append(' '); space = true }
        }
    }
    if (out.isNotEmpty() && out[out.length - 1] == ' ') out.setLength(out.length - 1)
    return out.toString()
}

/** Every word of [query] appears somewhere in [fields] (as a word start), ignoring case, accents and punctuation. */
internal fun matches(query: String, fields: List<String>): Boolean = Query(query).hits(haystack(fields))

/**
 * Fields folded once into one searchable string. Lists build these when the journal changes, not per keystroke:
 * folding thousands of voice-review transcripts on every letter typed would stall the screen.
 */
internal fun haystack(fields: List<String>): String = " " + fields.joinToString(" ") { fold(it) }

/** A search, folded once; [hits] checks one prepared [haystack]. */
internal class Query(text: String) {
    private val words = fold(text).split(' ').filter { it.isNotEmpty() }
    val blank get() = words.isEmpty()
    fun hits(hay: String): Boolean = words.all { hay.contains(" $it") || (it.length >= 3 && hay.contains(it)) }
}

/** Sorts by [sortName] without re-folding names on every comparison. */
internal inline fun <T> List<T>.sortedByName(crossinline name: (T) -> String): List<T> =
    map { it to sortName(name(it)) }.sortedBy { it.second }.map { it.first }

/** Runtime buckets for films (shows have none). Names are saved in nothing, but keep them stable for tests. */
enum class Length(val label: String) {
    SHORT("Under 2h"), MID("2–3h"), LONG("Over 3h"), UNKNOWN("Length unknown");

    companion object {
        fun of(t: Title): Length? = when {
            t.kind == Kind.TV -> null
            t.runtime == null || t.runtime <= 0 -> UNKNOWN
            t.runtime < 120 -> SHORT
            t.runtime <= 180 -> MID
            else -> LONG
        }
    }
}

/**
 * Wikidata's genres are too fine for browsing ("Comedy drama", "Action thriller", "Flashback", "Epic"): they fold
 * into one short, familiar list here, for display only (saved titles keep what Wikidata said). A compound becomes
 * both parts; a style that isn't a genre ("Flashback", "Epic", "Independent") is dropped.
 */
object Genres {
    val ALL = listOf(
        "Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy",
        "History", "Horror", "Music", "Mystery", "Romance", "Sci-fi", "Sport", "Thriller", "War", "Western",
    )
    private val RULES: List<Pair<Regex, String>> = listOf(
        "science.?fiction|sci.?fi|cyberpunk|space opera|dystopi|post.?apocalyptic|time.?travel" to "Sci-fi",
        "action|superhero|martial arts|disaster" to "Action",
        "adventure|swashbuckl" to "Adventure",
        "animat|anime|stop.?motion" to "Animation",
        "comedy|sitcom|satir|parody|spoof|mockumentary" to "Comedy",
        "crime|gangster|heist|noir|detective|police|legal|courtroom|mafia" to "Crime",
        "documentar|docuseries" to "Documentary",
        "drama|coming.?of.?age|melodrama|tragedy" to "Drama",
        "family|children" to "Family",
        "fantasy|fairy|sword and sorcery" to "Fantasy",
        "histor|period|biograph|biopic|costume" to "History",
        "horror|slasher|zombie|vampire|monster" to "Horror",
        "music" to "Music",
        "mystery|whodunit" to "Mystery",
        "romance|romantic|love" to "Romance",
        "sport|boxing|football|cricket|baseball|basketball|racing" to "Sport",
        "thriller|suspense|psychological|spy|espionage|conspiracy" to "Thriller",
        "\\bwar\\b|military|anti.?war" to "War",
        "western" to "Western",
    ).map { (p, g) -> Regex(p, RegexOption.IGNORE_CASE) to g }
    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** The plain genres a Wikidata genre stands for: "Comedy drama" → Comedy, Drama; "Flashback" → none. */
    fun of(raw: String): List<String> = cache.getOrPut(raw) { RULES.filter { it.first.containsMatchIn(raw) }.map { it.second } }

    /** A title's plain genres, in the order of its own list, no repeats. */
    fun of(t: Title): List<String> = t.genres.flatMap(::of).distinct()
}

/**
 * Score bands for sorting and filtering by your headline score (they replaced the verdict tiers in 0.22). 0.94.67, the
 * owner's bands, one system everywhere: 9 and up Goated, 8 – 8.9 Great, 7.5 – 7.9 Good, 7 – 7.4 Worth it (his "worth
 * watching" line), under 7 Not for me, unrated. The 7s are split because that's where his scores bunch. Names are
 * filter keys: keep them stable (the labels and cut-offs changed in 0.94.67, the keys didn't).
 */
enum class Band(val label: String) {
    // Words, not ranges (0.28, the owner's ask): the score itself is on every row.
    GOAT("Goated"), TOP("Great"), HIGH("Good"), MID("Worth it"), LOW("Not for me"), NONE("Unrated");

    companion object {
        /** "8+": how counts name the films you rated 8 or higher, the owner's own shorthand (0.94.67). */
        const val GREAT = "8+"

        fun of(tenths: Int?): Band = when {
            tenths == null -> NONE
            tenths >= 90 -> GOAT
            tenths >= 80 -> TOP
            tenths >= 75 -> HIGH
            tenths >= 70 -> MID
            else -> LOW
        }
    }
}

/** "1990s"; null when the year isn't known. */
internal fun decade(year: Int?): String? = year?.let { "${it / 10 * 10}s" }

/** The first letter a title sorts under ("The Godfather" → G), or # for digits and symbols. */
internal fun initial(name: String): String {
    val c = fold(name.replace(Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE), "")).firstOrNull() ?: return "#"
    return if (c.isLetter()) c.uppercaseChar().toString() else "#"
}

internal fun sortName(name: String): String = fold(name.replace(Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE), ""))

// ---------------------------------------------------------------------------------------------------------------
// Remembered UI state

// ---------------------------------------------------------------------------------------------------------------
// Components

/**
 * The search bar, drawn like Material 3's own: a 56 dp pill, the search icon with 16 dp of air on its left and
 * a proper gap before the text, the placeholder in body large, and the filter button at the end (a dot on it while
 * filters are on). The keyboard's search key just closes the keyboard: results are live.
 */
@Composable
internal fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    /** Sort and view for the list, as a small menu off the button at the bar's end (no sheet, no page). */
    options: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
    /** What the options button says: the current sort ("Date", "A–Z") or view ("Stage"). */
    optionsLabel: String = "",
    /** A small coral dot on the options' icon: they hide something, or (the Watchlist) you haven't opened them yet. */
    marked: Boolean = false,
    /** Search pages (1.0.7): focused by the page, and Enter searches at once instead of putting the keyboard away. */
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onSearch: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    // 0.28: lighter than Aria's pill (the owner found the big icon and the three-line button heavy). 0.41: slimmer
    // still, 44 tall with an 18 dp glass, and the list's options as a small labelled capsule inside the bar's end.
    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth().height(44.dp)) {
        // The options icon mirrors the glass (0.94.7): both 18 dp, both 16 dp from their edge of the bar.
        Row(Modifier.fillMaxSize().padding(start = 16.dp, end = if (options != null) 5.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, style = style, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = style.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (onSearch != null) onSearch() else focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                )
            }
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear search", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
            if (options != null) {
                OptionsButton(if (optionsLabel.isBlank()) "Sort" else "Sort, $optionsLabel", marked, before = { focus.clearFocus() }, atEdge = true, options = options)
            } else {
                Spacer(Modifier.width(10.dp))
            }
        }
    }
}

/**
 * One entry in a Material 3 list group (as in Android 16's notifications and Settings): a tonal container whose
 * corners are big at the ends of its group and small where it meets a neighbour ([groupShape] with the entry's index
 * and the group's size), 2 dp ([ListGap]) from the next. The ripple stays inside.
 */
@Composable
internal fun Pill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    onLongClick: (() -> Unit)? = null,
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    /** A film whose poster glows faintly behind the row, as in the Diary's card slot (0.81, Rewind's memories). */
    glow: Title? = null,
    /** The row's surface, if not the usual. */
    color: androidx.compose.ui.graphics.Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val container = color ?: MaterialTheme.colorScheme.surfaceContainer
    // Text always in the page's cream, whatever the surface (0.94.2: a custom colour gave Surface no content colour,
    // so a lifted row's title came out dark grey).
    Surface(color = container, contentColor = MaterialTheme.colorScheme.onSurface, shape = shape, modifier = modifier.fillMaxWidth()) {
        Box {
            if (glow != null && glow.poster.isNotBlank()) {
                PosterBackdrop(glow, Modifier.matchParentSize(), blur = 24.dp, placeholder = false)
                Box(Modifier.matchParentSize().background(container.copy(alpha = 0.84f)))
            }
            // Over the blurred poster, a score pill is solid (0.93.13).
            PillOn(if (glow != null && glow.poster.isNotBlank()) PillSurface.TINTED else LocalPillSurface.current) {
                Row(
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(padding),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/** The space between entries of one list group: small, so the group reads as one block. */
internal val ListGap = 2.dp

@Composable
private fun SheetLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))

/** "6 of 48", quietly, under the search while it's narrowing things. */
@Composable
internal fun ResultLine(shown: Int, total: Int, noun: String, start: androidx.compose.ui.unit.Dp = CONTENT_INSET) {
    Text(
        if (shown == 0) "Nothing matches" else "$shown of $total $noun",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = start, top = 4.dp, bottom = 4.dp),
    )
}

/**
 * The muted second line of every list row (0.93, the owner's ask: one size everywhere): the Diary's year and voice notes,
 * the Watchlist's year, "S2 · E3" and how long ago. 14 sp with no extra spacing (1.1.0: at Material's 12 sp, letters
 * apart, it "looks a bit weird" under a name). Tabular figures so numbers line up.
 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun rowSub(): androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 0.sp, fontFeatureSettings = "tnum")

/** A small film or TV mark and the year (or a show's run): the same line for both kinds. */
@Composable
internal fun YearLine(t: Title, modifier: Modifier = Modifier, extra: String? = null, mark: Boolean = true, style: androidx.compose.ui.text.TextStyle? = null) {
    val c = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // No mark in the Watchlist (0.84): its Films | Shows switch already says which.
        if (mark) {
            Icon(if (t.kind == Kind.TV) Icons.Rounded.Tv else Icons.Rounded.Movie, t.kind.label, tint = c, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            listOfNotNull(Fmt.years(t, short = true), extra).joinToString(" · ").ifBlank { t.kind.label },
            style = style ?: MaterialTheme.typography.bodySmall,
            color = c,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The one list row with a poster (0.83), for the Watchlist's List and the Diary's: the poster at [CONTENT_INSET]
 * (52 dp, 12 dp corners), 16 dp, the title over a short muted line, and anything on the right ([trailing]: the pin,
 * the score). One component so the two lists stay one family.
 */
@Composable
internal fun PosterRow(
    t: Title,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    title: String = t.name,
    // One line and "…" (0.93, the owner's ask); the Diary's own rows take two.
    /** The short muted line under the title; none (0.87: the Diary) centres the title on the poster. */
    line: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color? = null,
    /** While selecting (0.94.37): whether this row is ticked; null when not selecting. */
    selected: Boolean? = null,
) {
    // Leaner since 0.93.11 (the owner: the List is for reading and scrolling, the Gallery shows the posters): a 44 dp
    // poster (was 52) and 10 dp above and below (was 12), 86 dp a row instead of 102.
    Pill(onClick = onClick, modifier = modifier, shape = shape, onLongClick = onLongClick, color = color ?: selectedRow(selected), padding = androidx.compose.foundation.layout.PaddingValues(start = CONTENT_INSET, end = 16.dp, top = ROW_PAD, bottom = ROW_PAD)) {
        RowPoster(t, selected)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) {
                Spacer(Modifier.height(3.dp))
                line()
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** A row's small poster, with the selection tick over it while selecting (0.94.37). */
@Composable
internal fun RowPoster(t: Title, selected: Boolean?, width: androidx.compose.ui.unit.Dp = ROW_POSTER) {
    val corner = if (width < 34.dp) 6.dp else if (width < 40.dp) 8.dp else 10.dp
    Box(if (selected != null) Modifier.clip(RoundedCornerShape(corner)) else Modifier) {
        Poster(t, width, corner = corner, showName = false)
        if (selected != null) SelectMark(selected, corner = false)
    }
}

/** A ticked row is a step lighter (0.94.37); otherwise the row's usual surface. */
@Composable
internal fun selectedRow(selected: Boolean?): androidx.compose.ui.graphics.Color? =
    if (selected == true) MaterialTheme.colorScheme.surfaceContainerHigh else null

/** A list row's poster width and its padding above and below (0.93.11: leaner rows). */
internal val ROW_POSTER = 44.dp
internal val ROW_PAD = 10.dp

/** The Gallery view's gap between posters (0.93): just enough to tell them apart. */
internal val GALLERY_GAP = 2.dp

/**
 * One poster in the Gallery view (0.93): the poster alone, filling its cell, small corners, no caption, badge or
 * heading. Long-press lifts it in place and opens the anchored window over the blurred wall (0.93.11, [PeekLayer]),
 * saying [peek]'s content. While lifted it's hidden here (its copy is drawn over the blur).
 */
@Composable
internal fun GalleryTile(
    t: Title,
    modifier: Modifier,
    /** Which tile this is, for the long-press ("d:<watch>", "w:<title>", "watching:<watch>"): once on a screen. */
    key: String,
    /** The window's content; null, no long-press. */
    peek: (() -> PeekContent)? = null,
    /** While selecting (0.94.37): whether this tile is ticked; null when not selecting. */
    selected: Boolean? = null,
    /** Small in the corner (1.1.0): where you are in a show you're watching ("S2 · E3"), or IMDb's rating when sorted by it. */
    badge: String? = null,
    /** Pinned on the watchlist (1.1.0, the owner's ask): a small pin in the same corner; every other poster is bare. */
    pinned: Boolean = false,
    onClick: () -> Unit,
) {
    val nav = LocalNav.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val anchor = rememberLiftAnchor()
    val lifted = nav.isLifted(key)
    BoxWithConstraints(
        modifier
            .liftAnchor(anchor, lifted)
            // Once lifted, the rest of the press belongs to the window: no scrolling, press-drag-release (0.94.1).
            .liftDrag(nav, key, anchor)
            .clip(RoundedCornerShape(GALLERY_CORNER)).focusProperties { canFocus = false }
            // No caption, so the name is only said.
            .semantics { contentDescription = t.name }
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (peek == null) null else ({
                    nav.lift(haptics, PeekSpec(key, t, anchor.rect, LiftShape.same(GALLERY_CORNER), GALLERY_LIFT_SCALE, peek(), onClick) { open ->
                        // Laid out at the size it's lifted to (0.95.11, [PeekLayer]), still loaded at the tile's width.
                        val l = LocalLiftProgress.current
                        val grow = 1f + (GALLERY_LIFT_SCALE - 1f) * l
                        BoxWithConstraints(Modifier.fillMaxSize().clickable(onClick = open)) {
                            Poster(
                                t, maxWidth, corner = GALLERY_CORNER * grow,
                                showName = true, loadWidth = galleryCellWidth(),
                            )
                            // The window under it says it too, so it fades as the poster lifts.
                            if (badge != null || pinned) PosterBadge(badge, pinned, Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = 1f - l })
                        }
                    })
                }),
            ),
    ) {
        // Loaded at one width for every column (1.1.0): a row's thirds can differ by a pixel, and each width is its own
        // copy in memory.
        Poster(t, maxWidth, corner = GALLERY_CORNER, showName = true, loadWidth = galleryCellWidth())
        if ((badge != null || pinned) && !lifted) PosterBadge(badge, pinned, Modifier.align(Alignment.BottomStart))
        if (selected != null && !lifted) SelectMark(selected, corner = true)
    }
}

/** A few letters on a poster's bottom corner, cream on see-through ink, so they read on any poster. */
@Composable
private fun PosterBadge(text: String?, pinned: Boolean, modifier: Modifier) {
    val chip = modifier.padding(6.dp).background(Brand.Ink.copy(alpha = 0.78f), CircleShape)
    if (text != null) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = Brand.Cream,
            maxLines = 1,
            softWrap = false,
            modifier = chip.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    } else if (pinned) {
        Box(chip.size(22.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PushPin, "Pinned", tint = Brand.Cream, modifier = Modifier.size(12.dp)) }
    }
}

private val GALLERY_CORNER = 4.dp
/** How much a pressed poster grows: short of where a Wikipedia poster's low resolution shows. Its corners stay the tile's. */
private const val GALLERY_LIFT_SCALE = 1.14f

/** Room at the end of the Diary and Watchlist for the floating button: 16 dp margin, the 56 dp button, 40 dp of air. */
internal val LIST_END = 112.dp

/**
 * The end of a long list (0.93.2, the owner's ask): the count ("28 films · 2 shows") sits in the empty space beside
 * the floating button, on its line, rather than adding a row above it. The item is the list's whole bottom room, so
 * the list pads nothing more. [start] lines it up with the view's headings.
 */
@Composable
internal fun EndCount(films: Int, shows: Int, start: androidx.compose.ui.unit.Dp) {
    val text = listOfNotNull(
        films.takeIf { it > 0 }?.let { "$it film" + if (it == 1) "" else "s" },
        shows.takeIf { it > 0 }?.let { "$it show" + if (it == 1) "" else "s" },
    ).joinToString(" · ")
    Box(Modifier.fillMaxWidth().height(LIST_END)) {
        Box(Modifier.align(Alignment.BottomStart).padding(start = start, bottom = 16.dp).height(56.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isNotEmpty()) Text(text, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A tiny label on a poster corner: "×3", a pin. */
@Composable
internal fun Badge(text: String? = null, icon: ImageVector? = null, desc: String? = null, accent: Boolean = false) {
    // Scores and pins wear the accent (0.48); counts stay neutral.
    val bg = if (accent) Accent.fill else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
    val on = if (accent) Accent.onFill else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(shape = CircleShape, color = bg) {
        Row(Modifier.heightIn(min = 22.dp).padding(horizontal = if (text != null) 7.dp else 4.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, desc, Modifier.size(14.dp), tint = on)
            if (text != null) Text(text, style = MaterialTheme.typography.labelSmall, color = on)
        }
    }
}

/**
 * The small icon that opens a page's choices ([OptionsPanel]): at the search bar's end, and on Tonight (1.1.0). An icon,
 * not a labelled capsule (0.94.6, the owner's ask); what's chosen is read out, not shown. 0.94.7: the plainer sort mark,
 * 18 dp like the glass, centred in a 40 dp round target so it sits 16 dp from the bar's end (5 dp padding + 11 dp), as
 * the glass sits 16 dp from its start. [marked]: the choices hide something, a small coral dot. [atEdge]: the menu ends
 * where the page's content does and starts clear of the search bar's row, wherever in it the button is.
 */
@Composable
internal fun OptionsButton(label: String, marked: Boolean, before: () -> Unit = {}, size: androidx.compose.ui.unit.Dp = 18.dp, atEdge: Boolean = false, options: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var end by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    Box(if (atEdge) Modifier.onGloballyPositioned { end = it.boundsInWindow().right } else Modifier) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label) { before(); open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, label, tint = if (marked) scheme.onSurface else scheme.onSurfaceVariant, modifier = Modifier.size(size))
            if (marked) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 9.dp).size(6.dp).background(Accent.fill, CircleShape))
        }
        DropdownMenu(
            open, onDismissRequest = { open = false },
            offset = if (atEdge) androidx.compose.ui.unit.DpOffset(with(density) { (window.containerSize.width - end).toDp() } - 16.dp, 14.dp) else androidx.compose.ui.unit.DpOffset.Zero,
            shape = RoundedCornerShape(18.dp),
            containerColor = scheme.surfaceContainer,
        ) { options { open = false } }
    }
}

/**
 * Sort and view in one small panel (0.29: the owner found the menu of headings, ticks and icon rows cluttered).
 * A pick applies at once and closes the panel (0.94.7, the owner; 0.35–0.94.6 kept it open until a tap outside).
 * 0.94.24, leaner (the owner: 0.29's cream pills and 58 dp view tiles felt bulky once the rest of the app slimmed
 * down): sorts are plain text rows, views one slim two-part row (icon beside its name), and the choice is a soft grey
 * fill with the text in cream, the rest muted. No cream fills, no ticks, no headings.
 */
@Composable
internal fun OptionsPanel(
    sorts: List<String>,
    sort: Int,
    onSort: (Int) -> Unit,
    /** A row of its own under the sorts (Tonight's Unseen, Seen, Both). */
    views: List<String> = emptyList(),
    view: Int = 0,
    onView: (Int) -> Unit = {},
    /** Something after a sort's label (0.93.1: the Watchlist's Added arrow). */
    sortTrailing: (@Composable (Int) -> Unit)? = null,
    /** What the list shows, over the sorts (1.1.0: Films or Shows). */
    kinds: List<String> = emptyList(),
    kind: Int = 0,
    onKind: (Int) -> Unit = {},
    width: androidx.compose.ui.unit.Dp = 196.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val fill = scheme.surfaceContainerHighest
    Column(Modifier.width(width).padding(horizontal = 6.dp)) {
        val line = @Composable { Box(Modifier.padding(horizontal = 6.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = 0.5f))) }
        if (kinds.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                kinds.forEachIndexed { i, label ->
                    val on = i == kind
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) fill else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { onKind(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) scheme.onSurface else scheme.onSurfaceVariant, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
            line()
        }
        // 0.94.34: the sorts keep the same 4 dp gap between them as the two views do side by side (the owner's ask).
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        sorts.forEachIndexed { i, label ->
            val on = i == sort
            Row(
                Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) fill else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSort(i) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (on) scheme.onSurface else scheme.onSurfaceVariant) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                    sortTrailing?.invoke(i)
                }
            }
        }
        }
        if (sorts.isNotEmpty() && views.isNotEmpty()) {
            line()
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            views.forEachIndexed { i, label ->
                val on = i == view
                Box(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) fill else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onView(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) scheme.onSurface else scheme.onSurfaceVariant, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** A menu row for one of several choices: a tick on the chosen one. */
@Composable
internal fun MenuChoice(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        leadingIcon = icon?.let { { Icon(it, null) } },
        trailingIcon = if (selected) ({ Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary) }) else null,
    )
}

/**
 * The ⋮ at the top right, the same on every screen that has one (1.1.3, the owner's ask): the same place, and a menu of
 * one width that ends 16 dp from the edge like the sort menu, whatever is in it. Its corners are Material's own,
 * as before 1.1.3 (the owner prefers them). [filled]: over a poster, the button has a soft disc behind it. The bars it sits in are both 64 dp
 * with 4 dp at the end ([Page]'s and [TitleBarHeight]).
 */
@Composable
internal fun MoreMenu(filled: Boolean = false, items: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            colors = if (filled) androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = scheme.surface.copy(alpha = 0.7f), contentColor = scheme.onSurface)
            else androidx.compose.material3.IconButtonDefaults.iconButtonColors(),
        ) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(
            open, onDismissRequest = { open = false },
            // At least, not exactly: with large text the words still fit.
            modifier = Modifier.widthIn(min = MORE_WIDTH),
            offset = androidx.compose.ui.unit.DpOffset((-12).dp, 0.dp),
        ) { items { open = false } }
    }
}

/** The sort menu's width. It fits "Remove from Rivedi" with its icon: a longer row would make that one menu wider. */
private val MORE_WIDTH = 196.dp

/** The ⋮ at the top of each tab: what belongs to that tab, and Settings. */
@Composable
internal fun TabMenu(onPast: (() -> Unit)? = null, lines: Boolean = false, onSelect: (() -> Unit)? = null) {
    val nav = LocalNav.current
    MoreMenu { close ->
        // Picking several at once: nothing ticked yet. Long-press on a Diary row has it too, with that row ticked.
        if (onSelect != null) DropdownMenuItem(text = { Text("Select") }, leadingIcon = { Icon(Icons.Rounded.Checklist, null) }, onClick = { close(); onSelect() })
        if (lines) DropdownMenuItem(text = { Text("Lines you kept") }, leadingIcon = { Icon(Icons.Rounded.FormatQuote, null) }, onClick = { close(); nav.open(Route.AllLines) })
        if (lines) DropdownMenuItem(text = { Text("Chapters") }, leadingIcon = { Icon(Icons.Rounded.AutoStories, null) }, onClick = { close(); nav.open(Route.Chapters) }) // chapters v1
        if (onPast != null) DropdownMenuItem(text = { Text("Add past watches") }, leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { close(); onPast() })
        DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) }, onClick = { close(); nav.open(Route.SettingsPage) })
    }
}

/** One single-choice setting as chips: compact, and every option visible at once. */
@Composable
internal fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column {
        SheetLabel(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { o -> Chip(o == selected, { onSelect(o) }) { Text(label(o)) } }
        }
    }
}

/**
 * A scrollbar that tells you where you are: a slim thumb on the right edge that shows while you scroll; drag it and
 * a bubble beside it names the place you'd land ("Oct 2025", "G", "1970s") from [label], given the index of the
 * first visible item. Lay it over the list with fillMaxSize: only the thin strip on the right takes touches.
 */
@Composable
internal fun FastScroller(
    state: LazyListState,
    label: (Int) -> String?,
    modifier: Modifier = Modifier,
    /** Room the bubble keeps clear of at the bottom: the screen's floating button (0.81). */
    clearBottom: androidx.compose.ui.unit.Dp = FAB_CLEARANCE,
    /**
     * Room kept clear at the top (0.93.13): the floating search bar's. Like Gmail, whose scrollbar runs in the list's
     * padded area and never passes under its search bar, the track (thumb, bubble and the strip you drag) starts below
     * it, whether the bar is showing or has slid away.
     */
    clearTop: androidx.compose.ui.unit.Dp = 0.dp,
) {
    // 0.51, smoother: the thumb follows the list continuously (item and offset, not whole items), fades in and out
    // gently, picks up where it is when you grab it (no jump to the finger), and the list follows the drag through one
    // conflated scroll, so it never queues up behind the finger. The bubble fades, keeps a steady width, and rides with
    // the thumb.
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) shown = true else { delay(1200); shown = false }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 180 else 520), label = "thumb")
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    val span = (total - visible).coerceAtLeast(0)
    if (span == 0 || visible == 0) return
    val density = LocalDensity.current
    val thumbPx = with(density) { 48.dp.toPx() }
    val latestLabel = rememberUpdatedState(label)
    // 0.52, no more jitter: where the list is, in pixels, from the heights of the rows it has measured (headings and
    // rows differ a lot), not from item counts. The same estimate is used both ways, for the thumb and for dragging, so
    // the two never disagree and nothing jumps when a drag ends.
    val extent = remember(state) { Extent() }
    val at by remember(state) {
        derivedStateOf {
            val i = state.layoutInfo
            extent.note(i)
            val first = i.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf 0f
            val viewport = (i.viewportEndOffset - i.viewportStartOffset).toFloat()
            val room = (extent.total() - viewport).coerceAtLeast(1f)
            ((extent.before(first.index) - first.offset) / room).coerceIn(0f, 1f)
        }
    }
    var held by remember { mutableStateOf(0f) }
    // The drag sets where to go; one coroutine scrolls there, always to the latest target.
    LaunchedEffect(state) {
        snapshotFlow { if (dragging) held else null }.collect { f ->
            if (f == null) return@collect
            val i = state.layoutInfo
            val viewport = (i.viewportEndOffset - i.viewportStartOffset).toFloat()
            val (index, offset) = extent.at(f * (extent.total() - viewport).coerceAtLeast(0f))
            state.scrollToItem(index, offset)
        }
    }
    val topPx = with(density) { clearTop.toPx() }
    BoxWithConstraints(modifier.fillMaxSize().padding(top = clearTop)) {
        val range = (constraints.maxHeight - thumbPx).coerceAtLeast(1f)
        val latestRange = rememberUpdatedState(range)
        val fraction = if (dragging) held else at
        val y = (fraction * range).toInt()
        val bubble by animateFloatAsState(if (dragging) 1f else 0f, tween(if (dragging) 120 else 260), label = "bubble")
        // The group under the thumb (0.81), not the one at the top of the screen: the row whose span holds the
        // thumb's middle, in the list's own coordinates.
        val text = run {
            val i = state.layoutInfo
            val mid = topPx + y + thumbPx / 2 - i.beforeContentPadding
            val under = i.visibleItemsInfo.lastOrNull { it.offset <= mid } ?: i.visibleItemsInfo.firstOrNull()
            latestLabel.value(under?.index ?: state.firstVisibleItemIndex)
        }
        // Never over the floating button (0.81): the bubble stops above it while the thumb goes on to the bottom.
        val bubbleMax = constraints.maxHeight - with(density) { (clearBottom + 52.dp).toPx() }
        if (bubble > 0f && text != null) {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 24.dp, bottomEnd = 6.dp),
                modifier = Modifier.align(Alignment.TopEnd)
                    .offset { IntOffset(0, (y - with(density) { 8.dp.toPx() }).coerceAtMost(bubbleMax).toInt().coerceAtLeast(0)) }
                    .padding(end = 32.dp)
                    .graphicsLayer { this.alpha = bubble; translationX = (1f - bubble) * 16.dp.toPx() }
                    .widthIn(min = 96.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
        Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().width(28.dp)) {
            val wide by animateDpAsState(if (dragging) 8.dp else 4.dp, label = "thumbWidth")
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset { IntOffset(0, y) }
                    .padding(end = 3.dp)
                    .width(wide)
                    .height(48.dp)
                    .graphicsLayer { this.alpha = alpha }
                    .background(if (dragging) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape),
            )
            if (shown) {
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { o ->
                                // Grabbing the thumb keeps it where it is; touching elsewhere on the strip goes there.
                                val thumbTop = at * latestRange.value
                                held = if (o.y in (thumbTop - 24.dp.toPx())..(thumbTop + thumbPx + 24.dp.toPx())) at
                                else ((o.y - thumbPx / 2) / latestRange.value).coerceIn(0f, 1f)
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, dy ->
                            change.consume()
                            held = (held + dy / latestRange.value).coerceIn(0f, 1f)
                        }
                    },
                )
            }
        }
    }
}

/**
 * For [FastScroller]: the heights of a list's items as they've been measured, with the average of those standing in
 * for the ones not seen yet. Kept as a plain array, so summing a few thousand rows a frame costs next to nothing.
 */
internal class Extent {
    private var sizes = IntArray(0)
    private var known = 0
    private var knownSum = 0L

    fun note(info: androidx.compose.foundation.lazy.LazyListLayoutInfo) {
        val n = info.totalItemsCount
        if (n != sizes.size) {
            // A changed list (a new sort, a search) is measured afresh.
            sizes = IntArray(n)
            known = 0
            knownSum = 0
        }
        info.visibleItemsInfo.forEach { item ->
            if (item.index !in sizes.indices) return@forEach
            val was = sizes[item.index]
            if (was == 0) { known++; knownSum += item.size } else knownSum += item.size - was
            sizes[item.index] = item.size
        }
    }

    private fun avg(): Float = if (known == 0) 1f else knownSum.toFloat() / known

    /** The height of everything above item [index]. */
    fun before(index: Int): Float {
        val a = avg()
        var sum = 0f
        for (k in 0 until index.coerceAtMost(sizes.size)) sum += if (sizes[k] == 0) a else sizes[k].toFloat()
        return sum
    }

    fun total(): Float = before(sizes.size)

    /** The item and the offset into it at [px] from the top. */
    fun at(px: Float): Pair<Int, Int> {
        val a = avg()
        var sum = 0f
        for (k in sizes.indices) {
            val h = if (sizes[k] == 0) a else sizes[k].toFloat()
            if (sum + h > px) return k to (px - sum).toInt().coerceAtLeast(0)
            sum += h
        }
        return maxOf(0, sizes.size - 1) to 0
    }
}

/** For [FastScroller]: the label of the section an item index falls in, from (first index, label) marks in order. */
internal class Marks {
    private val starts = ArrayList<Int>()
    private val labels = ArrayList<String>()
    fun add(index: Int, label: String) { starts += index; labels += label }
    fun at(index: Int): String? {
        if (starts.isEmpty()) return null
        var lo = 0
        var hi = starts.lastIndex
        if (index < starts[0]) return labels[0]
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= index) lo = mid else hi = mid - 1
        }
        return labels[lo]
    }
}

/** Where a list's [Marks] are kept between building the list and dragging its scrollbar (not state: read on drag). */
internal class MarksRef { var marks = Marks() }

/**
 * Counts the items a LazyColumn will have as you declare them, so [Marks] can map indexes to sections. Wrap every
 * `item`/`stickyHeader` call through [item]/[header] while building.
 */
internal class Indexer(val scope: LazyListScope, val marks: Marks = Marks()) {
    var count = 0
        private set

    fun item(key: Any? = null, content: @Composable () -> Unit) {
        scope.item(key = key) { content() }
        count++
    }

    fun header(key: Any, mark: String?, content: @Composable () -> Unit) {
        if (mark != null) marks.add(count, mark)
        // Headings scroll with the list (0.22): a heading pinned under the collapsed title bar read as a second bar.
        scope.item(key = key) { content() }
        count++
    }

    fun mark(label: String) = marks.add(count, label)

    /** [gap] between rows, [hgap] between columns; [mark] labels each row (by its first item) for the scrollbar. */
    fun <T> grid(
        items: List<T>,
        columns: Int,
        key: (T) -> Any,
        gap: androidx.compose.ui.unit.Dp = 12.dp,
        hgap: androidx.compose.ui.unit.Dp = gap,
        mark: ((T) -> String?)? = null,
        cell: @Composable (T, Modifier) -> Unit,
    ) {
        items.chunked(columns).forEach { row ->
            mark?.invoke(row.first())?.let { marks.add(count, it) }
            scope.item(key = "row:" + key(row.first())) {
                Row(Modifier.fillMaxWidth().padding(bottom = gap), horizontalArrangement = Arrangement.spacedBy(hgap)) {
                    row.forEach { cell(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            count++
        }
    }

    fun <T> rows(items: List<T>, key: (T) -> Any, row: @Composable (T) -> Unit) {
        items.forEach { t -> scope.item(key = key(t)) { row(t) } }
        count += items.size
    }
}

/**
 * The Diary's and the Watchlist's list manners (0.51). A new sort, direction or view starts at the top. Starting a
 * search remembers where you were; clearing it puts you back there. Back with a search on: the keyboard goes first
 * (the system does that), then Back clears the search and restores the list, and only then navigates as usual.
 * The header's row stays put through all of it ([QuickBarState.startOver]). [part]: which of its lists is open (the
 * Watchlist's films or shows); each one comes back where you left it.
 */
@Composable
internal fun ListManners(list: androidx.compose.foundation.lazy.LazyListState, header: QuickBarState, name: String, order: String, query: String, part: String = "", active: () -> Boolean = { true }, clear: () -> Unit) {
    val memory = LocalNav.current.lists
    val here = partsKey(name)
    val searching = query.isNotBlank()
    var lastPart by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(part) }
    var lastOrder by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(order) }
    androidx.compose.runtime.SideEffect {
        if (order != lastOrder) {
            lastOrder = order
            lastPart = part
            memory.forgetUnder(here)
            header.startOver()
        } else if (part != lastPart) {
            // Where the other one was left; what a search shows has no place of its own.
            if (!searching) memory.put(here + lastPart, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
            lastPart = part
            header.startOver(searching, at = if (searching) null else memory.get(here + part))
        }
    }
    var was by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(searching) }
    androidx.compose.runtime.SideEffect {
        if (searching && !was) {
            was = true
            memory.put(here + part, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
            header.startOver(searching = true)
        }
    }
    LaunchedEffect(searching) {
        if (searching || !was) return@LaunchedEffect
        was = false
        // The other kind, if you switched while searching, may not have been open before: its top.
        val (to, off) = memory.get(here + part) ?: return@LaunchedEffect header.startOver()
        // The full list may come back a frame later (the Diary filters off the main thread).
        kotlinx.coroutines.withTimeoutOrNull(1500) {
            androidx.compose.runtime.snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > to }
        }
        list.scrollToItem(to, off)
        header.release()
    }
    TopOnReselect(list, active)
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.activity.compose.BackHandler(enabled = searching && LocalTabOpen.current) {
        focus.clearFocus()
        clear()
    }
}

/** Tapping the open tab again takes its list back to the top (1.0.8), and its big title back with it ([Page]). */
@Composable
internal fun TopOnReselect(list: androidx.compose.foundation.lazy.LazyListState, active: () -> Boolean = { true }) {
    val nav = LocalNav.current
    val open = rememberUpdatedState(LocalTabOpen.current)
    LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { nav.toTop }.drop(1).collect {
            // A finger on the list stops it, this time only.
            if (open.value && active()) try { list.animateScrollToItem(0) } catch (e: kotlinx.coroutines.CancellationException) { kotlinx.coroutines.currentCoroutineContext().ensureActive() }
        }
    }
}

/** Bottom room a fast-scroll bubble keeps for a floating button: 16 dp margin + 56 dp button + 8 dp. */
internal val FAB_CLEARANCE = 80.dp

/** Under what [ListMemory] keeps where each part of a tab's list was left. */
internal fun partsKey(name: String) = "tabs|$name/"

/** Which page a list lives on: "tabs" for the tabs, the route otherwise (0.81, [rememberKeptListState]). */
val LocalRouteKey = androidx.compose.runtime.staticCompositionLocalOf { "tabs" }

/**
 * Where each list was when its page went under another (0.81). Popped pages forget theirs ([forget]). One per [Nav],
 * so it goes with the screen: kept for the whole process, it opened a closed and reopened app part way down its lists,
 * under a big title that was open again.
 */
internal class ListMemory {
    private val spots = HashMap<String, Pair<Int, Int>>()
    fun get(k: String): Pair<Int, Int>? = spots[k]
    fun put(k: String, v: Pair<Int, Int>) { spots[k] = v }
    fun forget(route: String) { spots.keys.removeAll { it.startsWith("$route|") } }
    fun forgetUnder(prefix: String) { spots.keys.removeAll { it.startsWith(prefix) } }
}

/**
 * A list that comes back exactly where it was (0.81, the owner's bug: Rewind → Lines → Back landed at Insights).
 * The index and offset are kept per page and list, and applied again once the list has laid out enough items:
 * a list whose later rows arrive a moment late (Rewind's insights) used to be clamped to its end on the first layout.
 */
@Composable
internal fun rememberKeptListState(name: String, top: Boolean = false): androidx.compose.foundation.lazy.LazyListState {
    val key = LocalRouteKey.current + "|" + name
    val memory = LocalNav.current.lists
    // [top]: start at the top this time (the Watchlist's other segment after a sort/view change, 0.91).
    val spot = remember(key) { if (top) 0 to 0 else memory.get(key) }
    val state = androidx.compose.runtime.saveable.rememberSaveable(key, saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
        androidx.compose.foundation.lazy.LazyListState(spot?.first ?: 0, spot?.second ?: 0)
    }
    val target = remember(key) { if (top) 0 to 0 else spot ?: (state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset) }
    LaunchedEffect(state) {
        if (target.first == 0 && target.second == 0) return@LaunchedEffect
        val ready = kotlinx.coroutines.withTimeoutOrNull(1500) {
            androidx.compose.runtime.snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > target.first }
        } ?: return@LaunchedEffect
        // On the next frame, not from inside the layout that reported the items.
        androidx.compose.runtime.withFrameNanos { }
        if (!state.isScrollInProgress && (state.firstVisibleItemIndex != target.first || state.firstVisibleItemScrollOffset != target.second)) {
            state.scrollToItem(target.first, target.second)
        }
    }
    androidx.compose.runtime.DisposableEffect(state) {
        onDispose { memory.put(key, state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset) }
    }
    return state
}

