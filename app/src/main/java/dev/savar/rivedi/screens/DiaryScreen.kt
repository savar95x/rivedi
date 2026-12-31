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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Diary order: by when you watched (months), or by your verdict and headline score (a ranking). Names are saved. */
enum class DiarySort(val label: String, val short: String) { DATE("Date watched", "Date"), RATING("Rating", "Rating") }

/** The Diary's search and filters (kept while the app is open) and its order (kept across launches). One view. */
object DiaryPrefs {
    var query by mutableStateOf("")
    var picks by mutableStateOf<Picks>(emptyMap())
    var sort by mutableStateOf(DiarySort.DATE)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("diary", Context.MODE_PRIVATE)
        sort = DiarySort.entries.firstOrNull { it.name == p.getString("sort", null) } ?: DiarySort.DATE
        // The views went in 1.1.0: the Diary is one list, and yours, so without posters.
        p.edit().remove("view").apply()
    }

    fun set(ctx: Context, sort: DiarySort) {
        loaded = true
        this.sort = sort
        ctx.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putString("sort", sort.name).apply()
    }

    /** For screenshots and tests. */
    internal fun reset() { query = ""; picks = emptyMap(); sort = DiarySort.DATE; loaded = true }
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
) + t?.genres.orEmpty() + Chapters.of(w).map { it.name } /* chapters v1 */ + listOfNotNull(HowWatched.place(w)?.label, HowWatched.attention(w)?.label, HowWatched.company(w)?.label)

@Composable
fun DiaryScreen(onLog: () -> Unit, onPast: () -> Unit) {
    val ctx = LocalContext.current
    remember { DiaryPrefs.load(ctx) }
    val sort = DiaryPrefs.sort
    val (diary, shown) = rememberDiarySearch()
    val searching = DiaryPrefs.query.isNotBlank()
    val headline = Store.settings.headline
    // The Diary is what you finished (0.76): shows in progress live in Watchlist → Shows (0.80).
    val done = shown.filter { !it.watching }
    val groups = remember(done, sort, headline) {
        when {
            sort != DiarySort.DATE -> groupByRating(done, headline?.id)
            else -> groupDiary(done)
        }
    }

    // The header leaves as you scroll down and the button folds to its icon; a fast scroll up brings both back (1.1.0).
    val fab = rememberQuickBarState()
    // In the whole diary, so a search shows each one's real place.
    val ranks = remember(diary, sort, headline) { if (sort == DiarySort.DATE) emptyMap() else ratingRanks(diary, headline?.id) }
    DiaryBody(onLog, onPast, diary, done, searching, sort, groups, ranks, fab)
}

/** What the Diary shows: the whole diary, and what passes the search. */
internal data class DiaryShown(val diary: List<Watch>, val shown: List<Watch>)

/**
 * The Diary's search. Filters left the Diary in 0.25 (browsing by genre and length is Explore's job): the Diary is
 * search and sort, nothing more. Filters saved by older versions are ignored, never applied unseen.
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

/** The Diary's sort, in the menu at the end of its search bar. */
@Composable
internal fun ColumnScope.DiaryOptions(close: () -> Unit) {
    val ctx = LocalContext.current
    OptionsPanel(
        // 0.94.7, the owner: a choice closes the menu.
        DiarySort.entries.map { it.label }, DiaryPrefs.sort.ordinal, { DiaryPrefs.set(ctx, sort = DiarySort.entries[it]); close() },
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
    groups: List<Pair<String, List<Watch>>>,
    ranks: Map<String, Int>,
    fab: QuickBarState,
) {
    val nav = LocalNav.current
    val year = LocalDate.now().year
    // The year in one line at the top of the list (0.41: the big card never changed what the owner did; 0.42: out
    // of the title bar so it scrolls away); it opens the year.
    val films = Store.countThisYear(Kind.MOVIE, year)
    val shows = Store.countThisYear(Kind.TV, year) // shows as shows (0.81), as the year line says
    Box(Modifier.fillMaxSize()) {
        val selecting = Select.on(SELECT_DIARY)
        androidx.compose.runtime.SideEffect { fab.searching = searching }
        val titles = remember(diary) { diary.mapTo(HashSet()) { it.titleId }.size }
        Page("Diary", serif = true, header = fab, search = if (diary.isEmpty()) null else ({
            SearchField(
                DiaryPrefs.query, { DiaryPrefs.query = it }, "Search $titles " + if (titles == 1) "title" else "titles",
                options = { close -> DiaryOptions(close) },
                optionsLabel = sort.short,
            )
        }), actions = {
            TabMenu(onPast = onPast, lines = true, onSelect = if (diary.isEmpty()) null else ({ Select.start(SELECT_DIARY) })) }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val list = rememberKeptListState("diary")
                androidx.compose.runtime.SideEffect { fab.list = list }
                val under = headerHeight()
                val marks = remember { MarksRef() }
                // Of the whole diary, not of what a search found: a film doesn't become the month's best by being looked up.
                val headline = Store.settings.headline?.id
                val bests = remember(diary, headline) { monthBest(diary, headline) }
                ListManners(list, fab, "diary", sort.name, DiaryPrefs.query) { DiaryPrefs.query = "" }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    // The count at the end is the bottom room when it shows (0.93.2, [EndCount]).
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (diary.isEmpty() || searching || shown.isEmpty()) LIST_END else 0.dp, top = under + if (diary.isEmpty()) 0.dp else QuickBarSpace),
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
                    if (!searching) {
                        yearLine(films, shows, year)?.let { line ->
                            ix.item("year") {
                                Text(
                                    "$line  ›",
                                    style = SubtextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // The text starts where the posters do; its tap target reaches 8 dp either side.
                                    // 0.94.28: 16 dp from the search field to the text and from the text to the card or first
                                    // heading (8 above it here, 4 below + the card's 12 or the heading's 12), as the Watchlist's line.
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { InsightPrefs.year = year; nav.open(Route.RewindDetail("year")) }
                                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                                )
                            }
                        }
                        // One card slot: something pending, else a memory, else nothing (0.41).
                        // 4 dp under it (0.94.30; none since 0.79): with the next heading's own 12 dp top, card → heading is
                        // 16, as search bar → year line → card.
                        val ask = Chapters.due() // chapters v1
                        if (ask != null) ix.item("chapter") { ChapterAsk(ask, Modifier.padding(top = 12.dp, bottom = 4.dp)) } else // chapters v1
                        ix.item("spotlight") { SpotlightCard(Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                    }
                    if (searching) ix.item("result") { ResultLine(shown.size, diary.size, if (diary.size == 1) "watch" else "watches", DIARY_INSET) }
                    if (shown.isEmpty()) return@LazyColumn
                    // Spacing at the top (0.94.28): search field → year line → card or first heading 16 dp, edge to the text's line box
                    // (the year line pads 8 above, 4 below; the card 12 above, 4 below; the first heading 12 above), so card → first
                    // heading is 16 too (0.94.30, the owner; was 12). 20 above a heading after rows.
                    var first = !searching
                    // By rating the headings are the ranking: no month, no month's best.
                    val best = if (sort == DiarySort.DATE) bests else emptySet()
                    fun group(label: String, mark: String, ws: List<Watch>) {
                        if (diaryGroup(ix, label, mark, ws, best, first, byDate = sort == DiarySort.DATE, ranks = ranks)) first = false
                    }
                    // In-progress shows live in Watchlist → Shows (0.80): the Diary is only what you finished.
                    if (sort == DiarySort.DATE) {
                        groups.forEach { (label, ws) -> group(label, shortMark(label, ws), ws) }
                    } else {
                        (if (searching) groups else bestFirst(groups, ranks)).forEach { (label, ws) -> group(label, ratingMark(ws.first(), headline), ws) }
                    }
                    if (!searching) ix.item("end") {
                        val distinct = remember(shown) { shown.mapNotNull { Store.title(it.titleId) }.distinctBy { it.id } }
                        EndCount(distinct.count { it.kind == Kind.MOVIE }, distinct.count { it.kind == Kind.TV }, DIARY_INSET)
                    }
                }
                FastScroller(list, { marks.marks.at(it) }, clearTop = under + QuickBarSpace)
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
            // chapters v1: this action. The first and last film you tick are its ends.
            SelectAction("Chapter", Icons.Rounded.AutoStories) {
                val days = ids.mapNotNull { Store.watch(it) }.filter { it.dated }.map { it.day }
                Select.end()
                nav.open(Route.ChapterEdit(from = days.min(), to = days.max()))
            }.takeIf { ids.count { Store.watch(it)?.dated == true } >= 2 },
            SelectAction("Delete", Icons.Rounded.Delete) { confirm = true }.takeIf { ids.isNotEmpty() },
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

/** How many of your best have a larger name by rating: always this few, however long the diary, once there are over twice as many. */
private const val TOP = 5

/** By rating, each rated watch's place, best first; equal scores newest first, as in the list. */
internal fun ratingRanks(diary: List<Watch>, headline: String?): Map<String, Int> =
    groupByRating(diary.filter { !it.watching && headline != null && it.scores[headline] != null }, headline)
        .flatMap { it.second }.withIndex().associate { (i, w) -> w.id to i + 1 }

/** By rating, your best [TOP] under a heading of their own, out of their bands, once there are over twice as many. */
internal fun bestFirst(groups: List<Pair<String, List<Watch>>>, ranks: Map<String, Int>): List<Pair<String, List<Watch>>> {
    if (ranks.size <= TOP * 2) return groups
    fun best(w: Watch) = (ranks[w.id] ?: Int.MAX_VALUE) <= TOP
    return listOf(BEST to groups.flatMap { it.second }.filter(::best)) +
        groups.map { (label, ws) -> label to ws.filterNot(::best) }.filter { it.second.isNotEmpty() }
}

private const val BEST = "Your best five"

/** The scrollbar's bubble by rating: the score you're at, "7.4". */
private fun ratingMark(w: Watch, headline: String?): String = headline?.let { w.scores[it] }?.let(Scores::text) ?: Band.NONE.label

/**
 * One heading's worth of the diary. Rows sit on the page, no cards (1.1.0), one list item each so a month of
 * fifty watches scrolls as smoothly as one of five.
 */
private fun diaryGroup(
    ix: Indexer, label: String, mark: String, list: List<Watch>, best: Set<String>, first: Boolean = false,
    byDate: Boolean = true,
    /** By rating: each watch's place in the whole diary ([ratingRanks]). */
    ranks: Map<String, Int> = emptyMap(),
): Boolean {
    val rows = list.mapNotNull { w -> Store.title(w.titleId)?.let { it to w } }
    if (rows.isEmpty()) return false
    ix.header("h:$label", mark) { GroupHeading(label, top = if (first) 14.dp else 28.dp, start = DIARY_INSET) }
    val headline = Store.settings.headline?.id
    rows.forEachIndexed { i, (t, w) ->
        if (!byDate && i > 0) ratingMark(w, headline).let { if (it != ratingMark(rows[i - 1].second, headline)) ix.mark(it) }
        ix.item("$label:" + w.id) {
            val nav = LocalNav.current
            // Two watches on one day share its number: the line runs on past the second.
            val again = byDate && i > 0 && w.dated && rows[i - 1].second.let { it.dated && it.day == w.day }
            // The line is time, so by rating there is none, and no date: the day's place holds the film's rank.
            val rank = ranks[w.id]
            val rail = if (byDate) Rail(railDay(w), again, up = i > 0, down = i < rows.lastIndex) else Rail(rank?.toString(), again = false, up = false, down = false, top = rank != null && rank <= TOP && ranks.size > TOP * 2)
            ListRow(t, w, rail, w.id in best, above = rows.getOrNull(i - 1)?.second?.id, below = rows.getOrNull(i + 1)?.second?.id) { nav.open(Route.Entry(w.id)) }
        }
    }
    return true
}

/** A group's heading, as on every Group in the family, on the page colour so rows pass cleanly under it. */
@androidx.compose.runtime.Composable
internal fun GroupHeading(label: String, top: Dp, start: Dp) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = start, end = start, top = top, bottom = 6.dp)) {
        Text(label, style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFont, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, letterSpacing = (-0.4).sp), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

/** The room above and below a row, and its ends' distance from the 16 dp page margin: 24 dp from the screen's edge (the
 *  owner: flush with the title was "just not enough"), with touch and selection reaching into those 8 dp. */
private val DIARY_PAD = 12.dp
internal val DIARY_INSET = 8.dp
private val DIARY_CORNER = 16.dp
internal val DIARY_SHAPE = RoundedCornerShape(DIARY_CORNER)
/** The timeline's width, and the gap its line leaves around a day; then the space before the name. */
internal val RAIL = 30.dp
internal val RAIL_SPACE = 14.dp
private val RAIL_GAP = 14.dp
/** A quiet [ScorePill]'s width: the column the scores keep at a row's end. */
private val SCORE_WIDTH = 40.dp

/** A row's place on the timeline: its day, whether the row over it already says that day
 *  ([again]: then this one doesn't), and if the line goes on either way. By rating, its rank and no line; the first few
 *  ([top]) have a larger name. Off the Diary, where no heading says the month, [month] and [year] go under the day. */
internal data class Rail(val day: String?, val again: Boolean, val up: Boolean, val down: Boolean, val top: Boolean = false, val month: String? = null, val year: String? = null)

/** A day that says its month too, and its year once that's past: for a Diary row on another page. */
internal fun fullRail(w: Watch, up: Boolean = false, down: Boolean = false, today: LocalDate = LocalDate.now()): Rail = when {
    w.dated -> Rail(railDay(w), false, up, down, month = w.date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3), year = "${w.date.year}".takeIf { w.date.year != today.year })
    w.precision == Precision.YEAR -> Rail(null, false, up, down, year = "${w.date.year}")
    else -> Rail(null, false, up, down)
}

/** What one watch is called on its own film's or show's page: "First watch", "Rewatch"; "Season 1", "Watching S2", "Whole show". */
internal fun watchName(t: Title, w: Watch, rewatch: Boolean): String {
    if (t.kind != Kind.TV) return if (rewatch) "Rewatch" else "First watch"
    val part = Shows.part(w, t)
    val said = if (w.seasons.size == 1 && part.isNotBlank()) "Season ${w.seasons[0]}" else part.ifBlank { "Whole show" }
    return if (w.watching) (if (w.stoppedAt != null) "Stopped" else "Watching") + part.ifBlank { null }?.let { " $it" }.orEmpty() else said + if (rewatch) " ↺" else ""
}

/** What the timeline says for a watch: its day, under the month's heading. Nothing when the day isn't known. */
internal fun railDay(w: Watch): String? = if (w.dated) w.date.dayOfMonth.toString() else null

/**
 * The Diary's row, its only one (1.1.0, the owner's pick): the day on a thin timeline, the name, and under it a small film
 * or TV mark, the release year and what you said ([SaidLine]); your score in a quiet pill at the end, nothing when
 * unrated. No cards, no posters (the Watchlist is the posters). Names in the sans, dates, counts and scores in [MonoFont].
 */
@androidx.compose.runtime.Composable
private fun ListRow(t: Title, w: Watch, rail: Rail, best: Boolean, /** The watches over and under this one, under the same heading. */ above: String?, below: String?, onClick: () -> Unit) {
    // Long-press leaves the row as it is, dims the rest and puts the actions under it ([PeekAnchor.ROW]).
    val nav = LocalNav.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val anchor = rememberLiftAnchor()
    val key = "d:" + w.id
    val lifted = nav.isLifted(key)
    val page = MaterialTheme.colorScheme.surface
    // 0.94.37: while selecting, a tap ticks the row; long-press still lifts it, as ever.
    val selected = Select.state(SELECT_DIARY, "d:" + w.id)
    // Ticked rows that touch are one block (1.1.1): round only at its ends, a hairline between them, as in the Mac's Finder.
    val joinsAbove = selected == true && above != null && Select.state(SELECT_DIARY, "d:$above") == true
    val joinsBelow = selected == true && below != null && Select.state(SELECT_DIARY, "d:$below") == true
    val shape = blockShape(joinsAbove, joinsBelow)
    val corners = rememberCorners(shape)
    val tap = if (selected != null) ({ Select.toggle("d:" + w.id) }) else onClick
    ListRowContent(t, w, rail, shape, best, tap, Modifier.liftAnchor(anchor, lifted).liftDrag(nav, key, anchor), onLongClick = {
        nav.lift(haptics, PeekSpec(key, t, anchor.rect, LiftShape(corners, corners), 1f, diaryPeek(nav, t, w), onClick, PeekAnchor.ROW, start = DIARY_INSET + RAIL + RAIL_SPACE) { open ->
            // The same row, drawn over the dim; only the line to its neighbours fades with them.
            val l = LocalLiftProgress.current
            ListRowContent(t, w, rail, androidx.compose.ui.graphics.RectangleShape, best, open, Modifier, null, color = dimmedPage(page, l), selected = selected, line = 1f - l)
        })
    }, selected = selected, hairline = joinsBelow)
}

/** [DIARY_SHAPE] with the ends that touch another ticked row squared off. Never a bouncy spring: a corner can't be under 0. */
@Composable
private fun blockShape(joinsAbove: Boolean, joinsBelow: Boolean): androidx.compose.ui.graphics.Shape {
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Dp>()
    val top by androidx.compose.animation.core.animateDpAsState(if (joinsAbove) 0.dp else DIARY_CORNER, spec, label = "top corners")
    val bottom by androidx.compose.animation.core.animateDpAsState(if (joinsBelow) 0.dp else DIARY_CORNER, spec, label = "bottom corners")
    val t = top.coerceAtLeast(0.dp)
    val b = bottom.coerceAtLeast(0.dp)
    return RoundedCornerShape(topStart = t, topEnd = t, bottomEnd = b, bottomStart = b)
}

@androidx.compose.runtime.Composable
internal fun ListRowContent(t: Title, w: Watch, rail: Rail, shape: androidx.compose.ui.graphics.Shape, best: Boolean, onClick: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)?, color: androidx.compose.ui.graphics.Color? = null, selected: Boolean? = null, /** How much of the timeline's line shows. */ line: Float = 1f, /** On its own title's page: which watch it was, not the film again. */ own: Boolean = false, /** A line under it, to the next row of the same selected block. */ hairline: Boolean = false) {
    val part = if (t.kind == Kind.TV && !own) Shows.part(w, t).ifBlank { null } else null
    val scheme = MaterialTheme.colorScheme
    val hair = scheme.onSurface.copy(alpha = 0.14f * line)
    val between = scheme.onSurface.copy(alpha = 0.10f)
    val medium = androidx.compose.ui.text.font.FontWeight.Medium
    Pill(
        onClick, modifier, shape, onLongClick,
        color = selectedRow(selected) ?: color ?: scheme.surface,
        padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth()
                // The timeline, from row to row: the full height, but for a gap around the day.
                .drawBehind {
                    val x = (DIARY_INSET + RAIL / 2).toPx()
                    val gap = if ((rail.day == null && rail.year == null || rail.again) && selected == null) 0f else (RAIL_GAP + (if (rail.month != null) 6.dp else 0.dp) + (if (rail.month != null && rail.year != null) 6.dp else 0.dp)).toPx()
                    val mid = size.height / 2f
                    if (rail.up) drawLine(hair, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, mid - gap), 1.dp.toPx())
                    if (rail.down) drawLine(hair, androidx.compose.ui.geometry.Offset(x, mid + gap), androidx.compose.ui.geometry.Offset(x, size.height), 1.dp.toPx())
                    // Under the words only, clear of the timeline and the scores, and as long on an unrated row.
                    if (hairline) {
                        val y = size.height - 0.5.dp.toPx()
                        val end = size.width - (DIARY_INSET + SCORE_WIDTH * fontScale.coerceAtLeast(1f) + 8.dp).toPx()
                        drawLine(between, androidx.compose.ui.geometry.Offset((DIARY_INSET + RAIL + RAIL_SPACE).toPx(), y), androidx.compose.ui.geometry.Offset(end, y), 1.dp.toPx())
                    }
                }
                .padding(horizontal = DIARY_INSET, vertical = DIARY_PAD),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = RAIL_SPACE).width(RAIL), horizontalAlignment = Alignment.CenterHorizontally) {
                if (selected != null) {
                    // While selecting, a tick or an empty ring takes the day's place.
                    Box(
                        Modifier.size(22.dp).then(if (selected) Modifier.background(Accent.fill, CircleShape) else Modifier.border(1.5.dp, scheme.onSurfaceVariant, CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) { if (selected) Icon(Icons.Rounded.Check, "Selected", tint = Accent.onFill, modifier = Modifier.size(15.dp)) }
                } else if (!rail.again) {
                    DayMark(rail)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(if (own) watchName(t, w, w.id in Store.rewatchIds()) else t.name + if (w.id in Store.rewatchIds()) " ↺" else "")
                        // Part of a show: "S2", muted, on the name's last line (no-break spaces).
                        if (part != null) {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
                            append("\u00A0\u00A0$part")
                            pop()
                        }
                    },
                    // A long name takes a second line: its end is often the part that tells it apart, as in Harry Potter.
                    // Broken evenly, "Harry Potter and the / Prisoner of Azkaban", not with one word left over.
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = if (rail.top) 20.sp else 16.sp, lineHeight = if (rail.top) 25.sp else 21.sp, fontWeight = medium, letterSpacing = 0.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                SaidLine(t, w, own)
            }
            Store.settings.headlineOf(w)?.let { s ->
                Spacer(Modifier.width(8.dp))
                ScorePill(Scores.text(s), tenths = s, best = best, quiet = true)
            }
        }
    }
}

/** A day on the timeline, in [MonoFont]: the number, then its month and year where nothing above says them. */
@Composable
internal fun DayMark(rail: Rail) {
    val scheme = MaterialTheme.colorScheme
    val digits = rowSub().copy(fontFamily = MonoFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, letterSpacing = (-0.2).sp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        rail.day?.let { Text(it, style = digits.copy(fontSize = if (it.length > 3) 12.sp else 15.sp), color = scheme.onSurface.copy(alpha = 0.8f), maxLines = 1, softWrap = false) }
        listOfNotNull(rail.month, rail.year).forEach {
            Text(it, style = digits.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * A row's quiet line: a film or TV mark (always one of the two, so neither reads as the usual kind), the release year,
 * then a mic and how many voice notes, or a pen when you only typed. Read out in words ([saidLine]).
 */
@androidx.compose.runtime.Composable
private fun SaidLine(t: Title, w: Watch, own: Boolean = false) {
    val c = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    val style = rowSub().copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp, lineHeight = 19.sp)
    val at = if (own && w.watching) Shows.progress(w).let { p -> p.episode?.let { "E$it" + (Shows.episodesIn(t, p.season)?.let { n -> " of $n" } ?: "") } } else null
    val typed = w.thoughts.isNotBlank() || w.why.isNotBlank()
    if (own && at == null && w.memos.isEmpty() && !typed) return
    val words = if (own) listOfNotNull(at, saidLine(t, w).substringAfter(", ", "").ifBlank { null }).joinToString(", ") else saidLine(t, w)
    androidx.compose.foundation.layout.Row(
        Modifier.padding(top = 3.dp).clearAndSetSemantics { contentDescription = words },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!own) Icon(if (t.kind == Kind.TV) Icons.Outlined.Tv else Icons.Outlined.Movie, null, tint = c, modifier = Modifier.size(14.dp))
        if (at != null) Text(at, style = style, color = c, maxLines = 1)
        val gap = if (own && at == null) 0.dp else 10.dp
        if (!own) t.year?.let { Text("$it", style = style, color = c, maxLines = 1, modifier = Modifier.padding(start = 5.dp)) }
        if (w.memos.isNotEmpty()) {
            Icon(Icons.Outlined.Mic, null, tint = c, modifier = Modifier.padding(start = gap).size(14.dp))
            Text("${w.memos.size}", style = style, color = c, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
        } else if (typed) {
            Icon(Icons.Outlined.Edit, null, tint = c, modifier = Modifier.padding(start = gap).size(13.dp))
        }
    }
}

/**
 * The Diary's long-press menu: Story · Edit · Select. The row over it says the rest. Select starts selecting with this one
 * ticked, or ticks it too when you already are; Delete is in the bar that comes with it, and on the entry's page.
 */
private fun diaryPeek(nav: Nav, t: Title, w: Watch): PeekContent = PeekContent(
    actions = listOf(
        PeekAction("Story", opens = true) { nav.open(Route.Story(w.id)) },
        PeekAction("Edit", opens = true) { nav.open(Route.Log(t.id, w.id)) },
        // A rewatch is logged from the title page.
        PeekAction(if (Select.state(SELECT_DIARY, "d:" + w.id) == true) "Unselect" else "Select") {
            if (!Select.on(SELECT_DIARY)) Select.start(SELECT_DIARY)
            Select.toggle("d:" + w.id)
        },
    ),
)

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

/**
 * A row's quiet line in words, for a screen reader: "Film, 2014, 2 voice notes", or "written" when you only typed. How
 * much you said, never the words themselves (CLAUDE.md, rule 4).
 */
internal fun saidLine(t: Title, w: Watch): String = listOfNotNull(
    if (t.kind == Kind.TV) "Show" else "Film",
    t.year?.toString(),
    when {
        w.memos.isNotEmpty() -> if (w.memos.size == 1) "1 voice note" else "${w.memos.size} voice notes"
        w.thoughts.isNotBlank() || w.why.isNotBlank() -> "written"
        else -> null
    },
).joinToString(", ")

/** The least a month's best can score (tenths). */
private const val BEST_FROM = 70

/**
 * The best-scored watch of each month, by id (1.1.0, the owner's pick: a month of 7s was all grey and still needs "some
 * kind of anchor" in coral). A best needs something to beat and to be good: two different titles scored that month, and
 * at least 7.0. Equal bests all count. Only finished, rated watches with a real date.
 */
internal fun monthBest(diary: List<Watch>, headline: String?): Set<String> =
    if (headline == null) emptySet()
    else diary.filter { !it.watching && it.precision == Precision.DAY && it.scores[headline] != null }
        .groupBy { it.date.year to it.date.monthValue }.values
        .flatMapTo(HashSet()) { ws ->
            val top = ws.maxOf { it.scores.getValue(headline) }
            if (top < BEST_FROM || ws.distinctBy { it.titleId }.size < 2) emptyList()
            else ws.filter { it.scores[headline] == top }.map { it.id }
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
