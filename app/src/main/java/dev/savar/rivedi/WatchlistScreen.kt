@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.ColumnScope
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * How the watchlist is ordered (0.93, the owner's call: two sorts). **Recently added** (the default; tapping it again
 * flips to oldest first, ADDED_OLD) and **IMDb rating** (in the Diary's bands by IMDb's score, titles without one
 * last). A–Z, First added, Shortest, Metascore and Tomatoes went in 0.41; release year in 0.91. Names are saved in
 * prefs: never rename one; a removed one (YEAR_NEW, YEAR_OLD) reads as Recently added.
 */
/** [short] is what the search bar's capsule says. */
enum class ListSort(val label: String, val short: String) {
    // 0.93.1: one word each, "Added" and "Rating"; the arrow beside Added says the direction (no label changes).
    ADDED_NEW("Added", "Added"),
    ADDED_OLD("Added", "Added"),
    /** IMDb only; titles without a rating go last. */
    IMDB("Rating", "Rating"),
}

/** The panel's two pills: added (either direction) and IMDb rating. */
internal fun listSortPill(s: ListSort): Int = if (s == ListSort.IMDB) 1 else 0

/** Tapping pill [i]: the added pill flips direction when it's already the sort; the IMDb pill just picks. */
internal fun nextListSort(current: ListSort, i: Int): ListSort = when {
    i == 1 -> ListSort.IMDB
    current == ListSort.ADDED_NEW -> ListSort.ADDED_OLD
    else -> ListSort.ADDED_NEW
}


/**
 * How the watchlist is laid out (0.41: two views): a row with a small poster (List, the default: you haven't seen
 * these, so the poster helps you recall them), or posters three across (0.90: two across stretched Wikipedia's
 * ~250 px posters to twice their size). Names are saved: never rename one; LARGE is
 * shown as Posters, and a saved COMPACT or GRID reads as List.
 */
enum class ListView(val label: String, val columns: Int, val icon: ImageVector) {
    LIST("List", 1, Icons.AutoMirrored.Rounded.ViewList),
    LARGE("Posters", 3, Icons.Rounded.GridView),
    // 0.93, an experiment (the owner's ask, past the two-view rule): posters only, three across, tiny gaps.
    GALLERY("Gallery", 3, Icons.Rounded.GridOn),
}

/**
 * The watchlist's search and filters (kept while the app is open), the segment (0.76: Films | Shows; remembered since
 * 0.80, across tabs and launches), and one sort and one view for both segments (0.91, kept across launches, prefs
 * `sort`/`layout`; 0.76–0.90 kept a pair per segment, and the films' pair is what carries over). Each segment still
 * keeps its own scroll position.
 */
object WatchlistPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    /** Which list you're looking at (0.76): films (the default) or shows. Not a view or a sort. */
    var segment by mutableStateOf(Kind.MOVIE)
    var sort by mutableStateOf(ListSort.ADDED_NEW)
        private set
    var view by mutableStateOf(ListView.LIST)
        private set

    /**
     * Segments whose list should start at the top when it next appears (0.91): a sort or view changed while it was
     * off screen. Without this its kept scroll position would be put back over the jump to the top.
     */
    internal var stale by mutableStateOf(emptySet<Kind>())
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sort = ListSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ListSort.ADDED_NEW
        // A row with a poster by default: on a watchlist you need it to remember what a film is. "layout" since 0.23.
        view = ListView.entries.firstOrNull { it.name == p.getString("layout", null) } ?: ListView.LIST
        segment = Kind.entries.firstOrNull { it.name == p.getString("segment", null) } ?: Kind.MOVIE
        // The shows' own pair (0.76–0.90) is gone; a removed sort name is saved back as Recently added.
        p.edit().remove("sort_tv").remove("layout_tv").putString("sort", sort.name).apply()
    }

    /** Switches Films | Shows and remembers it (0.80: it read as reset to Films whenever the app was rebuilt). */
    fun choose(ctx: Context, k: Kind) {
        segment = k
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putString("segment", k.name).apply()
    }

    /** Sets the sort and view for both segments; a change sends both lists to the top. */
    fun set(ctx: Context, sort: ListSort = this.sort, view: ListView = this.view) {
        loaded = true
        if (sort != this.sort || view != this.view) stale = Kind.entries.toSet() - segment
        this.sort = sort
        this.view = view
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit()
            .putString("sort", sort.name).putString("layout", view.name).apply()
    }
}

/** Everything a watchlist title can be filtered by. */
internal fun titleKeys(t: Title, facet: String): Collection<String> = when (facet) {
    "kind" -> listOf(t.kind.name)
    "genre" -> Genres.of(t)
    "decade" -> listOfNotNull(decade(t.year))
    "length" -> listOfNotNull(Length.of(t)?.name)
    "credit" -> t.credit.split(",", " and ").map { it.trim() }.filter { it.isNotEmpty() }
    else -> emptyList()
}

internal fun titleText(t: Title): List<String> = listOf(t.name, t.credit) + t.genres + listOfNotNull(t.year?.toString())

/**
 * The watchlist in headed sections: months added, or the IMDb bands. Pinned titles come first (most recently pinned
 * on top) only in the default view, Recently added (0.93, the owner's ask); oldest first and by IMDb they sit in
 * their place like any other title.
 */
internal fun sections(all: List<Title>, sort: ListSort, today: LocalDate = LocalDate.now()): List<Pair<String?, List<Title>>> {
    if (sort != ListSort.ADDED_NEW) return grouped(all, sort, today)
    val pinned = all.filter { it.pinnedAt != null }.sortedByDescending { it.pinnedAt }
    val rest = grouped(all.filter { it.pinnedAt == null }, sort, today)
    if (pinned.isEmpty()) return rest
    // An unheaded rest would read as part of the pinned group.
    return listOf("Pinned" to pinned) + rest.map { (h, list) -> (h ?: "Everything else") to list }
}

internal fun sorted(titles: List<Title>, sort: ListSort): List<Title> {
    // By name first, then a stable sort on the real key: ties stay alphabetical, and names are folded once.
    val byName = titles.sortedByName { it.name }
    return when (sort) {
        ListSort.ADDED_NEW -> titles.sortedByDescending { it.watchlistAt ?: 0 }
        ListSort.ADDED_OLD -> titles.sortedBy { it.watchlistAt ?: 0 }
        ListSort.IMDB -> byName.sortedByDescending { Critics.imdb(it) ?: -1.0 }
    }
}

private fun grouped(titles: List<Title>, sort: ListSort, today: LocalDate): List<Pair<String?, List<Title>>> {
    if (titles.isEmpty()) return emptyList()
    val list = sorted(titles, sort)
    val key: ((Title) -> String)? = when (sort) {
        ListSort.ADDED_NEW, ListSort.ADDED_OLD -> { t -> monthHeading(t.watchlistAt, today) }
        // The Diary's bands on IMDb's score (0.93: one unheaded group read as "Everything else").
        ListSort.IMDB -> { t -> Band.of(Critics.imdb(t)?.let { (it * 10).roundToInt() }).let { if (it == Band.NONE) "No IMDb rating" else it.label } }
    }
    if (key == null) return listOf(null to list)
    val out = mutableListOf<Pair<String?, MutableList<Title>>>()
    list.forEach { t ->
        val k = key(t)
        if (out.lastOrNull()?.first == k) out.last().second += t else out += k to mutableListOf(t)
    }
    return out
}

/** Before 2001: not a real date (very old data or tests stored an order, not a time). */
private const val SANE = 978_307_200_000L

/** "December", "October 2025": the Diary's month headings ([Fmt.month], 0.93; "This month" and "Last month" went). */
internal fun monthHeading(at: Long?, today: LocalDate): String {
    if (at == null || at < SANE) return "Earlier"
    return Fmt.month(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate(), today)
}

@Composable
fun WatchlistScreen(onAdd: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { WatchlistPrefs.load(ctx) }
    val query = WatchlistPrefs.query
    val segment = WatchlistPrefs.segment
    val shelf = Store.shelf()
    val watchlist = Store.watchlist()
    // Shows you're watching live here, in Shows (0.80), so the tab is useful even with an empty watchlist.
    val any = watchlist.isNotEmpty() || shelf.isNotEmpty()
    // Each list's count for the pill: shows count what you're watching too.
    val counts = remember(watchlist, shelf) {
        val watchingIds = shelf.map { it.titleId }.toSet()
        mapOf(
            Kind.MOVIE to watchlist.count { it.kind == Kind.MOVIE },
            Kind.TV to watchlist.count { it.kind == Kind.TV && it.id !in watchingIds } + watchingIds.size,
        )
    }
    // The pill's thumb lives out here, above both segments' lists, so it slides across instead of jumping (0.79).
    val pill = rememberSlidePillState()
    // Each segment keeps its own scroll position (and its list manners) while you flip between them, and across tabs.
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // The segments' lists while they're on screen (two during the crossfade), for the one pill and the one search bar.
    val lists = remember { androidx.compose.runtime.mutableStateMapOf<Kind, androidx.compose.foundation.lazy.LazyListState>() }
    val searching = query.isNotBlank()
    // The search bar moves with the list and the button folds to its icon while it's gone, as in Gmail (0.73).
    val fab = rememberQuickBarState()
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        val nav = LocalNav.current
        // Tonight opens as its own page (0.42: the List | Tonight switch is gone); back returns here.
        Page("Watchlist", serif = true, actions = {
            if (any) {
                FilledTonalButton(onClick = { ExplorePrefs.opened(); nav.open(Route.Tonight) }, contentPadding = PaddingValues(start = 12.dp, end = 16.dp), modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.Theaters, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tonight")
                }
            }
            TabMenu(onPast)
        }) { pad ->
            val density = androidx.compose.ui.platform.LocalDensity.current
            Box(Modifier.fillMaxSize().padding(pad).clipToBounds()) {
                // Switching Films | Shows crossfades the lists (0.79, 150 ms). The pill and the search bar aren't part
                // of either list (0.80): two half-faded copies of them read as a flicker.
                androidx.compose.animation.Crossfade(segment, animationSpec = androidx.compose.animation.core.tween(150), label = "segment") { seg ->
                    holder.SaveableStateProvider(seg.name) {
                        WatchlistList(seg, any, shelf, onAdd, lists)
                    }
                }
                if (any) {
                    // The pill rides where the list keeps room for it (the "segments" item), in the list on screen;
                    // while the lists crossfade it stays put on the outgoing one until the new one has laid out.
                    val pillTop = remember {
                        derivedStateOf {
                            fun top(k: Kind) = lists[k]?.layoutInfo?.let { info -> info.visibleItemsInfo.firstOrNull { it.key == "segments" }?.let { it.offset + info.beforeContentPadding } }
                            top(WatchlistPrefs.segment) ?: Kind.entries.firstNotNullOfOrNull { k -> if (k != WatchlistPrefs.segment) top(k) else null }
                        }
                    }
                    SlidePill(
                        pill, listOf(Kind.MOVIE, Kind.TV), segment,
                        { (if (it == Kind.TV) "Shows" else "Films") to (counts[it] ?: 0).toString() },
                        Modifier
                            .offset { IntOffset(0, pillTop.value ?: -100_000) }
                            .padding(start = 16.dp + CONTENT_INSET),
                    ) { WatchlistPrefs.choose(ctx, it) }
                    // The search bar rides over the list, moving with it 1:1 (0.73; 0.42 slid it in and out on a trigger).
                    val atTop by remember { derivedStateOf { lists[WatchlistPrefs.segment]?.canScrollBackward != true } }
                    val n = counts[segment] ?: 0
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        SearchField(
                            WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search $n " + if (segment == Kind.TV) (if (n == 1) "show" else "shows") else (if (n == 1) "film" else "films"),
                            options = { close -> WatchlistOptions(close) },
                            optionsLabel = WatchlistPrefs.sort.short,
                        )
                    }
                }
            }
        }
        if (any) {
            FoldingFab(
                expanded = fab.fabExpanded,
                icon = Icons.Rounded.Add,
                text = "Add",
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

/** Space above and below the pill in its list item. */
private val PILL_PAD = 4.dp

/** One segment's list: the pill's place, Watching (shows), then the watchlist's groups. */
@Composable
private fun BoxScope.WatchlistList(
    seg: Kind,
    any: Boolean,
    shelf: List<Watch>,
    onAdd: () -> Unit,
    lists: MutableMap<Kind, androidx.compose.foundation.lazy.LazyListState>,
) {
    val query = WatchlistPrefs.query
    val searching = query.isNotBlank()
    val view = WatchlistPrefs.view
    val sort = WatchlistPrefs.sort
    val (all, shown) = rememberWatchlistSearch(seg)
    // Shows in progress (0.80), most recently moved on first, through the same search.
    val watchingAll = remember(shelf, seg) { if (seg != Kind.TV) emptyList() else shelf.mapNotNull { w -> Store.title(w.titleId)?.let { w to it } } }
    val watching = remember(watchingAll, query) {
        val q = Query(query)
        if (q.blank) watchingAll else watchingAll.filter { (_, t) -> q.hits(haystack(titleText(t))) }
    }
    val groups = remember(shown, sort) { sections(shown, sort) }
    // A sort or view changed while this segment was off screen: it opens at the top, not where it was (0.91).
    val fresh = remember { seg in WatchlistPrefs.stale }
    val list = rememberKeptListState("watchlist-" + seg.name, top = fresh)
    if (fresh) androidx.compose.runtime.SideEffect { WatchlistPrefs.stale = WatchlistPrefs.stale - seg }
    // Posters a screen ahead (0.81), at the grid's size: three across, as the Diary's (0.90).
    if (view != ListView.LIST) {
        val ahead = remember(watching, groups) { watching.map { it.second } + groups.flatMap { it.second } }
        PrefetchPosters(list, ahead, if (view == ListView.GALLERY) galleryCellWidth() else posterCellWidth())
    }
    androidx.compose.runtime.DisposableEffect(list) {
        lists[seg] = list
        onDispose { if (lists[seg] === list) lists.remove(seg) }
    }
    val marks = remember { MarksRef() }
    ListManners(list, "${sort.name}/${view.name}", query) { WatchlistPrefs.query = "" }
    val heading = @Composable { label: String ->
        // List headings at CONTENT_INSET (over the row posters); Posters headings flush with the grid (0.78).
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = if (view == ListView.LARGE) GRID_INSET else CONTENT_INSET, top = 12.dp, bottom = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        // The count at the end is the bottom room when it shows (0.93.2, [EndCount]).
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (!any || searching || (all.isEmpty() && watchingAll.isEmpty())) LIST_END else 0.dp, top = if (!any) 0.dp else QuickBarSpace),
    ) {
        val ix = Indexer(this)
        marks.marks = ix.marks
        if (!any) {
            ix.item("empty") {
                Empty(
                    Icons.Rounded.BookmarkAdd,
                    "Nothing to watch yet",
                    "Keep the films and shows you mean to get to. Logging one takes it off the list.",
                    "Add a title",
                    onAdd,
                )
            }
            return@LazyColumn
        }
        // Films | Shows (0.76): room for the pill, which is drawn over the lists (0.80, see WatchlistScreen).
        // 8 dp under the search bar (its own margin), 4 dp under (0.93.2: the pill and the search bar read as one set
        // of controls; 0.80–0.93.1 had 4 dp above too).
        ix.item("segments") { Spacer(Modifier.padding(bottom = PILL_PAD).height(PILL_HEIGHT).fillMaxWidth()) }
        if (all.isEmpty() && watchingAll.isEmpty()) {
            ix.item("none") {
                Text(
                    if (seg == Kind.TV) "No shows on your watchlist" else "No films on your watchlist",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = CONTENT_INSET, top = 24.dp),
                )
            }
            return@LazyColumn
        }
        if (searching) ix.item("result") { ResultLine(shown.size + watching.size, all.size + watchingAll.size, "titles") }
        if (view == ListView.GALLERY) {
            // The Gallery (0.93): what you're watching, then the watchlist in the sort's order, one grid, no headings
            // or captions. The scrollbar's bubble still names the section.
            val cells: List<Pair<Title, Watch?>> = watching.map { (w, t) -> t to w } + groups.flatMap { (_, ts) -> ts.map { it to null } }
            val markOf = HashMap<String, String>()
            watching.forEach { (w, _) -> markOf["w:" + w.id] = "Watching" }
            groups.forEach { (label, ts) -> ts.forEach { markOf[it.id] = label ?: "" } }
            fun key(c: Pair<Title, Watch?>) = c.second?.let { "w:" + it.id } ?: c.first.id
            // 16 dp under the pill (its 4 + 12), twice the gap above it: the controls together, the wall a step apart.
            ix.item("galleryTop") { Spacer(Modifier.height(12.dp)) }
            ix.grid(cells, 3, { "g:" + key(it) }, gap = GALLERY_GAP, mark = { markOf[key(it)]?.ifBlank { null } }) { (t, w), m ->
                if (w != null) {
                    val nav = LocalNav.current
                    val since = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), LocalDate.now())
                    GalleryTile(t, m, peekTop = { PeekAbout(t) }, peekBottom = {
                        PeekYours(lead = null, line = "At " + Shows.progress(w).label, sub = "Moved on " + since.lowercase().let { if (it.endsWith("d") || it.endsWith("w") || it.endsWith("mo") || it.endsWith("y")) "$it ago" else it })
                    }) { nav.open(Route.Progress(w.id)) }
                } else {
                    WatchlistItem(t, view, m)
                }
            }
            if (!searching) ix.item("end") { if (seg == Kind.TV) EndCount(0, cells.size, GRID_INSET) else EndCount(cells.size, 0, GRID_INSET) }
            return@LazyColumn
        }
        if (watching.isNotEmpty()) {
            ix.header("h:watching", "Watching") { heading("Watching") }
            val today = LocalDate.now()
            fun since(w: Watch) = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), today)
            if (view == ListView.LIST) {
                watching.forEachIndexed { i, (w, t) ->
                    ix.item("watching:" + w.id) {
                        WatchingRow(t, w, since(w), groupShape(i, watching.size), Modifier.padding(bottom = if (i == watching.lastIndex) 0.dp else ListGap))
                    }
                }
            } else {
                ix.grid(watching, view.columns, { "watching:" + it.first.id }, gap = POSTER_VGAP, hgap = POSTER_HGAP) { (w, t), m -> WatchingTile(t, w, since(w), m) }
            }
        }
        groups.forEach { (label, titles) ->
            if (label != null) {
                ix.header("h:$label", label) { heading(label) }
            } else {
                ix.item("pad:$label") { Spacer(Modifier.height(8.dp)) }
            }
            // Rows sit in one Material list group (big corners at its ends, small between, 2 dp apart).
            if (view == ListView.LIST) {
                titles.forEachIndexed { i, t ->
                    ix.item(t.id) {
                        WatchlistItem(t, view, Modifier.padding(bottom = if (i == titles.lastIndex) 0.dp else ListGap), groupShape(i, titles.size))
                    }
                }
            } else {
                ix.grid(titles, view.columns, { it.id }, gap = POSTER_VGAP, hgap = POSTER_HGAP) { t, m -> WatchlistItem(t, view, m) }
            }
        }
        if (!searching) ix.item("end") {
            val n = shown.size + watching.size
            EndCount(if (seg == Kind.MOVIE) n else 0, if (seg == Kind.TV) n else 0, if (view == ListView.LIST) CONTENT_INSET else GRID_INSET)
        }
    }
    FastScroller(list, { marks.marks.at(it) })
}

/**
 * A show you're watching, as a row (0.80): poster, title, where you are ("S2 · E3"), and when you last moved it on,
 * quiet on the right ("Today", "3d"). Tap for the progress page.
 */
@Composable
private fun WatchingRow(t: Title, w: Watch, since: String, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier) {
    val nav = LocalNav.current
    Pill(onClick = { nav.open(Route.Progress(w.id)) }, modifier = modifier, shape = shape, padding = PaddingValues(start = CONTENT_INSET, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
        Poster(t, 52.dp, corner = 12.dp, showName = false)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(Shows.progress(w).label, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        Text(since, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
    }
}

/** A show you're watching, as a poster tile (0.80): "S2 · E3" as a small badge inside the poster, when under the title. */
@Composable
private fun WatchingTile(t: Title, w: Watch, since: String, modifier: Modifier) {
    val nav = LocalNav.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).focusProperties { canFocus = false }.clickable { nav.open(Route.Progress(w.id)) }) {
        CellPoster(t, corner = 12.dp, badge = { Badge(Shows.progress(w).label) })
        Spacer(Modifier.height(6.dp))
        Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(since, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

/** What the Watchlist shows: the segment's list, what passes the search, and whether the watchlist has anything. */
internal data class WatchlistShown(val all: List<Title>, val shown: List<Title>, val any: Boolean = all.isNotEmpty())

/** The Watchlist's search. Filters moved to Explore in 0.25; ones saved by older versions are never applied. */
@Composable
internal fun rememberWatchlistSearch(segment: Kind = WatchlistPrefs.segment): WatchlistShown {
    val whole = Store.watchlist()
    val all = remember(whole, segment) { whole.filter { it.kind == segment } }
    val query = WatchlistPrefs.query
    val hay = remember(all) { all.associate { it.id to haystack(titleText(it)) } }
    val shown = remember(all, query) {
        val q = Query(query)
        if (q.blank) all else all.filter { q.hits(hay[it.id].orEmpty()) }
    }
    return WatchlistShown(all, shown, whole.isNotEmpty())
}

/** The Watchlist's sort and view (one pair for Films and Shows, 0.91), in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.WatchlistOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    val cur = WatchlistPrefs.sort
    // The arrow turns rather than the label changing (0.93.1: "Recently added ↓" / "Oldest added ↑" jumped in width).
    val turn by androidx.compose.animation.core.animateFloatAsState(if (cur == ListSort.ADDED_OLD) 180f else 0f, label = "added")
    OptionsPanel(
        listOf(ListSort.ADDED_NEW.label, ListSort.IMDB.label),
        listSortPill(cur),
        { WatchlistPrefs.set(ctx, sort = nextListSort(WatchlistPrefs.sort, it)) },
        ListView.entries.map { it.icon to it.label }, WatchlistPrefs.view.ordinal, { WatchlistPrefs.set(ctx, view = ListView.entries[it]) },
        sortTrailing = { i ->
            if (i == 0) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.ArrowDownward,
                    if (cur == ListSort.ADDED_OLD) "Oldest first" else "Newest first",
                    Modifier.size(16.dp).graphicsLayer { rotationZ = turn },
                )
            }
        },
    )
}

/** Pin or unpin, with a toast and Undo (0.93.1: in the Gallery or by IMDb the title doesn't visibly move). */
internal fun togglePin(nav: Nav, t: Title) {
    val pin = t.pinnedAt == null
    Store.setPinned(t.id, pin)
    nav.undo(if (pin) "Pinned to the top" else "Unpinned") { Store.restoreWatchlist(t) }
}

/** Off the watchlist, with Undo (0.93.1): Undo puts it back where it was, pin and date added included. */
internal fun removeFromWatchlist(nav: Nav, t: Title) {
    Store.setWatchlist(t.id, false)
    nav.undo("Removed from your watchlist") { Store.restoreWatchlist(t) }
}

/**
 * The Watchlist Gallery's lifted card, bottom tier (0.93.4): IMDb's score (when known), then Pin and Remove, the
 * list's long-press menu.
 */
@Composable
private fun ColumnScope.WatchlistPeekBottom(t: Title, close: () -> Unit) {
    val nav = LocalNav.current
    Critics.imdb(t)?.let { r -> PeekYours(lead = { ImdbMark(Scores.text(r)) }, line = "IMDb", sub = null) }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.FilledTonalButton(
            onClick = { close(); togglePin(nav, t) },
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.height(36.dp),
        ) {
            Icon(Icons.Rounded.PushPin, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (t.pinnedAt != null) "Unpin" else "Pin")
        }
        androidx.compose.material3.TextButton(onClick = { close(); removeFromWatchlist(nav, t) }, modifier = Modifier.height(36.dp)) { Text("Remove") }
    }
}

/** IMDb's score as a quiet neutral pill (coral is only for your own scores). */
@Composable
private fun ImdbMark(text: String) {
    androidx.compose.material3.Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** A tile or row with a long-press menu: pin to the top (or unpin), or take it off the watchlist. */
@Composable
private fun WatchlistItem(t: Title, view: ListView, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val onClick = { nav.open(Route.TitlePage(t.id, from = "w:" + t.id)) }
    val onLong = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
    Box(modifier) {
        when (view) {
            ListView.LIST -> TitleRow(t, shape, onClick, onLong)
            ListView.LARGE -> PosterTile(t, view, onClick, onLong)
            ListView.GALLERY -> GalleryTile(t, Modifier.fillMaxWidth(), shared = "w:" + t.id, peekTop = { PeekAbout(t) }, peekBottom = { close -> WatchlistPeekBottom(t, close) }, onClick = onClick)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val pinned = t.pinnedAt != null
            DropdownMenuItem(
                text = { Text(if (pinned) "Unpin" else "Pin to top") },
                leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                onClick = { menu = false; togglePin(nav, t) },
            )
            DropdownMenuItem(
                text = { Text("Remove from watchlist") },
                leadingIcon = { Icon(Icons.Rounded.BookmarkRemove, null) },
                onClick = { menu = false; removeFromWatchlist(nav, t) },
            )
        }
    }
}

/** A poster tile with its title and the year line under it. The ripple stays inside the rounded shape. */
@Composable
private fun PosterTile(t: Title, view: ListView, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).focusProperties { canFocus = false }.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        CellPoster(t, corner = 12.dp, shared = "w:" + t.id, badge = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true) }) else null)
        Spacer(Modifier.height(6.dp))
        Text(
            t.name,
            style = if (view == ListView.LARGE) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        YearLine(t, Modifier.padding(top = 2.dp, bottom = 4.dp), mark = false)
    }
}

/**
 * A title in the list as its own pill: poster, name, and one quiet line. Films show only their year; shows their
 * run and seasons ("2013 – 2016 · 4 seasons"). Director, runtime and when you added it live on the title page.
 */
@Composable
private fun TitleRow(t: Title, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit, onLongClick: () -> Unit) {
    PosterRow(
        t, shape, onClick, onLongClick = onLongClick,
        shared = "w:" + t.id,
        title = t.name,
        line = { YearLine(t, extra = if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else null, mark = false, style = rowSub()) },
        trailing = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true) }) else null,
    )
}

