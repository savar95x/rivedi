@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.ColumnScope
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Diary order: by when you watched (months), or by your verdict and headline score (a ranking). Names are saved. */
enum class DiarySort(val label: String, val short: String) { DATE("Date watched", "Date"), RATING("Rating", "Rating") }

/**
 * Diary layouts (two since 0.41, the owner's rule: at most two views per screen): a dense list like a paper diary,
 * or a wall of posters. You remember what you watched, so text is the default. Names are saved in prefs: never
 * rename one; a saved COMPACT (0.41–0.81) reads as List.
 */
enum class DiaryView(val label: String, val icon: ImageVector) {
    // 0.82: List replaced Compact (a wall of identical slabs once a month filled up). A saved "COMPACT" reads as List.
    LIST("List", Icons.AutoMirrored.Rounded.ViewList),
    // 0.93: posters only, three across, tiny gaps. 0.93.5: it replaced Posters (the owner's call); a saved
    // "POSTERS" reads as Gallery.
    GALLERY("Gallery", Icons.Rounded.GridOn),
}

/** The Diary's search and filters (kept while the app is open), order and layout (kept across launches). */
object DiaryPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(DiarySort.DATE)
        private set
    var view by mutableStateOf(DiaryView.LIST)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("diary", Context.MODE_PRIVATE)
        sort = DiarySort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: DiarySort.DATE
        val saved = p.getString("view", null).let { if (it == "POSTERS") "GALLERY" else it }
        view = DiaryView.entries.firstOrNull { it.name == saved } ?: DiaryView.LIST
    }

    fun set(ctx: Context, sort: DiarySort = this.sort, view: DiaryView = this.view) {
        loaded = true
        this.sort = sort
        this.view = view
        ctx.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putString("sort", sort.name).putString("view", view.name).apply()
    }

    /** For screenshots and tests. */
    internal fun reset() { query = ""; picks = emptyMap(); sort = DiarySort.DATE; view = DiaryView.LIST; loaded = true }
}

/** What a watch can be filtered by, worked out once per change to the diary. */
internal fun diaryFacetKeys(ws: List<Watch>, title: (String) -> Title?, headline: String? = Store.settings.headline?.id): Map<String, Map<String, List<String>>> =
    ws.associate { w ->
        val t = title(w.titleId)
        w.id to mapOf(
            "kind" to listOfNotNull(t?.kind?.name),
            "rating" to listOf(Band.of(headline?.let { w.scores[it] }).name),
            "year" to listOf(w.year?.toString() ?: "?"),
            "genre" to (t?.let(Genres::of) ?: emptyList()),
        )
    }

/** The words a diary search looks through: the title and its people, and everything you wrote. Never leaves the phone. */
internal fun diaryText(w: Watch, t: Title?): List<String> = listOfNotNull(
    t?.name, t?.credit, w.mood, w.thoughts, w.why, w.line, w.episodes,
) + t?.genres.orEmpty() + listOfNotNull(HowWatched.place(w)?.label, HowWatched.attention(w)?.label, HowWatched.company(w)?.label)

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { DiaryPrefs.load(ctx) }
    val sort = DiaryPrefs.sort
    val view = DiaryPrefs.view
    val (diary, shown) = rememberDiarySearch()
    val searching = DiaryPrefs.query.isNotBlank()
    val headline = Store.settings.headline
    // The Diary is what you finished (0.76): shows in progress live in Watchlist → Shows (0.80).
    val done = shown.filter { !it.watching }
    // Posters by date group by year (0.90: one poster a month made a staircase of empty rows); the List keeps months.
    val groups = remember(done, sort, headline, view) {
        when {
            sort != DiarySort.DATE -> groupByRating(done, headline?.id)
            else -> groupDiary(done)
        }
    }

    // The search bar moves with the list and the button folds to its icon while it's gone, as in Gmail (0.73).
    val fab = rememberQuickBarState()
    DiaryBody(onLog, onPast, diary, done, searching, sort, view, groups, fab)
}

/** What the Diary shows: the whole diary, and what passes the search. */
internal data class DiaryShown(val diary: List<Watch>, val shown: List<Watch>)

/**
 * The Diary's search. Filters left the Diary in 0.25 (browsing by genre and length is Explore's job): the Diary is
 * search, sort and view, nothing more. Filters saved by older versions are ignored, never applied unseen.
 */
@Composable
internal fun rememberDiarySearch(): DiaryShown {
    val diary = Store.diary()
    val query = DiaryPrefs.query
    // The search index (your notes included) is built when you start typing, off the main thread: a journal of
    // thousands of long voice reviews takes a moment to fold. Until it's ready, search matches titles and people.
    val searching = query.isNotBlank()
    val hay by produceState<Map<String, String>?>(null, diary, searching) {
        value = if (searching) withContext(Dispatchers.Default) { diary.associate { it.id to haystack(diaryText(it, Store.title(it.titleId))) } } else null
    }
    val shown = remember(diary, query, hay) {
        val q = Query(query)
        val index = hay
        when {
            q.blank -> diary
            index != null -> diary.filter { q.hits(index[it.id].orEmpty()) }
            else -> diary.filter { w -> Store.title(w.titleId)?.let { q.hits(haystack(listOf(it.name, it.credit))) } == true }
        }
    }
    return DiaryShown(diary, shown)
}

/** The Diary's sort and view, in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.DiaryOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    OptionsPanel(
        // 0.94.7, the owner: a choice closes the menu.
        DiarySort.entries.map { it.label }, DiaryPrefs.sort.ordinal, { DiaryPrefs.set(ctx, sort = DiarySort.entries[it]); close() },
        DiaryView.entries.map { it.icon to it.label }, DiaryPrefs.view.ordinal, { DiaryPrefs.set(ctx, view = DiaryView.entries[it]); close() },
    )
}

@Composable
private fun DiaryBody(
    onLog: () -> Unit,
    onPast: () -> Unit,
    diary: List<Watch>,
    shown: List<Watch>,
    searching: Boolean,
    sort: DiarySort,
    view: DiaryView,
    groups: List<Pair<String, List<Watch>>>,
    fab: QuickBarState,
) {
    val nav = LocalNav.current
    val year = LocalDate.now().year
    // The year in one line at the top of the list (0.41: the big card never changed what the owner did; 0.42: out
    // of the title bar so it scrolls away); it opens the year.
    val films = Store.countThisYear(Kind.MOVIE, year)
    val shows = Store.countThisYear(Kind.TV, year) // shows as shows (0.81), as the year line says
    Box(Modifier.fillMaxSize().nestedScroll(fab.connection)) {
        val selecting = Select.on(SELECT_DIARY)
        Page("Diary", serif = true, actions = { TabMenu(onPast, onSelect = if (diary.isEmpty()) null else ({ Select.start(SELECT_DIARY) })) }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val list = rememberKeptListState("diary")
                // Posters a screen ahead (0.81), at the grid's size: three across (0.90), 16 dp margins.
                if (view != DiaryView.LIST) {
                    val ahead = remember(groups) { groups.flatMap { it.second }.mapNotNull { Store.title(it.titleId) } }
                    PrefetchPosters(list, ahead, galleryCellWidth())
                }
                val marks = remember { MarksRef() }
                ListManners(list, "${sort.name}/${view.name}", DiaryPrefs.query) { DiaryPrefs.query = "" }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    // The count at the end is the bottom room when it shows (0.93.2, [EndCount]).
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (diary.isEmpty() || searching || shown.isEmpty()) LIST_END else 0.dp, top = if (diary.isEmpty()) 0.dp else QuickBarSpace),
                ) {
                    val ix = Indexer(this)
                    marks.marks = ix.marks
                    ix.item("update") { UpdateCard() }
                    if (diary.isEmpty()) {
                        val restore = Drive.restore.shown
                        if (restore != null) {
                            ix.item("restore") { RestoringJournal(restore) }
                            return@LazyColumn
                        }
                        ix.item("empty") {
                            Empty(
                                Icons.Rounded.AutoStories,
                                "Your diary is empty",
                                "Log what you watch, talk through what you thought, and keep it for later.",
                                "Log a watch",
                                onLog,
                                secondary = "Add what you've already seen",
                                onSecondary = onPast,
                            )
                        }
                        return@LazyColumn
                    }
                    // The Gallery is a wall (0.93.1, the owner's ask): no year line or card slot interrupting it; they
                    // belong to reading the diary, in List and Posters.
                    if (!searching && view != DiaryView.GALLERY) {
                        yearLine(films, shows, year)?.let { line ->
                            ix.item("year") {
                                Text(
                                    "$line  ›",
                                    style = SubtextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // The text starts at CONTENT_INSET (0.77); its tap target reaches 8 dp either side.
                                    // 0.94.28: 16 dp from the search field to the text and from the text to the card or first
                                    // heading (8 above it here, 4 below + the card's 12 or the heading's 12), as the Watchlist's line.
                                    modifier = Modifier.padding(start = CONTENT_INSET - 8.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.open(Route.YearPage(year)) }
                                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                                )
                            }
                        }
                        // One card slot: something pending, else a memory, else nothing (0.41).
                        // 4 dp under it (0.94.30; none since 0.79): with the next heading's own 12 dp top, card → heading is
                        // 16, as search bar → year line → card.
                        ix.item("spotlight") { SpotlightCard(Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                    }
                    if (searching) ix.item("result") { ResultLine(shown.size, diary.size, if (diary.size == 1) "watch" else "watches") }
                    if (shown.isEmpty()) return@LazyColumn
                    // Spacing at the top (0.94.28): search field → year line → card or first heading 16 dp, edge to the text's line box
                    // (the year line pads 8 above, 4 below; the card 12 above, 4 below; the first heading 12 above), so card → first
                    // heading is 16 too (0.94.30, the owner; was 12). 20 above a heading after rows.
                    var first = !searching
                    fun group(label: String, mark: String, ws: List<Watch>, byDate: Boolean = true) {
                        if (diaryGroup(ix, label, mark, ws, view, byDate, first)) first = false
                    }
                    // In-progress shows live in Watchlist → Shows (0.80): the Diary is only what you finished.
                    if (view == DiaryView.GALLERY) {
                        // The Gallery (0.93): every poster in the sort's order, one grid, no headings or captions.
                        // The scrollbar's bubble still names the month or band.
                        val rows = groups.flatMap { (label, ws) -> ws.mapNotNull { w -> Store.title(w.titleId)?.let { Triple(it, w, if (sort == DiarySort.DATE) shortMark(label, ws) else label) } } }
                        if (rows.isNotEmpty()) {
                            // 16 dp under the search bar (its own 8 dp margin + 8), as the Watchlist's wall sits under
                            // its pill (0.93.2): the controls together, the posters a step apart.
                            ix.item("galleryTop") { Spacer(Modifier.height(8.dp)) }
                            ix.grid(rows, 3, { "g:" + it.second.id }, gap = GALLERY_GAP, mark = { it.third }) { (t, w), m ->
                                val nav = LocalNav.current
                                val selected = Select.state(SELECT_DIARY, "d:" + w.id)
                                GalleryTile(t, m, shared = "d:" + w.id, peek = { diaryPeek(nav, t, w) }, selected = selected) {
                                    if (selected != null) Select.toggle("d:" + w.id) else nav.open(Route.TitlePage(t.id, from = "d:" + w.id))
                                }
                            }
                        }
                    } else if (sort == DiarySort.DATE) {
                        groups.forEach { (label, ws) -> group(label, shortMark(label, ws), ws) }
                    } else {

                        groups.forEach { (label, ws) -> group(label, label, ws, byDate = false) }
                    }
                    if (!searching) ix.item("end") {
                        val distinct = remember(shown) { shown.mapNotNull { Store.title(it.titleId) }.distinctBy { it.id } }
                        EndCount(distinct.count { it.kind == Kind.MOVIE }, distinct.count { it.kind == Kind.TV }, if (view == DiaryView.LIST) CONTENT_INSET else GRID_INSET)
                    }
                }
                FastScroller(list, { marks.marks.at(it) }, clearTop = QuickBarSpace)
                // The search bar rides over the list, moving with it 1:1 (0.73; 0.42 slid it in and out on a trigger).
                if (diary.isNotEmpty()) {
                    val atTop by remember { derivedStateOf { !list.canScrollBackward } }
                    QuickReturnBar(fab, pinned = atTop || searching) {
                        val titles = remember(diary) { diary.mapTo(HashSet()) { it.titleId }.size }
                        SearchField(
                            DiaryPrefs.query, { DiaryPrefs.query = it }, "Search $titles " + if (titles == 1) "title" else "titles",
                            options = { close -> DiaryOptions(close) },
                            optionsLabel = sort.short,
                        )
                    }
                }
            }
        }
        if (diary.isNotEmpty() && !selecting) {
            FoldingFab(
                expanded = fab.fabExpanded,
                icon = Icons.Rounded.Edit,
                text = "Log",
                onClick = onLog,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
        DiarySelection(selecting)
    }
}

internal const val SELECT_DIARY = "diary"

/**
 * Selecting in the Diary (0.94.37): Delete, which asks first and moves them to the bin (0.94.39), with Undo; they can
 * be restored from Settings → Bin for 30 days.
 */
@androidx.compose.runtime.Composable
private fun androidx.compose.foundation.layout.BoxScope.DiarySelection(selecting: Boolean) {
    val nav = LocalNav.current
    var confirm by remember { mutableStateOf(false) }
    // Back, or leaving the tab, ends it.
    androidx.activity.compose.BackHandler(enabled = selecting) { Select.end() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (Select.on(SELECT_DIARY)) Select.end() } }
    val ids = if (selecting) Select.keys.filter { it.startsWith("d:") }.map { it.removePrefix("d:") } else emptyList()
    SelectionBar(
        selecting,
        ids.size,
        listOfNotNull(
            SelectAction("Delete", Icons.Rounded.Delete, destructive = true) { confirm = true }.takeIf { ids.isNotEmpty() },
        ),
        onClose = { Select.end() },
    )
    if (confirm) {
        val n = ids.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (n == 1) "Delete this watch?" else "Delete $n watches?") },
            text = { Text("Their scores, thoughts and voice memos go to the bin. You can restore them from Settings → Bin for ${Bin.DAYS} days.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirm = false
                    val gone = ids.toList()
                    Store.binWatches(gone)
                    Select.end()
                    nav.undo(if (gone.size == 1) "Moved to the bin" else "Moved ${gone.size} watches to the bin") { gone.forEach { Store.restoreWatch(it) } }
                }) { Text("Delete") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** "December" → "Dec 2026" for the scrollbar's bubble (it has no year beside it); other headings as they are. */
private fun shortMark(label: String, ws: List<Watch>): String {
    val w = ws.firstOrNull() ?: return label
    if (!w.dated) return label
    return w.date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + w.date.year
}

/**
 * One heading's worth of the diary, in the chosen layout: the heading stays at the top while its rows scroll under
 * it. Rows are the familiar tonal group (big corners at the ends, small between), one list item each so a month of
 * fifty watches scrolls as smoothly as one of five.
 */
private fun diaryGroup(
    ix: Indexer, label: String, mark: String, list: List<Watch>, view: DiaryView, byDate: Boolean = true, first: Boolean = false,
): Boolean {
    val rows = list.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    if (rows.isEmpty()) return false
    // List headings start at CONTENT_INSET, in line with the dates (0.77). (The Gallery has no headings.)
    ix.header("h:$label", mark) { GroupHeading(label, top = if (first) 12.dp else 20.dp, start = CONTENT_INSET) }
    rows.forEachIndexed { i, (t, w) ->
        ix.item("$label:" + w.id) {
            val nav = LocalNav.current
            Box(Modifier.padding(bottom = if (i == rows.lastIndex) 0.dp else ListGap)) {
                ListRow(t, w, byDate, groupShape(i, rows.size)) { nav.open(Route.TitlePage(t.id, from = "d:" + w.id)) }
            }
        }
    }
    return true
}

/** A group's heading, as on every Group in the family, on the page colour so rows pass cleanly under it. */
@androidx.compose.runtime.Composable
private fun GroupHeading(label: String, top: Dp = 20.dp, start: Dp = 16.dp) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = start, top = top, bottom = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** The headline score, unnamed: "7.1" (empty when unrated). */
@Composable
private fun scoreLine(w: Watch): String = Store.settings.headlineOf(w)?.let(Scores::text).orEmpty()

/** The score slot on the right of a Diary List row: fixed, so every score ends in the same place. */
private val SCORE_SLOT = 44.dp

/**
 * The Diary's List row (0.82; 0.83: as clean as the Watchlist's, the same [PosterRow]): poster, the title over a short
 * muted line, the score on the right. The line is only the day the month heading doesn't already say ("Fri 11");
 * sorted by rating (no month headings) the full date, "11 Dec 2026" ([whenOf]). A show's TV mark and " · S3" sit
 * inline after the title. No director, runtime or review text: they're on the title page.
 */
@androidx.compose.runtime.Composable
private fun ListRow(t: Title, w: Watch, byDate: Boolean, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    // Long-press lifts the row in place and opens the window (0.93.11), as in the Gallery.
    val nav = LocalNav.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val anchor = rememberLiftAnchor()
    val key = "d:" + w.id
    val lifted = nav.isLifted(key)
    val corners = rememberCorners(shape)
    // 0.94.37: while selecting, a tap ticks the row; long-press still lifts it, as ever.
    val selected = Select.state(SELECT_DIARY, "d:" + w.id)
    val tap = if (selected != null) ({ Select.toggle("d:" + w.id) }) else onClick
    // 0.94.1: the action pill instead of the window, the row lifted on a lighter surface; the press drags onto it.
    ListRowContent(t, w, byDate, shape, if (lifted) null else key, tap, Modifier.liftAnchor(anchor, lifted).liftDrag(nav, key, anchor), onLongClick = {
        nav.lift(haptics, PeekSpec(key, key, t, anchor.rect, LiftShape(corners, ROW_LIFT_CORNERS), 1.03f, diaryPeek(nav, t, w), onClick, PeekAnchor.PILL) { sh, open ->
            // Square: the layer clips the copy to the animated corners; lighter, lit from the poster's side ([LiftedRow]).
            LiftedRow(t) { color, tint ->
                ListRowContent(t, w, byDate, androidx.compose.ui.graphics.RectangleShape, sh, open, Modifier, null, color = color, tint = tint)
            }
        })
    }, selected = selected)
}

@androidx.compose.runtime.Composable
private fun ListRowContent(t: Title, w: Watch, byDate: Boolean, shape: androidx.compose.ui.graphics.Shape, shared: String?, onClick: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)?, color: androidx.compose.ui.graphics.Color? = null, tint: androidx.compose.ui.graphics.Color? = null, selected: Boolean? = null) {
    val v = scoreLine(w)
    val part = if (t.kind == Kind.TV) Shows.part(w, t).ifBlank { null } else null
    // Poster · title + the day · score (0.89: the day back, muted; no review text): "Fri 11" under its month
    // heading, "11 Dec 2026" when sorted by rating. With no date to say, the title sits centred on the poster.
    val day = whenOf(w, byDate)
    PosterRow(
        t, shape, onClick, onLongClick = onLongClick,
        shared = shared,
        modifier = modifier,
        color = color,
        tint = tint,
        selected = selected,
        title = t.name + if (w.id in Store.rewatchIds()) " ↺" else "",
        titleLines = 1,
        line = day?.let { d -> { Text(d, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        titleSuffix = if (t.kind == Kind.TV) ({
            // A show: the TV mark inline after the title, and "· S3" muted for part of it.
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Tv, "Show", tint = muted, modifier = Modifier.size(14.dp))
            if (part != null) Text(" · $part", style = MaterialTheme.typography.titleMedium, color = muted, maxLines = 1, softWrap = false)
        }) else null,
        trailing = {
            // A fixed slot, kept even when unrated, so every pill ends in the same place (0.85: the coral pill).
            Box(Modifier.width(SCORE_SLOT), contentAlignment = Alignment.CenterEnd) { if (v.isNotBlank()) ScorePill(v) }
        },
    )
}

/**
 * The Diary's long-press window (0.93.11): the name (part of a show with it), year · director · runtime, your score
 * and when you watched it, then Story · Edit · Delete (0.94.41; Log again until then).
 */
private fun diaryPeek(nav: Nav, t: Title, w: Watch): PeekContent {
    val part = if (t.kind == Kind.TV) Shows.part(w, t).ifBlank { null } else null
    val v = Store.settings.headlineOf(w)?.let(Scores::text).orEmpty()
    val date = heroDate(w)
    val again = w.id in Store.rewatchIds()
    val yours: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (v.isNotBlank()) ScorePill(v)
        if (v.isNotBlank() && date != null) Spacer(Modifier.width(10.dp))
        if (date != null) PeekMuted((if (again) "Rewatched " else "Watched ") + date)
    }
    return PeekContent(
        name = t.name + (part?.let { " · $it" } ?: ""),
        meta = peekMeta(t),
        yours = if (v.isBlank() && date == null) null else yours,
        rowLine = peekRowLine(t),
        actions = listOf(
            PeekAction("Story", Icons.Rounded.Share) { nav.storyFor = w.id },
            PeekAction("Edit", Icons.Rounded.Edit) { nav.open(Route.Log(t.id, w.id)) },
            // 0.94.41, the owner: Delete in place of Log again (which didn't fit the Gallery window; a rewatch is
            // logged from the title page). Into the bin, with Undo.
            PeekAction("Delete", Icons.Rounded.Delete, PeekStyle.DESTRUCTIVE, collapses = true) {
                Store.binWatches(listOf(w.id))
                nav.undo("Moved to the bin") { Store.restoreWatch(w.id) }
            },
        ),
    )
}

private val DAY_IN_MONTH = java.time.format.DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())
private val FULL_DATE = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/**
 * When, for a Diary row (0.89): the day the month heading doesn't say ("Fri 11") when sorted by
 * date; the full date ("11 Dec 2026") when sorted by rating, or the year when that's all that's known. Null for an
 * unknown date (and for a year-only one under its "Sometime in 2019" heading).
 */
internal fun whenOf(w: Watch, byDate: Boolean): String? = when {
    w.dated -> (if (byDate) DAY_IN_MONTH else FULL_DATE).format(w.date)
    !byDate && w.precision == Precision.YEAR -> w.date.year.toString()
    else -> null
}

/** A Gallery cell's width (0.93): the screen less the 16 dp margins and two gaps, over three; for prefetching. */
@Composable
internal fun galleryCellWidth(): Dp =
    ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 32.dp - GALLERY_GAP * 2) / 3f)

/**
 * The diary as a ranking by your headline score, in bands (9+ Goated, 8+ Great, 7.5+ Good, 7+ Worth it, under 7 Not for me, unrated; 0.94.67),
 * highest first within each, then most recent.
 */
internal fun groupByRating(list: List<Watch>, headline: String?): List<Pair<String, List<Watch>>> {
    fun score(w: Watch) = headline?.let { w.scores[it] }
    return list.groupBy { Band.of(score(it)) }
        .toList()
        .sortedBy { (band, _) -> band.ordinal }
        .map { (band, ws) ->
            band.label to ws.sortedWith(compareByDescending<Watch> { score(it) ?: -1 }.thenByDescending { it.date }.thenByDescending { it.createdAt })
        }
}

@Composable
fun DiaryRow(t: Title, w: Watch, byDate: Boolean = true, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp), glow: Boolean = false, onClick: () -> Unit) {
    val rewatch = (w.id in Store.rewatchIds())
    Pill(onClick = onClick, shape = shape, glow = t.takeIf { glow }) {
        // Opened with `Route.TitlePage(t.id, from = "r:" + w.id)`, the poster grows into the page (0.50).
        Poster(t, 52.dp, corner = 12.dp, showName = false, shared = "r:" + w.id)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    // In "Date unknown" and "Sometime in 2019" the group already says when.
                    (if (w.watching) "Since " + Fmt.day(w.date) else Fmt.day(w.date)).takeIf { w.dated }
                        ?: w.date.year.toString().takeIf { w.precision == Precision.YEAR && !byDate },
                    Shows.partWithEpisodes(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                    "Rewatch".takeIf { rewatch },
                ).joinToString(" · ").ifBlank { t.year?.toString() ?: t.kind.label },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The headline score, as the coral pill (0.85): "7.1".
            val verdict = scoreLine(w)
            if (verdict.isNotBlank()) ScorePill(verdict, Modifier.padding(top = 4.dp))
        }
        if (w.memos.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Mic, "Voice memo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Empty state: icon in a tonal circle, a line, a sentence, one button. */
@Composable
fun Empty(
    icon: ImageVector,
    title: String,
    body: String,
    action: String?,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAction) { Text(action) }
        }
        if (secondary != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onSecondary) { Text(secondary) }
        }
    }
}

/**
 * The first restore from Drive (0.95.31, the owner's ask), in place of a tab's empty state: [Empty]'s layout, a
 * progress bar while the journal files download, and Try again if the restore stopped. Shows only while
 * [Drive.restore] says a restore is really under way or failed (see [RestoreTracker]).
 */
@Composable
fun RestoringJournal(shown: RestoreTracker.Shown) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(
                if (shown is RestoreTracker.Shown.Failed) Icons.Rounded.CloudOff else Icons.Rounded.CloudDownload,
                null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        when (shown) {
            is RestoreTracker.Shown.Restoring -> {
                Text("Restoring your journal", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Bringing back your films, shows and diary from your Google Drive. It can take a minute.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                LinearWavyProgressIndicator(progress = { shown.progress }, modifier = Modifier.fillMaxWidth(0.7f))
                Spacer(Modifier.height(8.dp))
                Text("${shown.done} of ${shown.total}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is RestoreTracker.Shown.Failed -> {
                Text("Couldn't restore your journal", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (shown.offline) "The connection dropped part way." else "Google Drive didn't answer.") +
                        " Everything is still safe in your Drive.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { Drive.syncSoon(ctx) }, enabled = !Drive.busy) { Text(if (Drive.busy) "Trying again…" else "Try again") }
            }
        }
    }
}

/**
 * The heading for watches whose date you don't know (0.93: "Earlier" claimed they came before the rest; they could
 * belong anywhere). Last, as before.
 */
internal const val UNDATED = "Date unknown"

/**
 * Diary sections, newest first: one per month for dated watches; "Sometime in 2019" for year-only ones, right
 * after that year's months; [UNDATED] for undated ones, last.
 */
internal fun groupDiary(list: List<Watch>, today: LocalDate = LocalDate.now()): List<Pair<String, List<Watch>>> {
    data class Key(val year: Int, val month: Int) // month 0 = year only; year MIN = unknown
    return list.groupBy { w ->
        when (w.precision) {
            Precision.DAY -> Key(w.date.year, w.date.monthValue)
            Precision.YEAR -> Key(w.date.year, 0)
            Precision.UNKNOWN -> Key(Int.MIN_VALUE, 0)
        }
    }.toList()
        .sortedWith(compareByDescending<Pair<Key, List<Watch>>> { it.first.year }.thenByDescending { it.first.month })
        .map { (k, ws) ->
            when {
                k.year == Int.MIN_VALUE -> UNDATED
                k.month == 0 -> "Sometime in ${k.year}"
                else -> Fmt.month(LocalDate.of(k.year, k.month, 1), today)
            } to ws
        }
}

/** In-app update, as a card on the home screen (no pop-up). Same as the sibling apps. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val s = Updater.state
    val rel = when (s) {
        is Updater.State.Available -> s.release
        is Updater.State.Ready -> s.release
        is Updater.State.Downloading -> s.release
        is Updater.State.Installing -> s.release
        is Updater.State.Failed -> s.release
        else -> null
    } ?: return
    var dismissed by remember(rel.version) { mutableStateOf(Updater.dismissedVersion(ctx) == rel.version) }
    if (dismissed && (s is Updater.State.Available || s is Updater.State.Ready)) return
    var notes by remember { mutableStateOf(false) }
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = on)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Rivedi ${rel.version}", style = MaterialTheme.typography.titleMedium, color = on)
                    Text(
                        when (s) {
                            is Updater.State.Downloading -> "Downloading ${(s.progress * 100).toInt()}%"
                            is Updater.State.Installing -> "Installing…"
                            is Updater.State.Ready -> "Downloaded, ready to install"
                            is Updater.State.Failed -> s.message
                            else -> "Update available" + if (rel.size > 0) " · ${"%.1f".format(rel.size / 1_048_576f)} MB" else ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (s is Updater.State.Failed) MaterialTheme.colorScheme.error else on,
                    )
                }
            }
            if (s is Updater.State.Downloading) {
                LinearWavyProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 8.dp, top = 12.dp, bottom = 4.dp))
            }
            if (s is Updater.State.Installing) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(start = 36.dp, end = 8.dp, top = 12.dp, bottom = 4.dp))
            }
            if (notes && rel.notes.isNotBlank()) {
                Text(rel.notes, style = MaterialTheme.typography.bodyMedium, color = on, modifier = Modifier.padding(start = 36.dp, top = 8.dp, end = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (rel.notes.isNotBlank()) TextButton(onClick = { notes = !notes }) { Text(if (notes) "Hide" else "What's new", color = on) }
                if (s is Updater.State.Available || s is Updater.State.Ready) {
                    TextButton(onClick = { Updater.dismiss(ctx, rel.version); dismissed = true }) { Text("Later", color = on) }
                }
                if (s !is Updater.State.Downloading && s !is Updater.State.Installing) {
                    TextButton(onClick = { Updater.update(ctx) }) {
                        Text(
                            when (s) {
                                is Updater.State.Failed -> "Retry"
                                is Updater.State.Ready -> "Install"
                                else -> "Update"
                            },
                            color = on,
                        )
                    }
                }
            }
        }
    }
}
