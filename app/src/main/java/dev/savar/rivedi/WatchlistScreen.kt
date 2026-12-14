@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Close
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
 * How the watchlist is laid out (two views): a row with a small poster (List, the default: you haven't seen these, so
 * the poster helps you recall them), or the Gallery, every poster in one grid (0.93; 0.93.5: it replaced Posters, the
 * owner's call). Names are saved: never rename one; a saved LARGE (Posters) reads as Gallery, COMPACT or GRID as List.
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
        val saved = p.getString("layout", null).let { if (it == "LARGE") "GALLERY" else it }
        view = ListView.entries.firstOrNull { it.name == saved } ?: ListView.LIST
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
        ListSort.IMDB -> { t -> Band.of(Critics.imdb(t)?.let { (it * 10).roundToInt() }).let {
            // IMDb's score, not yours: "Not my type" would be wrong here (0.94.15).
            when (it) { Band.NONE -> "No IMDb rating"; Band.LOW -> "Below 6"; else -> it.label }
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
    // 0.94.14, as Instagram does: when a swipe or tap to the other tab starts with the search bar slid away, the other
    // page, if it's nearer its top than the bar's hidden height, scrolls just enough to sit under the pinned tabs. No
    // empty band during the swipe and no bar dropping back in when it settles. A page too short to scroll that far
    // still brings the bar back, as before.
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
        Page("Watchlist", serif = true, flat = true, actions = {
            if (any) {
                FilledTonalButton(onClick = { ExplorePrefs.opened(); nav.open(Route.Tonight) }, contentPadding = PaddingValues(start = 12.dp, end = 16.dp), modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.Theaters, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tonight")
                }
            }
            TabMenu(onPast)
        }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad).clipToBounds()) {
                if (!any) {
                    holder.SaveableStateProvider(Kind.MOVIE.name) { WatchlistList(Kind.MOVIE, any, shelf, onAdd, lists) }
                } else {
                    androidx.compose.foundation.pager.HorizontalPager(
                        pager,
                        Modifier.fillMaxSize(),
                        // Both pages stay composed, so each keeps its place and the swipe never waits on a layout.
                        beyondViewportPageCount = 1,
                        key = { kinds[it].name },
                    ) { i ->
                        holder.SaveableStateProvider(kinds[i].name) { WatchlistList(kinds[i], any, shelf, onAdd, lists) }
                    }
                    // The search bar rides over the pages, moving with the list 1:1 (0.73); the tabs ride under it and
                    // pin at the top once it has gone (0.94.9): never half under the top bar.
                    val atTop by remember { derivedStateOf { lists[kinds[pager.currentPage]]?.canScrollBackward != true } }
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        SearchField(
                            WatchlistPrefs.query, { WatchlistPrefs.query = it }, "Search watchlist",
                            options = { close -> WatchlistOptions(close) },
                            optionsLabel = WatchlistPrefs.sort.short,
                        )
                    }
                    val scope = rememberCoroutineScope()
                    // Under the bar's 8 dp margin (labels 16 dp below the field), pinned at 0 once the bar has gone.
                    val tabsTop = { (fab.height + fab.offset).coerceAtLeast(0f) }
                    WatchlistTabs(
                        pager, kinds, counts,
                        Modifier.align(Alignment.TopCenter).offset { IntOffset(0, tabsTop().roundToInt()) },
                        // Clear like the page while nothing of the list is under them (0.94.11); the bar's colour as soon as
                        // anything is (0.94.12: mid-list, the search bar coming back pushes them down over the posters).
                        // Over the empty padding the fill matches the page, so the switch never shows.
                        // 0.94.15: every page on screen counts, so a swipe never slides the other page's posters under clear tabs.
                        fill = { density ->
                            val f = pager.currentPageOffsetFraction
                            val on = if (f == 0f) listOf(pager.currentPage) else listOf(pager.currentPage, pager.currentPage + if (f > 0f) 1 else -1)
                            val under = on.any { i ->
                                val l = kinds.getOrNull(i)?.let { lists[it] }
                                when {
                                    l == null -> false
                                    l.firstVisibleItemIndex > 0 -> true
                                    else -> WatchlistTop.value * density - l.firstVisibleItemScrollOffset < tabsTop() + TABS_HEIGHT.value * density - 0.5f
                                }
                            }
                            if (under) 1f else 0f
                        },
                    ) { i -> scope.launch { pager.animateScrollToPage(i) } }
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

/**
 * The Films | Shows tabs row (0.94.9; 0.94.11; 0.94.16: 44 dp, labels 14 sp, counts 12.5 sp): 44 dp, under the search bar's 8 dp margin with the labels 8 dp into it
 * (16 dp below the field), the coral line at its bottom. Clear while the search bar is above it; filled with the
 * bar's colour once it pins under the top bar.
 */
internal val TABS_HEIGHT = 44.dp

/** Room between the tabs' coral line and the first row (0.94.11). */
internal val TABS_GAP = 12.dp

/** What the pages pad their tops by: the search bar's room, then the tabs. */
internal val WatchlistTop = QuickBarSpace + TABS_HEIGHT

/**
 * Films | Shows (0.94.9, the owner's spec): two equal tabs, "Films 71", the label 15 sp Medium (cream when active,
 * muted when not, crossing as you swipe), the count 13.5 sp, dimmer; a 28 × 3 dp coral pill under the active one that
 * follows the pager's swipe continuously; a 6 % white hairline along the bottom, 16 dp in. No pill and no filled
 * segment. Tap a tab to go to it.
 */
@Composable
private fun WatchlistTabs(
    pager: androidx.compose.foundation.pager.PagerState,
    kinds: List<Kind>,
    counts: Map<Kind, Int>,
    modifier: Modifier,
    /** How filled the row is (0 clear, 1 the bar's colour), given the density; read while drawing. */
    fill: (Float) -> Float,
    onTap: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val coral = Accent.fill
    val hair = Color.White.copy(alpha = 0.06f)
    Box(
        modifier.fillMaxWidth().height(TABS_HEIGHT)
            .drawBehind {
                val a = fill(density)
                if (a > 0f) drawRect(scheme.surface.copy(alpha = scheme.surface.alpha * a))
                val inset = 16.dp.toPx()
                drawRect(hair, topLeft = Offset(inset, size.height - 1.dp.toPx()), size = Size(size.width - inset * 2, 1.dp.toPx()))
                // The indicator, where the swipe is: between the two tabs' centres as the pager moves.
                val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (kinds.size - 1).toFloat())
                val tab = size.width / kinds.size
                val w = 28.dp.toPx()
                val h = 3.dp.toPx()
                val cx = tab * (pos + 0.5f)
                drawRoundRect(coral, topLeft = Offset(cx - w / 2, size.height - h), size = Size(w, h), cornerRadius = CornerRadius(h / 2, h / 2))
            },
    ) {
        Row(Modifier.fillMaxSize()) {
            kinds.forEachIndexed { i, k ->
                // How far this tab is from the swipe: 0 = active, 1 = the other one.
                val away = (pager.currentPage + pager.currentPageOffsetFraction - i).let { kotlin.math.abs(it) }.coerceIn(0f, 1f)
                val label = androidx.compose.ui.graphics.lerp(scheme.onSurface, scheme.onSurfaceVariant, away)
                Box(
                    // Nothing is ever drawn behind a tab (0.94.16, the owner's call): no ripple, no focus layer. A tapped
                    // tab's ripple could stay on as a grey box (seen in Pure black); the coral line and the label's
                    // colour already answer the tap, as on Instagram's tabs.
                    Modifier.weight(1f).fillMaxSize().focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClickLabel = if (k == Kind.TV) "Shows" else "Films",
                        ) { onTap(i) }
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (k == Kind.TV) "Shows" else "Films",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                            color = label,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            (counts[k] ?: 0).toString(),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                        )
                    }
                }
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
            ix.item("galleryTop") { Spacer(Modifier.height(TABS_GAP)) }
            ix.grid(cells, 3, { "g:" + key(it) }, gap = GALLERY_GAP, mark = { markOf[key(it)]?.ifBlank { null } }) { (t, w), m ->
                if (w != null) {
                    val nav = LocalNav.current
                    val since = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), LocalDate.now())
                    GalleryTile(t, m, key = "watching:" + w.id, peek = { watchingPeek(nav, t, w, since) }) { nav.open(Route.Progress(w.id)) }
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
            watching.forEachIndexed { i, (w, t) ->
                ix.item("watching:" + w.id) {
                    WatchingRow(t, w, since(w), groupShape(i, watching.size), Modifier.padding(bottom = if (i == watching.lastIndex) 0.dp else ListGap))
                }
            }
        }
        groups.forEach { (label, titles) ->
            if (label != null) {
                ix.header("h:$label", label) { heading(label) }
            } else {
                ix.item("pad:$label") { Spacer(Modifier.height(8.dp)) }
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
    FastScroller(list, { marks.marks.at(it) }, clearTop = WatchlistTop)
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
    val open = { nav.open(Route.Progress(w.id)) }
    val corners = rememberCorners(shape)
    Box(modifier) {
        WatchingRowContent(t, w, since, shape, Modifier.liftAnchor(anchor, lifted), open) {
            nav.lift(haptics, PeekSpec(key, null, t, anchor.rect, LiftShape(corners, ROW_LIFT_CORNERS), 1.03f, watchingPeek(nav, t, w, since), open, PeekAnchor.ROW) { _, o ->
                WatchingRowContent(t, w, since, androidx.compose.ui.graphics.RectangleShape, Modifier, o, null)
            })
        }
    }
}

@Composable
private fun WatchingRowContent(t: Title, w: Watch, since: String, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Pill(onClick = onClick, modifier = modifier, shape = shape, onLongClick = onLongClick, padding = PaddingValues(start = CONTENT_INSET, end = 20.dp, top = ROW_PAD, bottom = ROW_PAD)) {
        Poster(t, ROW_POSTER, corner = 10.dp, showName = false)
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
    val cur = WatchlistPrefs.sort
    // The arrow turns rather than the label changing (0.93.1: "Recently added ↓" / "Oldest added ↑" jumped in width).
    val turn by androidx.compose.animation.core.animateFloatAsState(if (cur == ListSort.ADDED_OLD) 180f else 0f, label = "added")
    OptionsPanel(
        listOf(ListSort.ADDED_NEW.label, ListSort.IMDB.label),
        listSortPill(cur),
        // 0.94.7, the owner: a choice closes the menu.
        { WatchlistPrefs.set(ctx, sort = nextListSort(WatchlistPrefs.sort, it)); close() },
        ListView.entries.map { it.icon to it.label }, WatchlistPrefs.view.ordinal, { WatchlistPrefs.set(ctx, view = ListView.entries[it]); close() },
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
    Box(modifier) {
        when (view) {
            ListView.LIST -> {
                val anchor = rememberLiftAnchor()
                val key = "w:" + t.id
                val lifted = nav.isLifted(key)
                val corners = rememberCorners(shape)
                TitleRow(t, shape, if (lifted) null else key, onClick, Modifier.liftAnchor(anchor, lifted)) {
                    nav.lift(haptics, PeekSpec(key, key, t, anchor.rect, LiftShape(corners, ROW_LIFT_CORNERS), 1.03f, watchlistPeek(nav, t), onClick, PeekAnchor.ROW) { sh, open ->
                        TitleRow(t, androidx.compose.ui.graphics.RectangleShape, sh, open, Modifier, null)
                    })
                }
            }
            ListView.GALLERY -> GalleryTile(t, Modifier.fillMaxWidth(), shared = "w:" + t.id, peek = { watchlistPeek(nav, t) }, onClick = onClick)
        }
    }
}

/**
 * A title in the list as its own pill: poster, name, and one quiet line. Films show only their year; shows their
 * run and seasons ("2013 – 2016 · 4 seasons"). Director, runtime and when you added it live on the title page.
 */
@Composable
private fun TitleRow(t: Title, shape: androidx.compose.ui.graphics.Shape, shared: String?, onClick: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)?) {
    PosterRow(
        t, shape, onClick, onLongClick = onLongClick,
        shared = shared,
        modifier = modifier,
        title = t.name,
        line = { YearLine(t, extra = if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else null, mark = false, style = rowSub()) },
        trailing = if (t.pinnedAt != null) ({ Badge(icon = Icons.Rounded.PushPin, desc = "Pinned", accent = true) }) else null,
    )
}

