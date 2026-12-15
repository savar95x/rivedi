@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * Score bands for sorting and filtering by your headline score (they replaced the verdict tiers in 0.22). 0.94.15, the
 * owner's bands: 9 and up Goated, 8 – 8.9 Great, 7 – 7.9 Good, 6 – 6.9 Decent, below 6 Not my type, unrated. Names
 * are filter keys: keep them stable (GOAT is new; the others kept their names).
 */
enum class Band(val label: String) {
    // Words, not ranges (0.28, the owner's ask): the score itself is on every row.
    GOAT("Goated"), TOP("Great"), HIGH("Good"), MID("Decent"), LOW("Not my type"), NONE("Unrated");

    companion object {
        fun of(tenths: Int?): Band = when {
            tenths == null -> NONE
            tenths >= 90 -> GOAT
            tenths >= 80 -> TOP
            tenths >= 70 -> HIGH
            tenths >= 60 -> MID
            else -> LOW
        }
    }
}

/** "1990s"; null when the year isn't known. */
internal fun decade(year: Int?): String? = year?.let { "${it / 10 * 10}s" }

/** Comparator for decade labels, newest first. */
internal val newestDecade: Comparator<Facet.Option> = compareByDescending { it.key.removeSuffix("s").toIntOrNull() ?: Int.MIN_VALUE }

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
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear search", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
            if (options != null) {
                var open by remember { mutableStateOf(false) }
                Box {
                    // An icon, not a labelled capsule (0.94.6, the owner's ask); the current sort is read out, not shown.
                    // 0.94.7: the plainer sort mark, 18 dp like the glass, centred in a 40 dp round target so it sits
                    // 16 dp from the bar's end (5 dp padding + 11 dp), as the glass sits 16 dp from its start.
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Sort and view") { focus.clearFocus(); open = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            if (optionsLabel.isBlank()) "Sort and view" else "Sort and view, $optionsLabel",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        open, onDismissRequest = { open = false },
                        shape = RoundedCornerShape(22.dp),
                        containerColor = scheme.surfaceContainer,
                    ) { options { open = false } }
                }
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
    /** The row's surface, if not the usual (0.94.1: a lifted Diary row is a step lighter). */
    color: androidx.compose.ui.graphics.Color? = null,
    /** A wash of colour from the poster's side, fading out across the row (0.94.3: a lifted Diary row). */
    tint: androidx.compose.ui.graphics.Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val container = color ?: MaterialTheme.colorScheme.surfaceContainer
    // Text always in the page's cream, whatever the surface (0.94.2: a custom colour gave Surface no content colour,
    // so a lifted row's title came out dark grey).
    Surface(color = container, contentColor = MaterialTheme.colorScheme.onSurface, shape = shape, modifier = modifier.fillMaxWidth()) {
        Box {
            if (tint != null) Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(tint, androidx.compose.ui.graphics.Color.Transparent))))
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

/**
 * Only the filters that are on, each a chip you can tap away; nothing at all when none are. The rest live behind
 * the filter button, so the screen shows what matters and no more.
 */
@Composable
internal fun ActiveFilters(facets: List<Facet>, picks: Picks, onPicks: (Picks) -> Unit) {
    val on = facets.flatMap { f -> picks[f.id].orEmpty().map { k -> Triple(f.id, k, f.options.firstOrNull { it.key == k }?.label ?: k) } }
    if (on.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        on.forEach { (facet, key, label) ->
            InputChip(
                selected = true,
                onClick = { onPicks(picks.toggle(facet, key)) },
                label = { Text(label, maxLines = 1) },
                trailingIcon = { Icon(Icons.Rounded.Close, "Remove $label", Modifier.size(InputChipDefaults.IconSize)) },
            )
        }
        if (on.size > 1) TextButton(onClick = { onPicks(emptyMap()) }) { Text("Clear all") }
    }
}

/**
 * Everything about what the list shows, on one page (it slides in like any other page; the owner found bottom
 * sheets jittery): the filters ([facets]: "kind" and "length" as one-tap segments, the rest as chips with the first
 * few showing), then [arrange] (sort, view). Changes apply as you tap; the button at the bottom says how many are
 * left and goes back.
 */
@Composable
internal fun FilterPage(
    facets: List<Facet>,
    picks: Picks,
    onPicks: (Picks) -> Unit,
    shown: Int,
    noun: String,
    onBack: () -> Unit,
    arrange: @Composable () -> Unit,
) {
    Page("Filter", onBack = onBack, actions = { if (picks.active().isNotEmpty()) TextButton(onClick = { onPicks(emptyMap()) }) { Text("Reset") } }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                FilterControls(facets, picks, onPicks)
                HorizontalDivider()
                arrange()
            }
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).heightIn(min = 56.dp)) {
                Text(if (shown == 0) "Nothing matches" else "Show $shown $noun")
            }
        }
    }
}

@Composable
private fun FilterControls(facets: List<Facet>, picks: Picks, onPicks: (Picks) -> Unit) {
    facets.forEach { f ->
        val chosen = picks[f.id].orEmpty()
        if (f.options.size < 2 && chosen.isEmpty()) return@forEach
        when (f.id) {
            // One at a time: "All" plus each option, as segments.
            "kind", "length" -> Column {
                SheetLabel(f.label)
                val opts = listOf<Facet.Option?>(null) + f.options.filter { it.key != Length.UNKNOWN.name }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    opts.forEachIndexed { i, o ->
                        SegmentedButton(
                            selected = if (o == null) chosen.isEmpty() else o.key in chosen,
                            onClick = { onPicks(if (o == null) picks - f.id else picks + (f.id to setOf(o.key))) },
                            shape = SegmentedButtonDefaults.itemShape(i, opts.size),
                            colors = segmentColors(),
                            icon = {},
                        ) { Text(o?.label ?: "All", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            else -> Column {
                SheetLabel(f.label)
                var more by remember { mutableStateOf(false) }
                val few = 8
                val visible = if (more || f.options.size <= few + 2) f.options else f.options.take(few).let { top -> top + f.options.drop(few).filter { it.key in chosen } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    visible.forEach { o -> Chip(o.key in chosen, { onPicks(picks.toggle(f.id, o.key)) }) { Text(o.label) } }
                    if (visible.size < f.options.size) {
                        TextButton(onClick = { more = true }) { Text("${f.options.size - visible.size} more") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))

/** "6 of 48", quietly, under the search while it's narrowing things. */
@Composable
internal fun ResultLine(shown: Int, total: Int, noun: String) {
    Text(
        if (shown == 0) "Nothing matches" else "$shown of $total $noun",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = CONTENT_INSET, top = 4.dp, bottom = 4.dp),
    )
}

/**
 * A section heading that stays at the top while its section scrolls under it: the label, how many, and (when
 * [folded] isn't null) a chevron to fold the section away. Opaque so rows don't show through.
 */
@Composable
internal fun SectionHeader(label: String, count: Int?, folded: Boolean? = null, onToggle: (() -> Unit)? = null, trailing: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val turn by animateFloatAsState(if (folded == true) -90f else 0f, label = "chevron")
    Row(
        Modifier.fillMaxWidth().background(scheme.surface)
            .then(if (onToggle != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle) else Modifier)
            .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
        if (folded != null) {
            Icon(
                Icons.Rounded.ExpandMore,
                if (folded) "Show $label" else "Hide $label",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(20.dp).rotate(turn),
            )
        }
    }
}

/** Items laid out [columns] to a row inside a LazyColumn, so grids can share sticky headers and folding. */
internal fun <T> LazyListScope.gridRows(
    items: List<T>,
    columns: Int,
    key: (T) -> Any,
    gap: androidx.compose.ui.unit.Dp = 12.dp,
    cell: @Composable (T, Modifier) -> Unit,
) {
    items.chunked(columns).forEach { row ->
        item(key = "row:" + key(row.first())) {
            Row(Modifier.fillMaxWidth().padding(bottom = gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * The muted second line of every list row (0.93, the owner's ask: one size everywhere): the Diary's day, the
 * Watchlist's year, Watching's "S2 · E3" and how long ago. Tabular figures so dates and episodes line up. bodySmall
 * (0.93.1: the owner preferred the smaller size to 0.93.0's bodyMedium).
 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun rowSub(): androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")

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

/** A film/TV mark and a short muted text, as on [YearLine] (0.83: the Diary's List row). Just the mark when blank. */
@Composable
internal fun MarkLine(kind: Kind, text: String, modifier: Modifier = Modifier, filmMark: Boolean = true) {
    val c = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val mark = kind == Kind.TV || filmMark
        if (mark) Icon(if (kind == Kind.TV) Icons.Rounded.Tv else Icons.Rounded.Movie, kind.label, tint = c, modifier = Modifier.size(12.dp))
        if (text.isNotBlank()) {
            if (mark) Spacer(Modifier.width(4.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = c, maxLines = 1, softWrap = false)
        }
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
    shared: String? = null,
    title: String = t.name,
    // One line and "…" in every list (0.93, the owner's ask: the Watchlist wrapped where the Diary cut).
    titleLines: Int = 1,
    /** The short muted line under the title; none (0.87: the Diary) centres the title on the poster. */
    line: (@Composable () -> Unit)? = null,
    /** Inline after the title (0.87: a show's TV mark and "· S3" in the Diary). */
    titleSuffix: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color? = null,
    tint: androidx.compose.ui.graphics.Color? = null,
    /** The title's style (0.94.20: the Diary's rows take [DIARY_TITLE]). */
    titleStyle: androidx.compose.ui.text.TextStyle? = null,
    /** Padding above and below (0.94.20: the Diary's rows [DIARY_ROW_PAD]). */
    pad: androidx.compose.ui.unit.Dp = ROW_PAD,
) {
    // Leaner since 0.93.11 (the owner: the List is for reading and scrolling, the Gallery shows the posters): a 44 dp
    // poster (was 52) and 10 dp above and below (was 12), 86 dp a row instead of 102.
    Pill(onClick = onClick, modifier = modifier, shape = shape, onLongClick = onLongClick, color = color, tint = tint, padding = androidx.compose.foundation.layout.PaddingValues(start = CONTENT_INSET, end = 16.dp, top = pad, bottom = pad)) {
        Poster(t, ROW_POSTER, corner = 10.dp, showName = false, shared = shared)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = titleStyle ?: MaterialTheme.typography.titleMedium, maxLines = titleLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                titleSuffix?.invoke()
            }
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

/** A list row's poster width and its padding above and below (0.93.11: leaner rows). */
internal val ROW_POSTER = 44.dp
internal val ROW_PAD = 10.dp

/**
 * The Diary's rows (0.94.20, the owner's type pass): titles about 15 % smaller than titleMedium, the day line a step
 * smaller, 5 dp above and below the poster (76 dp a row, was 86). The poster, the pill and the gaps stay.
 */
internal val DIARY_ROW_PAD = 5.dp
internal const val DIARY_TITLE_SP = 14f
internal const val DIARY_DAY_SP = 11f

/**
 * The quiet lines under the search bar (0.94.20, the owner's type pass): the Watchlist's Films / Shows and the Diary's
 * year line, siblings. Their text starts at the large title's edge (16 dp from the screen), 13 dp under the field.
 */
internal const val SUBLINE_SP = 11.5f
internal val SUBLINE_TOP = 13.dp

/** A lifted list row's corners (0.93.11): whole, out of its group; reached corner by corner with the lift (0.93.15). */
internal val ROW_LIFT_CORNERS = Corners.all(24.dp)

/** The Gallery view's gap between posters (0.93): just enough to tell them apart. */
internal val GALLERY_GAP = 2.dp

/**
 * One poster in the Gallery view (0.93): the poster alone, filling its cell, small corners, no caption, badge or
 * heading. Long-press lifts it in place and opens the anchored window over the blurred wall (0.93.11, [PeekLayer]),
 * saying [peek]'s content. While lifted it's hidden here (its copy is drawn over the blur, carrying the shared key).
 */
@Composable
internal fun GalleryTile(
    t: Title,
    modifier: Modifier,
    shared: String? = null,
    key: String = shared ?: t.id,
    /** The window's content; null, no long-press. */
    peek: (() -> PeekContent)? = null,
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
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (peek == null) null else ({
                    val w = with(density) { anchor.rect.width.toDp() }
                    nav.lift(haptics, PeekSpec(key, shared, t, anchor.rect, LiftShape.same(GALLERY_CORNER), 1.06f, peek(), onClick) { sh, open ->
                        Box(Modifier.fillMaxSize().clickable(onClick = open)) { Poster(t, w, corner = 0.dp, showName = true, shared = sh) }
                    })
                }),
            ),
    ) {
        Poster(t, maxWidth, corner = GALLERY_CORNER, showName = true, shared = shared.takeIf { !lifted })
    }
}

private val GALLERY_CORNER = 4.dp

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

/** A poster that fills its cell, with an optional badge in the corner. */
@Composable
internal fun CellPoster(t: Title, corner: androidx.compose.ui.unit.Dp = 12.dp, shared: String? = null, badge: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Poster(t, maxWidth, corner = corner, showName = true, shared = shared)
        if (badge != null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { badge() }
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
 * Sort and view in one small panel (0.29: the owner found the menu of headings, ticks and icon rows cluttered).
 * Sorts are words in pills, the chosen one filled; views are three or four tiles, icon over a short name. A pick
 * applies at once and closes the panel (0.94.7, the owner; 0.35–0.94.6 kept it open until a tap outside).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun OptionsPanel(
    sorts: List<String>,
    sort: Int,
    onSort: (Int) -> Unit,
    views: List<Pair<ImageVector, String>>,
    view: Int,
    onView: (Int) -> Unit,
    /** Something after a sort's label (0.93.1: the Watchlist's Added arrow). */
    sortTrailing: (@Composable (Int) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(264.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (sorts.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sorts.forEachIndexed { i, label ->
                    val on = i == sort
                    Surface(
                        onClick = { onSort(i) },
                        shape = CircleShape,
                        color = if (on) Accent.selected else scheme.surfaceContainerHighest,
                        contentColor = if (on) Accent.onSelected else scheme.onSurfaceVariant,
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            sortTrailing?.invoke(i)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            views.forEachIndexed { i, (icon, label) ->
                val on = i == view
                Surface(
                    onClick = { onView(i) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (on) Accent.selected else scheme.surfaceContainerHighest,
                    contentColor = if (on) Accent.onSelected else scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).height(58.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(icon, null, Modifier.size(20.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A small heading inside a menu ("Sort by", "View"). */
@Composable
internal fun MenuHeading(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp))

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

/** The ⋮ at the top of each tab: add past watches, and Settings. */
@Composable
internal fun TabMenu(onPast: () -> Unit) {
    val nav = LocalNav.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Add past watches") }, leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { open = false; onPast() })
            DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) }, onClick = { open = false; nav.open(Route.SettingsPage) })
        }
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

/** Layouts as segments: icon and name when three or fewer fit, icons alone beyond that so no word is cut short. */
@Composable
internal fun <T> ViewChoice(options: List<T>, selected: T, label: (T) -> String, icon: (T) -> ImageVector, onSelect: (T) -> Unit) {
    val named = options.size <= 3
    Column {
        SheetLabel("View")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, v ->
                SegmentedButton(
                    selected = v == selected,
                    onClick = { onSelect(v) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    colors = segmentColors(),
                    icon = { if (named) Icon(icon(v), null, Modifier.size(18.dp)) },
                ) { if (named) Text(label(v), maxLines = 1) else Icon(icon(v), label(v), Modifier.size(20.dp)) }
            }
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
 */
@Composable
internal fun ListManners(list: androidx.compose.foundation.lazy.LazyListState, order: String, query: String, clear: () -> Unit) {
    var lastOrder by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(order) }
    LaunchedEffect(order) {
        if (order != lastOrder) {
            lastOrder = order
            list.scrollToItem(0)
        }
    }
    var savedIndex by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(-1) }
    var savedOffset by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val searching = query.isNotBlank()
    var was by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(searching) }
    LaunchedEffect(searching) {
        if (searching == was) return@LaunchedEffect
        was = searching
        if (searching) {
            savedIndex = list.firstVisibleItemIndex
            savedOffset = list.firstVisibleItemScrollOffset
            list.scrollToItem(0)
        } else if (savedIndex >= 0) {
            val to = savedIndex
            val off = savedOffset
            savedIndex = -1
            // The full list may come back a frame later (the Diary filters off the main thread).
            kotlinx.coroutines.withTimeoutOrNull(1500) {
                androidx.compose.runtime.snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > to }
            }
            list.scrollToItem(to, off)
        }
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.activity.compose.BackHandler(enabled = searching) {
        focus.clearFocus()
        clear()
    }
}

/** Bottom room a fast-scroll bubble keeps for a floating button: 16 dp margin + 56 dp button + 8 dp. */
internal val FAB_CLEARANCE = 80.dp

/** Which page a list lives on: "tabs" for the tabs, the route otherwise (0.81, [rememberKeptListState]). */
val LocalRouteKey = androidx.compose.runtime.staticCompositionLocalOf { "tabs" }

/** Where each list was when its page went under another (0.81). Popped pages forget theirs ([forget]). */
internal object ListMemory {
    private val spots = HashMap<String, Pair<Int, Int>>()
    fun get(k: String): Pair<Int, Int>? = spots[k]
    fun put(k: String, v: Pair<Int, Int>) { spots[k] = v }
    fun forget(route: String) { spots.keys.removeAll { it.startsWith("$route|") } }
    fun clear() = spots.clear()
}

/**
 * A list that comes back exactly where it was (0.81, the owner's bug: Rewind → Lines → Back landed at Insights).
 * The index and offset are kept per page and list, and applied again once the list has laid out enough items:
 * a list whose later rows arrive a moment late (Rewind's insights) used to be clamped to its end on the first layout.
 */
@Composable
internal fun rememberKeptListState(name: String, top: Boolean = false): androidx.compose.foundation.lazy.LazyListState {
    val key = LocalRouteKey.current + "|" + name
    // [top]: start at the top this time (the Watchlist's other segment after a sort/view change, 0.91).
    val spot = remember(key) { if (top) 0 to 0 else ListMemory.get(key) }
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
        onDispose { ListMemory.put(key, state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset) }
    }
    return state
}

