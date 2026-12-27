@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.foundation.layout.ColumnScope
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
 * The watchlist's search and sort, and which of its two lists is open ([segment]). Films and shows are never in one list
 * (1.1.0, the owner: a film is over in two hours, a show is weeks, and you're in a different mood for each). Always the
 * Gallery. Sort and list are kept across launches.
 */
object WatchlistPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    /** Which list is open: films (the default) or shows. */
    var segment by mutableStateOf(Kind.MOVIE)
    /** The menu hasn't been opened yet: its icon wears a dot, once, to say the other list is in there. */
    var hint by mutableStateOf(false)
        private set
    var sort by mutableStateOf(ListSort.ADDED_NEW)
        private set

    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)
        sort = ListSort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: ListSort.ADDED_NEW
        // "show" since 1.1.0; before, "segment".
        segment = Kind.entries.firstOrNull { it.name == p.getString("show", null) } ?: Kind.MOVIE
        hint = !p.getBoolean("menu_seen", false)
        // Gone: the views, the shows' own pair (0.76–0.90), 1.0.4's switch look. A removed sort name is saved back as Newest added.
        p.edit().remove("segment").remove("kind_look").remove("sort_tv").remove("layout_tv").remove("layout").remove("gallery_default").putString("sort", sort.name).apply()
    }

    /** Opens the films or the shows, and remembers it. */
    fun choose(ctx: Context, k: Kind) {
        loaded = true
        segment = k
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putString("show", k.name).apply()
    }

    /** The menu was opened: no more dot. */
    fun seen(ctx: Context) {
        if (!hint) return
        hint = false
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putBoolean("menu_seen", true).apply()
    }

    /** For screenshots and tests. */
    internal fun reset(hint: Boolean = false) { query = ""; picks = emptyMap(); segment = Kind.MOVIE; sort = ListSort.ADDED_NEW; this.hint = hint; loaded = true }

    /** Sets the sort; a change sends the list to the top. */
    fun set(ctx: Context, sort: ListSort) {
        loaded = true
        this.sort = sort
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().putString("sort", sort.name).apply()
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
fun WatchlistScreen(onAdd: () -> Unit) {
    val ctx = LocalContext.current
    remember { WatchlistPrefs.load(ctx) }
    val query = WatchlistPrefs.query
    val shelf = Store.shelf()
    val watchlist = Store.watchlist()
    // Shows you're watching live here (0.80), so the tab is useful even with an empty watchlist.
    val any = watchlist.isNotEmpty() || shelf.isNotEmpty()
    // "Search 119 films": the field says which list this is.
    val total = remember(watchlist, shelf, WatchlistPrefs.segment) {
        val ids = shelf.map { it.titleId }.toSet()
        (watchlist.filter { it.id !in ids } + shelf.mapNotNull { Store.title(it.titleId) }).count { it.kind == WatchlistPrefs.segment }
    }
    val list = rememberKeptListState("watchlist")
    val marks = remember { MarksRef() }
    val searching = query.isNotBlank()
    // The header leaves as you scroll down and the button folds to its icon; a fast scroll up brings both back (1.1.0).
    val fab = rememberQuickBarState()
    androidx.compose.runtime.SideEffect { fab.list = list }
    Box(Modifier.fillMaxSize()) {
        val nav = LocalNav.current
        androidx.compose.runtime.SideEffect { fab.searching = searching }
        Page("Watchlist", serif = true, header = fab, search = if (!any) null else ({
            SearchField(
                WatchlistPrefs.query, { WatchlistPrefs.query = it }, searchHint(total, WatchlistPrefs.segment),
                options = { close -> WatchlistOptions(close) },
                optionsLabel = kindName(WatchlistPrefs.segment) + ", " + WatchlistPrefs.sort.short,
                marked = WatchlistPrefs.hint,
            )
        }), actions = {
            // Tonight opens as its own page (0.42), on the kind the list shows. It asks only at the top: scrolled, the search bar is beside it.
            if (any) TonightButton({ list.isScrollInProgress || fab.over }) { nav.open(Route.Tonight) }
            TabMenu(onSelect = if (any) ({ Select.start(SELECT_WATCHLIST) }) else null)
        }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad).clipToBounds()) {
                WatchlistList(any, shelf, onAdd, list, marks, fab)
                if (any) {
                    FastScroller(list, { marks.marks.at(it) }, clearTop = headerHeight() + WatchlistTop)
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
            add(SelectAction("Remove", Icons.Rounded.BookmarkRemove) {
                val before = titles.toList()
                Store.unlist(before.map { it.id })
                Select.end()
                nav.undo("Removed " + plural(before.size, "title") + " from your watchlist") { before.forEach { Store.restoreWatchlist(it) } }
            })
        }
        if (watches.isNotEmpty()) {
            add(SelectAction("Stop", Icons.Rounded.Close) {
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


/** What the list pads its top by: the search bar, as the Diary's. */
internal val WatchlistTop = QuickBarSpace

/** The Gallery's room under the header: posters start 16 dp under the search field (its own 8 dp margin + 8). */
internal val GALLERY_TOP = 8.dp

/** The list's name, in the menu and the collapsed top bar. */
internal fun kindName(k: Kind) = if (k == Kind.TV) "Shows" else "Films"

private fun searchHint(n: Int, k: Kind): String {
    val one = if (k == Kind.TV) "show" else "film"
    return "Search $n $one" + if (n == 1) "" else "s"
}

/**
 * The way into Tonight (1.1.0, the owner's idea): a small clapperboard that, once an evening, springs open with a
 * question ([TonightAsk]: "More of The Office?", "Something short tonight?") and shrinks back to the icon after
 * [ASK_FOR] or as soon as you scroll. Scrolled, it waits for the next visit at the top. Tapped while it asks, Tonight opens on what it asked; otherwise on films or
 * shows, as the list.
 */
@Composable
private fun TonightButton(scrolling: () -> Boolean, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    // 0 = the icon, 1 = the whole question; the spring overshoots, so it opens with a bounce.
    val open = remember { androidx.compose.animation.core.Animatable(0f) }
    val nod = remember { androidx.compose.animation.core.Animatable(0f) }
    var ask by remember { mutableStateOf<TonightAsk.Ask?>(null) }
    // Coming to the tab, back to it, or back to the app: is this the moment?
    var visit by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val here = LocalTabOpen.current
    androidx.lifecycle.compose.LifecycleResumeEffect(here) { if (here) visit++; onPauseOrDispose { } }
    LaunchedEffect(visit, here) {
        if (!here) { open.snapTo(0f); return@LaunchedEffect }
        if (open.value > 0f) open.animateTo(0f, FOLD)
        if (visit == 0) return@LaunchedEffect
        // The list first: a moment to look, then the question.
        delay(700)
        if (scrolling()) return@LaunchedEffect
        val found = TonightAsk.current(ctx) ?: return@LaunchedEffect
        ask = found
        TonightAsk.done(ctx)
        launch {
            nod.animateTo(-14f, androidx.compose.animation.core.tween(120))
            nod.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.3f, stiffness = 350f))
        }
        open.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 320f))
        withTimeoutOrNull(ASK_FOR) { snapshotFlow { scrolling() }.first { it } }
        open.animateTo(0f, FOLD)
    }
    val onClick = {
        val asked = ask.takeIf { open.targetValue > 0f }
        TonightAsk.done(ctx)
        ExplorePrefs.opened(asked?.kind ?: WatchlistPrefs.segment, asked?.time ?: TimeFit.ANY)
        onOpen()
    }
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = Accent.fill.copy(alpha = 0.15f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.height(40.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Movie, "Tonight", Modifier.size(20.dp).graphicsLayer { rotationZ = nod.value }, tint = Accent.fill)
            }
            Text(
                ask?.text.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .graphicsLayer { alpha = ((open.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }
                    .layout { measurable, _ ->
                        val text = measurable.measure(androidx.compose.ui.unit.Constraints())
                        val room = text.width + 16.dp.roundToPx()
                        layout((room * open.value).roundToInt().coerceAtLeast(0), text.height) { text.place(0, 0) }
                    },
            )
        }
    }
}

/** How long Tonight's question stays. */
private const val ASK_FOR = 4_000L

/** How it folds back to the icon: no bounce. */
private val FOLD = androidx.compose.animation.core.spring<Float>(stiffness = 300f)

/** The list, a wall of posters: the shows you're watching, then the watchlist in the sort's order. */
@Composable
private fun BoxScope.WatchlistList(
    any: Boolean,
    shelf: List<Watch>,
    onAdd: () -> Unit,
    list: androidx.compose.foundation.lazy.LazyListState,
    marks: MarksRef,
    header: QuickBarState,
) {
    val query = WatchlistPrefs.query
    val seg = WatchlistPrefs.segment
    val searching = query.isNotBlank()
    val sort = WatchlistPrefs.sort
    val (all, shown) = rememberWatchlistSearch(seg)
    // Shows in progress (0.80), most recently moved on first, through the same search.
    val watchingAll = remember(shelf, seg) { if (seg == Kind.MOVIE) emptyList() else shelf.mapNotNull { w -> Store.title(w.titleId)?.let { w to it } } }
    val watching = remember(watchingAll, query) {
        val q = Query(query)
        if (q.blank) watchingAll else watchingAll.filter { (_, t) -> q.hits(haystack(titleText(t))) }
    }
    val groups = remember(shown, sort) { sections(shown, sort) }
    val films = shown.count { it.kind == Kind.MOVIE }
    val shows = shown.size - films + watching.size
    val ctx = LocalContext.current
    val other = if (seg == Kind.TV) Kind.MOVIE else Kind.TV
    val elsewhere = rememberWatchlistSearch(other).shown.size + if (other == Kind.TV) remember(shelf, query) {
        val q = Query(query)
        shelf.count { w -> Store.title(w.titleId)?.let { q.hits(haystack(titleText(it))) } == true }
    } else 0
    // Posters a screen ahead (0.81), at the grid's size: three across.
    val ahead = remember(watching, groups) { watching.map { it.second } + groups.flatMap { it.second } }
    PrefetchPosters(list, ahead, galleryCellWidth())
    ListManners(list, header, "watchlist", sort.name, query, part = seg.name) { WatchlistPrefs.query = "" }
    // The other list's posters fade in, over the jump to the top.
    val last = remember { arrayOf(seg) }
    val fade = remember(seg) { androidx.compose.animation.core.Animatable(if (last[0] == seg) 1f else 0f).also { last[0] = seg } }
    LaunchedEffect(fade) { fade.animateTo(1f, androidx.compose.animation.core.tween(200)) }
    LazyColumn(
        Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
        state = list,
        // The count at the end is the bottom room when it shows (0.93.2, [EndCount]).
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (!any || searching || (all.isEmpty() && watchingAll.isEmpty())) LIST_END else 0.dp, top = headerHeight() + if (!any) 0.dp else WatchlistTop),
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
        if (all.isEmpty() && watchingAll.isEmpty() && !searching) {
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
        if (searching) ix.item("result") { ResultLine(shown.size + watching.size, all.size + watchingAll.size, if (seg == Kind.TV) "shows" else "films") }
        // It may be in the other list: say so, or it looks like it was never added.
        if (searching && elsewhere > 0) ix.item("elsewhere") {
            Text(
                "$elsewhere in ${kindName(other)}  ›",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = CONTENT_INSET - 8.dp).clip(RoundedCornerShape(12.dp)).clickable { WatchlistPrefs.choose(ctx, other) }.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        // One grid, no headings or captions; the scrollbar's bubble still names the section.
        val cells: List<Pair<Title, Watch?>> = watching.map { (w, t) -> t to w } + groups.flatMap { (_, ts) -> ts.map { it to null } }
        val markOf = HashMap<String, String>()
        watching.forEach { (w, _) -> markOf["w:" + w.id] = "Watching" }
        groups.forEach { (label, ts) -> ts.forEach { markOf[it.id] = label ?: "" } }
        fun key(c: Pair<Title, Watch?>) = c.second?.let { "w:" + it.id } ?: c.first.id
        ix.item("galleryTop") { Spacer(Modifier.height(GALLERY_TOP)) }
        ix.grid(cells, 3, { "g:" + key(it) }, gap = GALLERY_GAP, mark = { markOf[key(it)]?.ifBlank { null } }) { (t, w), m ->
            if (w != null) {
                val nav = LocalNav.current
                val since = Spotlight.since(java.time.Instant.ofEpochMilli(w.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), LocalDate.now())
                val selected = Select.state(SELECT_WATCHLIST, "s:" + w.id)
                GalleryTile(t, m, key = "watching:" + w.id, peek = { watchingPeek(nav, t, w, since) }, selected = selected, badge = Shows.progress(w).label) {
                    if (selected != null) Select.toggle("s:" + w.id) else nav.open(Route.Progress(w.id))
                }
            } else {
                WatchlistItem(t, m, rating = sort == ListSort.IMDB)
            }
        }
        if (!searching) ix.item("end") { EndCount(films, shows, GRID_INSET) }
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

/** Films or shows, and the sort (one for both, 0.91), in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.WatchlistOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { WatchlistPrefs.seen(ctx) }
    OptionsPanel(
        ListSort.entries.map { it.label },
        WatchlistPrefs.sort.ordinal,
        // 0.94.7, the owner: a choice closes the menu.
        { WatchlistPrefs.set(ctx, sort = ListSort.entries[it]); close() },
        kinds = Kind.entries.map(::kindName), kind = WatchlistPrefs.segment.ordinal, onKind = { WatchlistPrefs.choose(ctx, Kind.entries[it]); close() },
    )
}

/** Pin or unpin, with a toast and Undo (0.93.1: by IMDb the title doesn't visibly move). */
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

/** The Watchlist's long-press menu: the name, year · length, "IMDb 7.7" when known, then Pin (Unpin) · Log · Remove. */
private fun watchlistPeek(nav: Nav, t: Title): PeekContent = PeekContent(
    name = t.name,
    meta = peekMeta(t, Critics.imdb(t)?.let { Scores.text(it) }),
    actions = listOf(
        PeekAction(if (t.pinnedAt != null) "Unpin" else "Pin") { togglePin(nav, t) },
        PeekAction("Log", opens = true) { nav.open(Route.Log(t.id)) },
        PeekAction("Remove", collapses = true) { removeFromWatchlist(nav, t) },
    ),
)

/**
 * A show you're watching (0.93.11): where you are and when you last moved on, then + Episode · Log (finish it) ·
 * Remove (stop watching, with Undo; nothing is lost).
 */
private fun watchingPeek(nav: Nav, t: Title, w: Watch, since: String): PeekContent = PeekContent(
    name = t.name,
    meta = peekMeta(t),
    progress = Shows.progress(w).label + " · " + since.lowercase().let { if (it == "today" || it == "yesterday") it else "$it ago" },
    actions = listOf(
        PeekAction("+ Episode") {
            val before = w
            val now = Shows.plusOne(t, w)
            nav.undo("At ${now.label}") { Store.saveWatch(before) }
        },
        PeekAction("Log", opens = true) { nav.open(Route.Log(t.id, w.id, finish = true)) },
        PeekAction("Remove", collapses = true) {
            Store.saveWatch(w.copy(stoppedAt = System.currentTimeMillis()))
            nav.undo("Stopped watching ${t.name}") { Store.saveWatch(w.copy(stoppedAt = null)) }
        },
    ),
)

/** A watchlist title's poster; long-press lifts it and opens the window (0.93.11). [rating]: IMDb's, on the poster, when that's the order. */
@Composable
private fun WatchlistItem(t: Title, modifier: Modifier, rating: Boolean) {
    val nav = LocalNav.current
    // 0.94.37: while selecting, a tap ticks it; long-press still lifts it (and a tap on the lifted copy opens its page).
    val selected = Select.state(SELECT_WATCHLIST, "t:" + t.id)
    GalleryTile(
        t, modifier, key = "w:" + t.id, peek = { watchlistPeek(nav, t) }, selected = selected,
        badge = if (rating) Critics.imdb(t)?.let { Scores.text(it) } else null,
        pinned = t.pinnedAt != null,
    ) { if (selected != null) Select.toggle("t:" + t.id) else nav.open(Route.TitlePage(t.id)) }
}
