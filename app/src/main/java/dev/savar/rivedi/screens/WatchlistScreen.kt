@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.foundation.border
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.ColumnScope
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * How the watchlist is ordered (0.93, the owner's call: two sorts). **Recently added** (the default; tapping it again
 * flips to oldest first, ADDED_OLD) and **IMDb rating** (in the Diary's bands by IMDb's score, titles without one
 * last). A–Z, First added, Shortest, Metascore and Tomatoes went in 0.41; release year in 0.91. Names are saved in
 * prefs: never rename one; a removed one (YEAR_NEW, YEAR_OLD) reads as Recently added.
 */
/** [short] is what the search bar's capsule says. */
enum class ListSort(val label: String, val short: String) {
    // 0.94.30, the owner: three plain rows that say what they do. 0.93.1–0.94.29 had one "Added" row whose arrow
    // flipped on a second tap, which read as a puzzle.
    ADDED_NEW("Newest added", "Newest added"),
    ADDED_OLD("Oldest added", "Oldest added"),
    /** IMDb only; titles without a rating go last. */
    IMDB("IMDb rating", "IMDb rating"),
}


/**
 * How the watchlist is laid out (two views): a row with a small poster (List), or the Gallery, every poster in one
 * grid (0.93; 0.93.5: it replaced Posters, the owner's call; the default since 0.95.9, the owner's ask; List was
 * until then). Names are saved: never rename one; a saved LARGE (Posters) reads as Gallery, COMPACT or GRID as List.
 */
enum class ListView(val label: String, val icon: ImageVector) {
    LIST("List", Icons.AutoMirrored.Rounded.ViewList),
    GALLERY("Gallery", Icons.Rounded.GridOn),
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
    var view by mutableStateOf(ListView.GALLERY)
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
        // The Gallery by default (0.95.9, the owner's ask; a row with a poster until then). "layout" since 0.23. A view
        // saved before 0.95.9 is moved to the Gallery once (`gallery_default`), so the new default shows; choosing
        // List after that is kept.
        val moved = p.getBoolean("gallery_default", false)
        val saved = p.getString("layout", null).let { if (it == "LARGE" || !moved) "GALLERY" else it }
        view = ListView.entries.firstOrNull { it.name == saved } ?: ListView.GALLERY
        if (!moved) p.edit().putBoolean("gallery_default", true).putString("layout", view.name).apply()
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

internal fun titleText(t: Title): List<String> = listOf(t.name, t.credit) + t.genres + listOfNotNull(t.year?.toString())

/**
 * The watchlist in headed sections: months added, or the IMDb bands. Pinned titles come first (most recently pinned
 * on top) when sorted by when added, newest or oldest first (0.93; oldest first too since 0.94.28, the owner's ask);
 * by IMDb they sit in their place like any other title.
 */
/** The pinned group's label: its scrollbar mark; the group itself shows no heading (0.94.32). */
internal const val PINNED = "Pinned"

internal fun sections(all: List<Title>, sort: ListSort, today: LocalDate = LocalDate.now()): List<Pair<String?, List<Title>>> {
    if (sort == ListSort.IMDB) return grouped(all, sort, today)
    val pinned = all.filter { it.pinnedAt != null }.sortedByDescending { it.pinnedAt }
    val rest = grouped(all.filter { it.pinnedAt == null }, sort, today)
    if (pinned.isEmpty()) return rest
    // An unheaded rest would read as part of the pinned group.
    return listOf(PINNED to pinned) + rest.map { (h, list) -> (h ?: "Everything else") to list }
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
        ListSort.IMDB -> { t -> Band.of(Critics.imdb(t)?.let { (it * 10).roundToInt() }).let {
            // IMDb's score, not yours: "Not for me" would be wrong here (0.94.15).
            when (it) { Band.NONE -> "No IMDb rating"; Band.LOW -> "Below 7"; else -> it.label }
        } }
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
    // Each tab's count: shows count what you're watching too. While searching, the matching titles (0.94.9).
    val counts = remember(watchlist, shelf, query) {
        val q = Query(query)
        fun hit(t: Title) = q.blank || q.hits(haystack(titleText(t)))
        val watchingTitles = shelf.mapNotNull { Store.title(it.titleId) }
        val watchingIds = shelf.map { it.titleId }.toSet()
        mapOf(
            Kind.MOVIE to watchlist.count { it.kind == Kind.MOVIE && hit(it) },
            Kind.TV to watchlist.count { it.kind == Kind.TV && it.id !in watchingIds && hit(it) } + watchingTitles.count { hit(it) },
        )
    }
    // Each tab keeps its own scroll position (and its list manners) while you swipe between them, and across tabs.
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // The pages' lists, for the search bar's "at the top" (the page on screen).
    val lists = remember { androidx.compose.runtime.mutableStateMapOf<Kind, androidx.compose.foundation.lazy.LazyListState>() }
    // Their scrollbar labels (0.94.28: one scrollbar over the pager reads the page in view's).
    val marksOf = remember { HashMap<Kind, MarksRef>() }
    val searching = query.isNotBlank()
    // Films | Shows as pinned tabs over a pager (0.94.9, the owner's spec, Instagram's profile grid): swipe or tap.
    val kinds = remember { listOf(Kind.MOVIE, Kind.TV) }
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = kinds.indexOf(segment).coerceAtLeast(0)) { kinds.size }
    // The settled page is the remembered tab (same pref as the 0.80 segment, so saved state still loads).
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i -> if (WatchlistPrefs.segment != kinds[i]) WatchlistPrefs.choose(ctx, kinds[i]) }
    }
    // The search bar moves with the list and the button folds to its icon while it's gone, as in Gmail (0.73). One
    // connection for both pages, so either one drives the same header.
    val fab = rememberQuickBarState()
    // 0.94.14: when a swipe or tap to the other list starts with the header slid away, the other page, if it's nearer
    // its top than the header's hidden height, scrolls just enough to line up under the top bar. No empty band during
    // the swipe and no header dropping back in when it settles. A page too short to scroll that far still brings it
    // back.
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { moving ->
            if (!moving) return@collect
            val hidden = (-fab.offset).roundToInt()
            if (hidden <= 0) return@collect
            kinds.forEachIndexed { i, k ->
                if (i == pager.currentPage) return@forEachIndexed
                val l = lists[k] ?: return@forEachIndexed
                if (l.firstVisibleItemIndex == 0 && l.firstVisibleItemScrollOffset < hidden) l.scrollToItem(0, hidden)
            }
        }
    }
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        val nav = LocalNav.current
        // Tonight opens as its own page (0.42: the List | Tonight switch is gone); back returns here.
        Page("Watchlist", serif = true, collapsedTitle = if (any) kindName(kinds[pager.currentPage]) else null, actions = {
            if (any) {
                // 0.94.25 (the owner liked 0.94.24's leanness but found bare text flat): a hairline capsule, no fill, and
                // a small coral clapperboard (0.94.29; 0.94.25's moon read as sleep, 0.94.27's ticket as a wedge), the one touch of the accent, so it reads as a way in rather than a label.
                androidx.compose.material3.Surface(
                    onClick = { ExplorePrefs.opened(kinds[pager.currentPage]); nav.open(Route.Tonight) },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.padding(end = 4.dp).height(32.dp),
                ) {
                    Row(Modifier.padding(start = 10.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Movie, null, Modifier.size(15.dp), tint = Accent.fill)
                        Spacer(Modifier.width(6.dp))
                        Text("Tonight", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            TabMenu(onPast, onSelect = if (any) ({ Select.start(SELECT_WATCHLIST) }) else null)
        }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad).clipToBounds()) {
                if (!any) {
                    holder.SaveableStateProvider(Kind.MOVIE.name) { WatchlistList(Kind.MOVIE, any, shelf, onAdd, lists, marksOf) }
                } else {
                    androidx.compose.foundation.pager.HorizontalPager(
                        pager,
                        Modifier.fillMaxSize(),
                        // Both pages stay composed, so each keeps its place and the swipe never waits on a layout.
                        beyondViewportPageCount = 1,
                        key = { kinds[it].name },
                    ) { i ->
                        holder.SaveableStateProvider(kinds[i].name) { WatchlistList(kinds[i], any, shelf, onAdd, lists, marksOf) }
                    }
                    val atTop by remember { derivedStateOf { lists[kinds[pager.currentPage]]?.canScrollBackward != true } }
                    val scope = rememberCoroutineScope()
                    // One scrollbar for the page in view, over the pager (0.94.28): drawn inside a page it never showed.
                    val shownKind = kinds[pager.currentPage]
                    lists[shownKind]?.let { l ->
                        androidx.compose.runtime.key(shownKind) {
                            FastScroller(l, { marksOf[shownKind]?.marks?.at(it) }, clearTop = WatchlistTop)
                        }
                    }
                    // The search bar alone rides over the pages, moving with the list 1:1 (0.73), as in the Diary.
                    // 0.95.17, the owner's idea: Films | Shows is one light pill under the search field, in the bar, so
                    // both pages share it. It comes back with the bar on a scroll up and never sits at a page's own
                    // height (0.94.19–0.95.16 drew a line per page, which slid in at another offset mid-swipe).
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        Column {
                            SearchField(
                                WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search watchlist",
                                options = { close -> WatchlistOptions(close) },
                                optionsLabel = WatchlistPrefs.sort.short,
                            )
                            Spacer(Modifier.height(KIND_PILL_GAP))
                            KindPill(pager, kinds, counts) { j -> scope.launch { pager.animateScrollToPage(j) } }
                        }
                    }
                }
            }
        }
        val selecting = Select.on(SELECT_WATCHLIST)
        if (any && !selecting) {
            FoldingFab(
                expanded = fab.fabExpanded,
                icon = Icons.Rounded.Add,
                text = "Add",
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
        WatchlistSelection(selecting)
    }
}

internal const val SELECT_WATCHLIST = "watchlist"

/**
 * Selecting in the Watchlist (0.94.37): for watchlist titles Pin (Unpin when they're all pinned), Log (watched, date
 * unknown, as Add past watches does) and Remove (into the bin, 0.94.39), and for shows you're watching Stop. Each has
 * Undo, as one at a time does. (0.94.39, the owner: no All.)
 */
@Composable
private fun BoxScope.WatchlistSelection(selecting: Boolean) {
    val nav = LocalNav.current
    androidx.activity.compose.BackHandler(enabled = selecting) { Select.end() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (Select.on(SELECT_WATCHLIST)) Select.end() } }
    val keys = if (selecting) Select.keys.toList() else emptyList()
    val titles = keys.filter { it.startsWith("t:") }.mapNotNull { Store.title(it.removePrefix("t:"))?.takeIf { t -> t.onWatchlist } }
    val watches = keys.filter { it.startsWith("s:") }.mapNotNull { Store.watch(it.removePrefix("s:")) }
    fun plural(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"
    val actions = buildList {
        if (titles.isNotEmpty()) {
            val unpin = titles.all { it.pinnedAt != null }
            add(SelectAction(if (unpin) "Unpin" else "Pin", Icons.Rounded.PushPin) {
                val before = titles.toList()
                before.forEach { Store.setPinned(it.id, !unpin) }
                Select.end()
                nav.undo((if (unpin) "Unpinned " else "Pinned ") + plural(before.size, "title")) { before.forEach { Store.restoreWatchlist(it) } }
            })
            add(SelectAction("Log", Icons.Rounded.Edit) {
                val before = titles.toList()
                // Watched, date unknown (a show: the whole thing), as Add past watches marks them; logging takes them off the watchlist.
                val made = before.map { t -> Watch(titleId = t.id, day = 0, precision = Precision.UNKNOWN, whole = t.kind == Kind.TV).also { Store.saveWatch(it) }.id }
                Select.end()
                nav.undo("Logged " + plural(before.size, "title") + " as watched") {
                    made.forEach { Store.deleteWatch(it) }
                    before.forEach { Store.restoreWatchlist(it) }
                }
            })
            add(SelectAction("Remove", Icons.Rounded.BookmarkRemove, destructive = true) {
                val before = titles.toList()
                Store.unlist(before.map { it.id })
                Select.end()
                nav.undo("Removed " + plural(before.size, "title") + " from your watchlist") { before.forEach { Store.restoreWatchlist(it) } }
            })
        }
        if (watches.isNotEmpty()) {
            add(SelectAction("Stop", Icons.Rounded.Close, destructive = true) {
                val before = watches.toList()
                val now = System.currentTimeMillis()
                before.forEach { Store.saveWatch(it.copy(stoppedAt = now)) }
                Select.end()
                nav.undo("Stopped watching " + plural(before.size, "show")) { before.forEach { Store.saveWatch(it.copy(stoppedAt = null)) } }
            })
        }
    }
    SelectionBar(selecting, titles.size + watches.size, actions, onClose = { Select.end() })
}


/** A 28 dp row for a quiet two-word switch ([QuietSwitch], Rewind's "2026   All time"). */
internal val SWITCH_HEIGHT = 28.dp

/**
 * The Films | Shows pill (0.95.17) under the search field, inside the quick-return bar: [KIND_PILL_GAP] under the
 * field, [KIND_PILL_HEIGHT] tall. The pages pad their tops by [WatchlistTop], so the first heading's text (12 dp top)
 * or the Gallery ([GALLERY_TOP]) starts 16 dp under the pill.
 */
internal val KIND_PILL_HEIGHT = 32.dp
internal val KIND_PILL_GAP = 8.dp

/** What the pages pad their tops by: the bar (search field + pill), less the bar's own 8 dp bottom margin, + 4. */
internal val WatchlistTop = QuickBarSpace + KIND_PILL_HEIGHT + 4.dp

/**
 * How the Films | Shows switch looks (1.0.3, the owner: the grey highlight "looks too similar to the search bar"). The
 * search field is a filled grey capsule, so the switch in use has no filled grey shape at all: [OUTLINED_CHIP], the
 * active half in a hairline capsule that slides, each half led by a film or a TV mark. The other two were drawn for the
 * owner to compare (Screenshots.watchlistSwitch*) and aren't used in the app; switching is one line here.
 */
internal enum class KindLook {
    /** One hairline outline round both halves, a faint cream fill sliding under the active one. */
    OUTLINED,
    /** No outline round the switch: the active half alone sits in a hairline capsule that slides. */
    OUTLINED_CHIP,
    /** The app's selected-segment look ([Accent.selected]): the active half filled cream, ink on it. */
    CREAM_CHIP,
    /** 1.0.4 drafts, lighter (the owner: 1.0.3's capsule with marks was "too heavy"). Words only, a slimmer, fainter capsule. */
    SLIM_CHIP,
    /** Words only, a small cream dot sliding before the active word. */
    DOT,
    /** Words only, no mark: the active word lit, the other dim. */
    PLAIN,
    /** Second round (the owner: "think more"). The words in the title's serif, like the big "Watchlist". */
    SERIF,
    /** Words only, a short hairline between them, like "Films 36 | Shows 9". */
    DIVIDER,
    /** The active word a size up, the other small and dim, as a library's section headings. */
    SIZE,
    /** No edge at all: a soft cream glow behind the active word. */
    GLOW,
}

/** The look in use. Tests switch it to draw the others. */
internal var kindLook = KindLook.OUTLINED_CHIP

/** The faint cream fill under the active half in [KindLook.OUTLINED]. */
internal const val KIND_FILL_ALPHA = 0.10f

/**
 * How far the active word sits from full `onSurface` toward `onSurfaceVariant` (0.95.32, the owner: at full cream it
 * outshone the search field, so the small switch broke the hierarchy). The other word stays at `onSurfaceVariant`.
 */
internal const val KIND_WORD_DIM = 0.35f

/** The Gallery's room under the header (12 dp, so the posters start 16 dp under the pill, as the headings do). */
internal val GALLERY_TOP = 12.dp

/** "Films" or "Shows": the pill's words, and the collapsed top bar's title. */
internal fun kindName(k: Kind) = if (k == Kind.TV) "Shows" else "Films"

/**
 * Films | Shows (1.0.3, the owner: the 0.95.17–0.95.32 grey highlight looked too much like the search bar above it):
 * a two-way switch, hugging its words, left-aligned under the search field, with no fill: the active half sits in a
 * hairline capsule (muted at 45 %, [KindLook.OUTLINED_CHIP]), each half led by a film or a TV mark, so it reads as
 * "which kind" and never as a second field. The capsule follows the pager pixel for pixel
 * (`currentPage + currentPageOffsetFraction`), so a swipe visibly moves it, and the words cross-fade a dimmed cream
 * ([KIND_WORD_DIM]) / muted with it. Both halves are the same width. No coral (that stays on the tab bar), no ripple
 * (the capsule is the feedback), never focusable. Tap a word or swipe the pages.
 */
@Composable
private fun KindPill(
    pager: androidx.compose.foundation.pager.PagerState,
    kinds: List<Kind>,
    counts: Map<Kind, Int>,
    onTap: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val look = kindLook
    val cream = look == KindLook.CREAM_CHIP
    val line = scheme.outlineVariant
    val chipLine = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val fill = if (cream) Accent.selected else scheme.onSurface.copy(alpha = KIND_FILL_ALPHA)
    val onWord = if (cream) Accent.onSelected
    else androidx.compose.ui.graphics.lerp(scheme.onSurface, scheme.onSurfaceVariant, KIND_WORD_DIM)
    val inset = if (look == KindLook.OUTLINED) 3.dp else 0.dp
    val marks = look == KindLook.OUTLINED || look == KindLook.OUTLINED_CHIP || look == KindLook.CREAM_CHIP
    val dot = scheme.onSurface.copy(alpha = 0.8f)
    Row(
        Modifier.height(KIND_PILL_HEIGHT)
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .then(
                if (look == KindLook.OUTLINED) Modifier.border(1.dp, line, androidx.compose.foundation.shape.CircleShape)
                else Modifier,
            )
            .padding(inset)
            .drawBehind {
                // One segment's width; the active half's mark slides by it as the pages move.
                val seg = size.width / kinds.size
                val f = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (kinds.size - 1).toFloat())
                if (look == KindLook.SLIM_CHIP) {
                    val w = 1.dp.toPx()
                    val v = 4.dp.toPx()
                    drawRoundRect(
                        line,
                        topLeft = androidx.compose.ui.geometry.Offset(seg * f + w / 2f, v),
                        size = androidx.compose.ui.geometry.Size(seg - w, size.height - 2 * v),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - 2 * v) / 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(w),
                    )
                } else if (look == KindLook.DOT) {
                    drawCircle(dot, radius = 2.5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(seg * f + 6.dp.toPx(), size.height / 2f))
                } else if (look == KindLook.DIVIDER) {
                    val h = 12.dp.toPx()
                    drawLine(line.copy(alpha = 1f), androidx.compose.ui.geometry.Offset(seg, (size.height - h) / 2f), androidx.compose.ui.geometry.Offset(seg, (size.height + h) / 2f), strokeWidth = 1.dp.toPx())
                } else if (look == KindLook.GLOW) {
                    // An oval of light inside the switch's own height, so it never washes over the search field.
                    val c = androidx.compose.ui.geometry.Offset(seg * f + seg / 2f, size.height / 2f)
                    drawOval(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            0f to scheme.onSurface.copy(alpha = 0.16f),
                            1f to androidx.compose.ui.graphics.Color.Transparent,
                            center = c, radius = seg * 0.55f,
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(seg * f, 0f),
                        size = androidx.compose.ui.geometry.Size(seg, size.height),
                    )
                } else if (look == KindLook.SERIF || look == KindLook.SIZE) {
                    // No mark: the type says which.
                } else if (look == KindLook.PLAIN) {
                    // No mark: the words alone say which.
                } else if (look == KindLook.OUTLINED_CHIP) {
                    val w = 1.dp.toPx()
                    drawRoundRect(
                        chipLine,
                        topLeft = androidx.compose.ui.geometry.Offset(seg * f + w / 2f, w / 2f),
                        size = androidx.compose.ui.geometry.Size(seg - w, size.height - w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(w),
                    )
                } else {
                    drawRoundRect(
                        fill,
                        topLeft = androidx.compose.ui.geometry.Offset(seg * f, 0f),
                        size = androidx.compose.ui.geometry.Size(seg, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        kinds.forEachIndexed { i, k ->
            // How far this word is from the swipe: 0 = active, 1 = the other one.
            val away = { kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - i).coerceIn(0f, 1f) }
            val isOn by remember { derivedStateOf { pager.currentPage == i } }
            val off = if (marks) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.7f)
            val ink = androidx.compose.ui.graphics.lerp(onWord, off, away())
            Row(
                Modifier.weight(1f).fillMaxHeight().focusProperties { canFocus = false }
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Tab,
                        onClickLabel = kindName(k),
                    ) { onTap(i) }
                    .semantics { selected = isOn }
                    .padding(
                        start = when (look) {
                            KindLook.DOT -> 14.dp
                            KindLook.PLAIN, KindLook.SERIF, KindLook.SIZE -> if (i == 0) 2.dp else 10.dp
                            KindLook.DIVIDER -> if (i == 0) 2.dp else 14.dp
                            else -> 12.dp
                        },
                        end = when (look) {
                            KindLook.PLAIN, KindLook.DOT, KindLook.SERIF -> 8.dp
                            KindLook.SIZE -> 16.dp
                            KindLook.DIVIDER -> 14.dp
                            KindLook.SLIM_CHIP, KindLook.GLOW -> 12.dp
                            else -> 14.dp
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                if (marks) {
                    Icon(
                        if (k == Kind.TV) Icons.Rounded.Tv else Icons.Rounded.LocalMovies,
                        null,
                        tint = ink,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                val wordStyle = if (look == KindLook.SERIF) SubtextStyle.copy(fontFamily = QuoteFont, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal)
                else SubtextStyle
                Text(
                    kindName(k), style = wordStyle, color = ink, maxLines = 1,
                    modifier = if (look == KindLook.SIZE) Modifier.graphicsLayer {
                        val g = 1f + 0.22f * (1f - away())
                        scaleX = g; scaleY = g
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    } else Modifier,
                )
                if (look == KindLook.SIZE) Spacer(Modifier.width(12.dp * (1f - away())))
                Spacer(Modifier.width(6.dp))
                Text(
                    (counts[k] ?: 0).toString(),
                    style = SubtextCountStyle,
                    color = if (cream) androidx.compose.ui.graphics.lerp(Accent.onSelected.copy(alpha = 0.7f), scheme.onSurfaceVariant.copy(alpha = 0.55f), away())
                    else scheme.onSurfaceVariant.copy(alpha = 0.75f - 0.2f * away()),
                    maxLines = 1,
                )
            }
        }
    }
}

/** One segment's list: the pill's place, Watching (shows), then the watchlist's groups. */
@Composable
private fun BoxScope.WatchlistList(
    seg: Kind,
    any: Boolean,
    shelf: List<Watch>,
    onAdd: () -> Unit,
    lists: MutableMap<Kind, androidx.compose.foundation.lazy.LazyListState>,
    marksOf: MutableMap<Kind, MarksRef>,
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
        PrefetchPosters(list, ahead, galleryCellWidth())
    }
    androidx.compose.runtime.DisposableEffect(list) {
        lists[seg] = list
        onDispose { if (lists[seg] === list) lists.remove(seg) }
    }
    val marks = remember { MarksRef() }
    androidx.compose.runtime.DisposableEffect(marks) {
        marksOf[seg] = marks
        onDispose { if (marksOf[seg] === marks) marksOf.remove(seg) }
    }
    ListManners(list, "${sort.name}/${view.name}", query) { WatchlistPrefs.query = "" }
    val heading = @Composable { label: String ->
        // List headings at CONTENT_INSET (over the row posters); Posters headings flush with the grid (0.78).
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = CONTENT_INSET, top = 12.dp, bottom = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        // The count at the end is the bottom room when it shows (0.93.2, [EndCount]).
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (!any || searching || (all.isEmpty() && watchingAll.isEmpty())) LIST_END else 0.dp, top = if (!any) 0.dp else WatchlistTop),
    ) {
        val ix = Indexer(this)
        marks.marks = ix.marks
        if (!any) {
            val restore = Drive.restore.shown
            if (restore != null) {
                ix.item("restore") { RestoringJournal(restore) }
                return@LazyColumn
            }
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
            // The wall starts right under the tabs, a hair apart (0.94.9), as a profile grid does.
            ix.item("galleryTop") { Spacer(Modifier.height(GALLERY_TOP)) }
            ix.grid(cells, 3, { "g:" + key(it) }, gap = GALLERY_GAP, mark = { markOf[key(it)]?.ifBlank { null } }) { (t, w), m ->
                if (w != null) {
                    val nav = LocalNav.current
                    val since = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), LocalDate.now())
                    val selected = Select.state(SELECT_WATCHLIST, "s:" + w.id)
                    // Its poster flies to the progress page (0.94.81, the owner: it "just fades into the next screen").
                    GalleryTile(t, m, shared = "p:" + w.id, key = "watching:" + w.id, peek = { watchingPeek(nav, t, w, since) }, selected = selected) {
                        if (selected != null) Select.toggle("s:" + w.id) else nav.open(Route.Progress(w.id, from = "p:" + w.id))
                    }
                } else {
                    WatchlistItem(t, view, m)
                }
            }
            if (!searching) ix.item("end") { if (seg == Kind.TV) EndCount(0, cells.size, GRID_INSET) else EndCount(cells.size, 0, GRID_INSET) }
            return@LazyColumn
        }
        // Groups whose rows say what they are go unheaded (0.94.32, the owner: "Films 36" over "Pinned" read as two
        // lines of text stacked; the Diary has its card between). Watching rows carry "S2 · E3" and when you moved on,
        // pinned rows their coral pin, so they sit right under Films / Shows like the Diary's card: 16 dp under the
        // pill (it ends 4 dp above the list's padded top, so 12 here), 16 dp between two such groups. Their
        // scrollbar marks stay. Month and IMDb headings stay: they're what those sorts tell you.
        var lead = true
        fun gap(key: String, mark: String?) {
            val h = if (lead) 12.dp else 16.dp
            lead = false
            ix.header(key, mark) { Spacer(Modifier.height(h)) }
        }
        if (watching.isNotEmpty()) {
            gap("h:watching", "Watching")
            val today = LocalDate.now()
            fun since(w: Watch) = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), today)
            watching.forEachIndexed { i, (w, t) ->
                ix.item("watching:" + w.id) {
                    WatchingRow(t, w, since(w), groupShape(i, watching.size), Modifier.padding(bottom = if (i == watching.lastIndex) 0.dp else ListGap))
                }
            }
        }
        groups.forEach { (label, titles) ->
            when (label) {
                PINNED, null -> gap("h:$label", label)
                else -> { lead = false; ix.header("h:$label", label) { heading(label) } }
            }
            // Rows sit in one Material list group (big corners at its ends, small between, 2 dp apart).
            titles.forEachIndexed { i, t ->
                ix.item(t.id) {
                    WatchlistItem(t, view, Modifier.padding(bottom = if (i == titles.lastIndex) 0.dp else ListGap), groupShape(i, titles.size))
                }
            }
        }
        if (!searching) ix.item("end") {
            val n = shown.size + watching.size
            EndCount(if (seg == Kind.MOVIE) n else 0, if (seg == Kind.TV) n else 0, if (view == ListView.LIST) CONTENT_INSET else GRID_INSET)
        }
    }
}

/**
 * A show you're watching, as a row (0.80): poster, title, where you are ("S2 · E3"), and when you last moved it on,
 * quiet on the right ("Today", "3d"). Tap for the progress page.
 */
@Composable
private fun WatchingRow(t: Title, w: Watch, since: String, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier) {
    val nav = LocalNav.current
    val haptics = LocalHapticFeedback.current
    val anchor = rememberLiftAnchor()
    val key = "watching:" + w.id
    val lifted = nav.isLifted(key)
    // Its poster flies to the progress page, as a watchlist row's does to its title page (0.94.81, the owner).
    val shared = "p:" + w.id
    val open = { nav.open(Route.Progress(w.id, from = shared)) }
    val corners = rememberCorners(shape)
    // 0.94.37: while selecting, a tap ticks the row; long-press still lifts it.
    val selected = Select.state(SELECT_WATCHLIST, "s:" + w.id)
    val tap = if (selected != null) ({ Select.toggle("s:" + w.id) }) else open
    Box(modifier) {
        // 0.94.31: the Diary's action pill, as on every List row.
        WatchingRowContent(t, w, since, shape, if (lifted) null else shared, Modifier.liftAnchor(anchor, lifted).liftDrag(nav, key, anchor), tap, selected = selected, onLongClick = {
            nav.lift(haptics, PeekSpec(key, shared, t, anchor.rect, LiftShape(corners, ROW_LIFT_CORNERS), 1.03f, watchingPeek(nav, t, w, since), open, PeekAnchor.PILL) { sh, o ->
                LiftedRow(t) { color, tint -> WatchingRowContent(t, w, since, androidx.compose.ui.graphics.RectangleShape, sh, Modifier, o, null, color, tint) }
            })
        })
    }
}

@Composable
private fun WatchingRowContent(t: Title, w: Watch, since: String, shape: androidx.compose.ui.graphics.Shape, shared: String?, modifier: Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)?, color: androidx.compose.ui.graphics.Color? = null, tint: androidx.compose.ui.graphics.Color? = null, selected: Boolean? = null) {
    // Out from under the search bar before it flies, as every poster row (0.94.78, [Reveal]); not while selecting.
    val reveal = rememberReveal()
    val tap = if (shared != null && selected == null) ({ reveal.revealThen(onClick) }) else onClick
    Pill(onClick = tap, modifier = modifier.reveal(reveal), shape = shape, onLongClick = onLongClick, color = color ?: selectedRow(selected), tint = tint, padding = PaddingValues(start = CONTENT_INSET, end = 20.dp, top = ROW_PAD, bottom = ROW_PAD)) {
        RowPoster(t, shared, selected)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(Shows.progress(w).label, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        Text(since, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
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
    OptionsPanel(
        ListSort.entries.map { it.label },
        WatchlistPrefs.sort.ordinal,
        // 0.94.7, the owner: a choice closes the menu.
        { WatchlistPrefs.set(ctx, sort = ListSort.entries[it]); close() },
        ListView.entries.map { it.icon to it.label }, WatchlistPrefs.view.ordinal, { WatchlistPrefs.set(ctx, view = ListView.entries[it]); close() },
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
    // Into the bin (0.94.39): restorable from Settings → Bin for 30 days, where it was.
    Store.unlist(listOf(t.id))
    nav.undo("Removed from your watchlist") { Store.restoreWatchlist(t) }
}

/**
 * The Watchlist's long-press window (0.93.11): the name, year · director · runtime, "IMDb 7.7" when known, then
 * Pin (Unpin) · Log (the main action) · Remove.
 */
private fun watchlistPeek(nav: Nav, t: Title): PeekContent = PeekContent(
    name = t.name,
    meta = peekMeta(t),
    yours = Critics.imdb(t)?.let { r -> val y: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = { PeekImdb(Scores.text(r)) }; y },
    rowLine = peekRowLine(t, Critics.imdb(t)?.let { Scores.text(it) }),
    actions = listOf(
        PeekAction(if (t.pinnedAt != null) "Unpin" else "Pin", Icons.Rounded.PushPin) { togglePin(nav, t) },
        PeekAction("Log", Icons.Rounded.Edit, PeekStyle.PRIMARY) { nav.open(Route.Log(t.id)) },
        PeekAction("Remove", Icons.Rounded.BookmarkRemove, PeekStyle.DESTRUCTIVE, collapses = true) { removeFromWatchlist(nav, t) },
    ),
)

/**
 * A show you're watching (0.93.11): where you are and when you last moved on, then +1 episode · Log (finish it) ·
 * Remove (stop watching, with Undo; nothing is lost).
 */
private fun watchingPeek(nav: Nav, t: Title, w: Watch, since: String): PeekContent = PeekContent(
    name = t.name,
    meta = peekMeta(t),
    yours = {
        Text("At " + Shows.progress(w).label, style = MaterialTheme.typography.bodyMedium)
        PeekMuted(" · moved on " + since.lowercase().let { if (it == "today" || it == "yesterday") it else "$it ago" })
    },
    rowLine = peekRowLine(t),
    actions = listOf(
        PeekAction("+1 episode", Icons.Rounded.Add) {
            val before = w
            val now = Shows.plusOne(t, w)
            nav.undo("At ${now.label}") { Store.saveWatch(before) }
        },
        PeekAction("Log", Icons.Rounded.Edit, PeekStyle.PRIMARY) { nav.open(Route.Log(t.id, w.id, finish = true)) },
        PeekAction("Remove", Icons.Rounded.Close, PeekStyle.DESTRUCTIVE, collapses = true) {
            Store.saveWatch(w.copy(stoppedAt = System.currentTimeMillis()))
            nav.undo("Stopped watching ${t.name}") { Store.saveWatch(w.copy(stoppedAt = null)) }
        },
    ),
)

/** A watchlist title as a tile or row; long-press lifts it and opens the window (0.93.11; it was a menu). */
@Composable
private fun WatchlistItem(t: Title, view: ListView, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)) {
    val nav = LocalNav.current
    val haptics = LocalHapticFeedback.current
    val onClick = { nav.open(Route.TitlePage(t.id, from = "w:" + t.id)) }
    // 0.94.37: while selecting, a tap ticks it; long-press still lifts it (and a tap on the lifted copy opens its page).
    val selected = Select.state(SELECT_WATCHLIST, "t:" + t.id)
    val tap = if (selected != null) ({ Select.toggle("t:" + t.id) }) else onClick
    Box(modifier) {
        when (view) {
            ListView.LIST -> {
                val anchor = rememberLiftAnchor()
                val key = "w:" + t.id
                val lifted = nav.isLifted(key)
                val corners = rememberCorners(shape)
                // 0.94.31, the owner: the Diary's action pill (lighter row lit by the poster, Pin · Log · Remove over it).
                TitleRow(t, shape, if (lifted) null else key, tap, Modifier.liftAnchor(anchor, lifted).liftDrag(nav, key, anchor), selected = selected, onLongClick = {
                    nav.lift(haptics, PeekSpec(key, key, t, anchor.rect, LiftShape(corners, ROW_LIFT_CORNERS), 1.03f, watchlistPeek(nav, t), onClick, PeekAnchor.PILL) { sh, open ->
                        LiftedRow(t) { color, tint -> TitleRow(t, androidx.compose.ui.graphics.RectangleShape, sh, open, Modifier, null, color, tint) }
                    })
                })
            }
            ListView.GALLERY -> GalleryTile(t, Modifier.fillMaxWidth(), shared = "w:" + t.id, peek = { watchlistPeek(nav, t) }, selected = selected, onClick = tap)
        }
    }
}

/**
 * A title in the list as its own pill: poster, name, and one quiet line. Films show only their year; shows their
 * run and seasons ("2013 – 2016 · 4 seasons"). Director, runtime and when you added it live on the title page.
 */
@Composable
private fun TitleRow(t: Title, shape: androidx.compose.ui.graphics.Shape, shared: String?, onClick: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)?, color: androidx.compose.ui.graphics.Color? = null, tint: androidx.compose.ui.graphics.Color? = null, selected: Boolean? = null) {
    PosterRow(
        t, shape, onClick, onLongClick = onLongClick,
        selected = selected,
        shared = shared,
        modifier = modifier,
        color = color,
        tint = tint,
        title = t.name,
        line = { YearLine(t, extra = if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else null, mark = false, style = rowSub()) },
        trailing = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true) }) else null,
    )
}

