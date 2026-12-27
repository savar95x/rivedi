package dev.savar.rivedi

import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

/**
 * Time you have (0.41: three plain choices instead of five stops). A film fits by its runtime; one without a runtime
 * drops out once you pick. Shows go by [EpisodeFit] instead (0.94.18).
 */
enum class TimeFit(val label: String) {
    ANY("Any length"), UNDER_2H("Under 2h"), TWO_TO_3H("2–3h"), OVER_3H("Over 3h");

    fun fits(minutes: Int?): Boolean = when (this) {
        ANY -> true
        UNDER_2H -> minutes != null && minutes in 1 until 120
        TWO_TO_3H -> minutes != null && minutes in 120..180
        OVER_3H -> minutes != null && minutes > 180
    }
}

/**
 * A show's episode length (0.94.18, the owner's ask: shows come in about two lengths). Fits by `Title.runtime`, the
 * average episode (TVmaze): under 40 minutes is about half an hour, 40 and over about an hour. A show without a
 * runtime drops out once you pick, as a film does.
 */
enum class EpisodeFit(val label: String) {
    // 0.94.30, the owner: "~30m" / "~1h" say "about" without the words.
    ANY("Any length"), HALF("~30m"), HOUR("~1h");

    fun fits(minutes: Int?): Boolean = when (this) {
        ANY -> true
        HALF -> minutes != null && minutes in 1 until 40
        HOUR -> minutes != null && minutes >= 40
    }
}

/**
 * Tonight's choices, kept while the app is open (not across launches: Tonight starts fresh). Since 0.41 (the
 * owner's trim) that's all there is: time, films or shows, moods, and the search. No views, sorts, years, seen
 * filter or score bands: the stage runs in your order, and Shuffle spins it.
 */
/** Which titles Tonight picks from (0.47): unseen (the default, every time), seen ones for a rewatch, or both. */
enum class Pool(val label: String) { UNSEEN("Unseen"), SEEN("Seen"), BOTH("Both") }

object ExplorePrefs {
    var query by mutableStateOf("")
    /** Not remembered: Tonight opens on Unseen every time, because finding something new is still the main job. */
    var pool by mutableStateOf(Pool.UNSEEN)
    /**
     * Films or shows (0.76: no "both"). 0.94.18, the owner's call: Tonight opens on the list you came from, the
     * Watchlist's Films or Shows ([opened]); Reset goes back to it.
     */
    var kind by mutableStateOf(Kind.MOVIE)
    /** The kind Tonight opened on: Reset's films-or-shows. */
    var openedKind by mutableStateOf(Kind.MOVIE)
    var genres by mutableStateOf<Set<String>>(emptySet())
    var time by mutableStateOf(TimeFit.ANY)
    /** Episode length, for shows (0.94.18). */
    var episode by mutableStateOf(EpisodeFit.ANY)
    fun reset() { query = ""; kind = openedKind; genres = emptySet(); time = TimeFit.ANY; episode = EpisodeFit.ANY; pool = Pool.UNSEEN }
    /**
     * Tonight opening: unseen, on films or shows. [fit]: the length the Watchlist's question was about
     * ([TonightAsk], "Something short tonight?"), undone the next time it opens without one.
     */
    fun opened(from: Kind = Kind.MOVIE, fit: TimeFit = TimeFit.ANY) {
        pool = Pool.UNSEEN; kind = from; openedKind = from
        if (fit != TimeFit.ANY || lent) time = fit
        lent = fit != TimeFit.ANY
    }
    private var lent = false
}

/**
 * One title in Tonight: whether it's seen, its headline score from the latest watch that has one, and its latest
 * finished watch (for "last watched").
 */
internal data class Found(
    val title: Title,
    val seen: Boolean,
    val score: Int?,
    val last: Watch? = null,
    /** A show you're watching (0.76): the episode up next, and its watch (for the progress page). */
    val next: Shows.Progress? = null,
    val watchId: String? = null,
)

/**
 * Your library: everything on the watchlist and everything you've logged, nothing from the internet. A title counts
 * as seen once it has a finished watch (one still "watching" doesn't). Unseen first in watchlist order (pinned at the
 * top), then seen by score, best first.
 */
internal fun library(titles: Collection<Title>, diary: List<Watch>, headline: String?): List<Found> {
    val byTitle = diary.groupBy { it.titleId }
    return titles.asSequence().filter { !it.gone && (it.onWatchlist || byTitle.containsKey(it.id)) }.map { t ->
        val ws = byTitle[t.id].orEmpty()
        val score = headline?.let { h -> ws.firstNotNullOfOrNull { it.scores[h] } } // the diary comes newest first
        // A show on the Watching shelf (0.76) is up next, not seen, even with earlier seasons finished.
        val on = if (t.kind == Kind.TV) ws.firstOrNull { Shows.onShelf(it) } else null
        Found(
            t, on == null && ws.any { !it.watching }, score, ws.firstOrNull { !it.watching },
            next = on?.let { Shows.next(t, Shows.progress(it)) }, watchId = on?.id,
        )
    }.sortedWith(
        compareBy<Found> { it.seen }
            .thenByDescending { if (it.seen) -1L else it.title.pinnedAt ?: -1L }
            .thenByDescending { if (it.seen) it.score ?: -1 else 0 }
            .thenByDescending { if (it.seen) 0L else it.title.watchlistAt ?: 0L }
            .thenBy { it.title.name.lowercase() },
    ).toList()
}

/** What Tonight chooses from (0.41): unseen only, in your order (pinned first). */
internal fun unseen(all: List<Found>): List<Found> = all.filter { !it.seen }

/**
 * The pool for [pool] (0.47). Unseen: your order, pinned first. Seen: your diary's titles by your score, highest
 * first. Both: the same, seen by score first, then unseen in your order. A title you're still watching is unseen.
 */
internal fun pooled(all: List<Found>, pool: Pool): List<Found> = when (pool) {
    Pool.UNSEEN -> all.filter { !it.seen }
    Pool.SEEN -> all.filter { it.seen }.sortedByDescending { it.score ?: -1 }
    Pool.BOTH -> all.filter { it.seen }.sortedByDescending { it.score ?: -1 } + all.filter { !it.seen }
}

/**
 * Tonight's narrowing: films or shows (null: both), any of the picked moods, what fits the time, and the search.
 * What isn't out yet stays out (0.76), films and shows alike. With shows, the ones you're watching come first, at
 * their next episode, then the rest.
 */
internal fun explore(
    all: List<Found>,
    genres: Set<String>,
    time: TimeFit = TimeFit.ANY,
    query: String = "",
    kind: Kind? = null,
    episode: EpisodeFit = EpisodeFit.ANY,
    today: java.time.LocalDate = java.time.LocalDate.now(),
): List<Found> {
    val q = Query(query)
    val out = all.filter { f ->
        val t = f.title
        (kind == null || t.kind == kind) &&
            (f.seen || f.next != null || t.isOut(today)) &&
            (genres.isEmpty() || Genres.of(t).any { it in genres }) &&
            (t.kind == Kind.TV || time.fits(t.runtime)) &&
            (t.kind != Kind.TV || episode.fits(t.runtime)) &&
            (q.blank || q.hits(haystack(titleText(t))))
    }
    return if (kind == Kind.TV) out.filter { it.next != null } + out.filter { it.next == null } else out
}

/**
 * The mood tiles, biggest first (0.43, the owner's spec). Each is covered by the "purest" title of yours for that
 * genre: one where it's the first-listed genre, then the one with the fewest other genres. A title only fits a mood
 * if that's its first genre or it has at most one other; an Animation title never fronts a non-Animation mood unless
 * nothing else fits. Covers are dealt scarcest mood first so tiles get different titles where they can (0.41); a
 * mood repeats a poster only when all its fitting titles are taken, and one with no fitting title at all gets
 * [Mood.cover] null and shows a plain colour tile with an icon.
 */
internal fun moods(side: List<Found>): List<Mood> {
    val titles = side.map { it.title }
    val gs = titles.associate { it.id to Genres.of(it) }
    val groups = titles.flatMap { t -> gs.getValue(t.id).map { it to t } }.groupBy({ it.first }, { it.second })
    fun fits(t: Title, g: String): Boolean = gs.getValue(t.id).let { it.firstOrNull() == g || it.size <= 2 }
    val candidates = groups.mapValues { (g, ts) ->
        val ok = ts.filter { it.poster.isNotBlank() && fits(it, g) }
        val pool = if (g == ANIMATION) ok else ok.filter { ANIMATION !in gs.getValue(it.id) }.ifEmpty { ok }
        // Stable: equally pure titles keep your order (pinned first, then most recently added).
        pool.sortedWith(compareBy<Title> { if (gs.getValue(it.id).firstOrNull() == g) 0 else 1 }.thenBy { gs.getValue(it.id).size })
    }
    val used = HashSet<String>()
    val covers = HashMap<String, Title?>()
    candidates.entries.sortedWith(compareBy<Map.Entry<String, List<Title>>> { it.value.size }.thenBy { it.key }).forEach { (g, c) ->
        // An unused fitting title first; if every fitting one already fronts another mood, the purest repeats
        // (it still fits well). Only a mood with nothing fitting at all gets the plain tile.
        val pick = c.firstOrNull { it.id !in used } ?: c.firstOrNull()
        if (pick != null) used += pick.id
        covers[g] = pick
    }
    return groups.map { (g, ts) -> Mood(g, ts.size, covers[g]) }.sortedWith(compareByDescending<Mood> { it.count }.thenBy { it.genre })
}

private const val ANIMATION = "Animation"

/** The icon on a mood tile without a fitting poster. */
internal fun moodIcon(genre: String): androidx.compose.ui.graphics.vector.ImageVector = when (genre) {
    "Action" -> Icons.Rounded.LocalFireDepartment
    "Adventure" -> Icons.Rounded.Explore
    "Animation" -> Icons.Rounded.Animation
    "Comedy" -> Icons.Rounded.SentimentVerySatisfied
    "Crime" -> Icons.Rounded.Fingerprint
    "Documentary" -> Icons.Rounded.Videocam
    "Drama" -> Icons.Rounded.TheaterComedy
    "Family" -> Icons.Rounded.FamilyRestroom
    "Fantasy" -> Icons.Rounded.AutoAwesome
    "History" -> Icons.Rounded.HistoryEdu
    "Horror" -> Icons.Rounded.NightsStay
    "Music" -> Icons.Rounded.MusicNote
    "Mystery" -> Icons.Rounded.Search
    "Romance" -> Icons.Rounded.Favorite
    "Sci-fi" -> Icons.Rounded.RocketLaunch
    "Sport" -> Icons.Rounded.SportsSoccer
    "Thriller" -> Icons.Rounded.Bolt
    "War" -> Icons.Rounded.MilitaryTech
    "Western" -> Icons.Rounded.Landscape
    else -> Icons.Rounded.Movie
}

/**
 * The faintest tick the phone can make: the vibrator's "low tick" primitive at a quarter strength where it has one
 * (Android 12+, most recent phones), played as touch feedback so the system's touch-haptics switch still applies;
 * otherwise the platform's lightest view haptic.
 */
private class Tick(private val view: android.view.View) {
    private val vibrator: android.os.Vibrator? =
        if (android.os.Build.VERSION.SDK_INT >= 31) view.context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator else null
    private val low = android.os.Build.VERSION.SDK_INT >= 31 &&
        vibrator?.areAllPrimitivesSupported(android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK) == true

    operator fun invoke() {
        val v = vibrator
        if (low && v != null && android.os.Build.VERSION.SDK_INT >= 31) {
            val effect = android.os.VibrationEffect.startComposition()
                .addPrimitive(android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.25f)
                .compose()
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect)
            }
        } else {
            view.performHapticFeedback(
                if (android.os.Build.VERSION.SDK_INT >= 27) android.view.HapticFeedbackConstants.TEXT_HANDLE_MOVE else android.view.HapticFeedbackConstants.CLOCK_TICK,
            )
        }
    }
}

/**
 * Tonight: your unseen titles as a stage. One poster in the spotlight with the rest revolving to either side like
 * a cylinder; pick how long you have, films or shows, and a mood or two, and the stage reloads. Shuffle spins it.
 */
@Composable
fun ExploreScreen() {
    val nav = LocalNav.current
    val diary = Store.diary()
    val headline = Store.settings.headline?.id
    val p = ExplorePrefs
    val lib = remember(Store.titles, diary, headline) { library(Store.titles.values, diary, headline) }
    val all = remember(lib, p.pool) { pooled(lib, p.pool) }
    val time = if (p.kind == Kind.TV) TimeFit.ANY else p.time
    val episode = if (p.kind == Kind.TV) p.episode else EpisodeFit.ANY
    // The tiles follow films-or-shows and the time, so they never promise what can't show.
    val side = remember(all, p.kind, time, episode) { explore(all, emptySet(), time, kind = p.kind, episode = episode) }
    val moodList = remember(side) { moods(side) }
    // Everything the choices leave. No search here since 0.51: Tonight is for choosing by mood, time and seen or
    // unseen; finding a title by name is the Watchlist's job.
    val shown = remember(all, p.kind, p.genres, time, episode) { explore(all, p.genres, time, "", p.kind, episode = episode) }

    // A page of its own since 0.42, opened from the Watchlist's Tonight button (a mode of the tab in 0.38–0.41).
    val list = rememberKeptListState("tonight")
    // Where the stage was, for when you come back from a title (1.1.0): kept here, by the title itself, so it holds even
    // if the list has changed meanwhile. Different choices start at their first title.
    val choice = "${p.kind} ${p.pool} ${p.time} ${p.episode} ${p.genres.sorted()}"
    val spot = androidx.compose.runtime.saveable.rememberSaveable(saver = StageSpot.Saver) { StageSpot() }
    Page("Tonight", onBack = { nav.back() }, serif = true, actions = {
        if (lib.isNotEmpty()) { TonightOptions(); Spacer(Modifier.width(8.dp)) }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            if (lib.isEmpty()) {
                item("empty") {
                    Empty(
                        Icons.Rounded.Explore,
                        "Nothing to choose from yet",
                        "What you add to your watchlist lands here, to pick from by mood and by how long you have.",
                        null, {},
                    )
                }
                return@LazyColumn
            }
            item("stage") { Stage(shown, spot, choice) }
            if (moodList.isNotEmpty()) {
                item("moods-head") {
                    Row(Modifier.fillMaxWidth().padding(start = CONTENT_INSET, top = 16.dp, bottom = 8.dp).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Mood", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        AnimatedVisibility(p.genres.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                            TextButton(onClick = { p.genres = emptySet() }) { Text("Clear") }
                        }
                    }
                }
                item("moods") {
                    LazyRow(
                        Modifier.bleed(16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(moodList, key = { it.genre }) { m ->
                            MoodTile(m, selected = m.genre in p.genres, dimmed = p.genres.isNotEmpty() && m.genre !in p.genres, modifier = Modifier.animateItem()) {
                                p.genres = if (m.genre in p.genres) p.genres - m.genre else p.genres + m.genre
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What Tonight picks from, in the menu the Diary and the Watchlist have at the end of their search bar (1.1.0, the
 * owner: "in watchlist we have the films and shows thing in one manner, and then in tonight we have it in separate
 * manner"): Films or Shows on top, as there, then the time you have, then unseen or seen. The coral dot says it leaves
 * something out.
 */
@Composable
private fun TonightOptions() {
    val p = ExplorePrefs
    val tv = p.kind == Kind.TV
    val time = if (tv) p.episode.label.takeIf { p.episode != EpisodeFit.ANY } else p.time.label.takeIf { p.time != TimeFit.ANY }
    val picked = listOfNotNull(p.pool.label.takeIf { p.pool != Pool.UNSEEN }, time)
    OptionsButton((listOf("What to pick from", if (tv) "Shows" else "Films") + picked).joinToString(", "), marked = picked.isNotEmpty(), size = 22.dp) { close ->
        OptionsPanel(
            sorts = if (tv) EpisodeFit.entries.map { it.label } else TimeFit.entries.map { it.label },
            sort = if (tv) p.episode.ordinal else p.time.ordinal,
            onSort = { if (tv) p.episode = EpisodeFit.entries[it] else p.time = TimeFit.entries[it]; close() },
            views = Pool.entries.map { it.label }, view = p.pool.ordinal, onView = { p.pool = Pool.entries[it]; close() },
            kinds = listOf("Films", "Shows"), kind = if (tv) 1 else 0, onKind = { p.kind = if (it == 1) Kind.TV else Kind.MOVIE; close() },
        )
    }
}

@Composable
private fun Stage(shown: List<Found>, spot: StageSpot, choice: String) {
    val nav = LocalNav.current
    if (shown.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Nothing fits", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { ExplorePrefs.reset() }, modifier = Modifier.padding(top = 4.dp)) { Text("Reset") }
        }
        return
    }
    val n = shown.size
    // A new set of titles starts a fresh cylinder, at its first title.
    key(shown.map { it.title.id }) {
        // Two titles don't loop (0.31): on a cylinder the same other poster would sit on both sides.
        val looped = n > 2
        val at = remember { spot.find(choice, shown.map { it.title.id }) }
        val start = if (looped) (Int.MAX_VALUE / 2).let { it - it % n } + at else at
        // Not rememberPagerState: that restores its own page on the way back, which means nothing to a fresh [Reel].
        val pager = remember { androidx.compose.foundation.pager.PagerState(currentPage = start) { if (looped) Int.MAX_VALUE else n } }
        val scope = rememberCoroutineScope()
        val reel = remember { Reel(n) }
        // Where the next Shuffle lands, dealt ahead so the posters it runs past are loaded before it's pressed.
        var landing by remember { mutableStateOf(Random.nextInt(n)) }
        LaunchedEffect(pager) {
            snapshotFlow { reel.index(pager.currentPage) }.collect { spot.keep(choice, shown[it].title.id, it) }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        // Half size is plenty at speed and a quarter of the memory; each poster sharpens as it comes to rest.
        val passing = with(androidx.compose.ui.platform.LocalDensity.current) { STAGE_POSTER.roundToPx() / 2 }
        if (!androidx.compose.ui.platform.LocalInspectionMode.current) LaunchedEffect(landing) {
            snapshotFlow { pager.settledPage }.collectLatest { page ->
                reel.ahead(page, landing).forEach { i ->
                    val url = shown[i].title.poster
                    if (url.isNotBlank() && Images.anySize(url) == null) Images.load(ctx, url, passing)
                }
            }
        }
        val view = androidx.compose.ui.platform.LocalView.current
        val tick = remember(view) { Tick(view) }
        // The faintest tick the phone has, at most one every 90 ms (0.32: even SegmentFrequentTick was too strong for
        // the owner).
        LaunchedEffect(pager) {
            var last = 0L
            snapshotFlow { pager.currentPage }.drop(1).collect {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - last >= 90) {
                    tick()
                    last = now
                }
            }
        }
        // A swipe on the name turns the stage by one title, under the finger, as a swipe on the poster does (1.1.0, the
        // owner: 0.31–1.0.8 ran through a title every 6 dp, "it just goes through all of the movies"). Only sideways
        // drags count, so the page still scrolls up and down from here.
        val slide = Modifier.pointerInput(n, looped) {
            var from = 0
            var drag = 0f
            fun settle() {
                val to = nameTurn(from, drag, 24.dp.toPx(), if (looped) Int.MAX_VALUE else n)
                scope.launch { pager.animateScrollToPage(to) }
            }
            detectHorizontalDragGestures(
                onDragStart = { from = pager.currentPage; drag = 0f; scope.launch { pager.stopScroll() } },
                onDragEnd = { settle() },
                onDragCancel = { drag = 0f; settle() },
            ) { change, dx ->
                change.consume()
                // The stage follows, but never past the next title, however far the finger goes.
                val page = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat()
                val was = drag.coerceIn(-page, page)
                drag += dx
                pager.dispatchRawDelta(was - drag.coerceIn(-page, page))
            }
        }
        // A soft light behind the poster, in its own colours, blending into the next one's as you swipe (1.1.0). It's part
        // of the stage, so it scrolls with it and the rest of the page stays plain.
        val glows = remember(shown) { shown.map { f -> Glow.now(f.title).map { Glow.tone(it) } } }
        Column(Modifier.fillMaxWidth().drawBehind { stageGlow(pager, glows, reel) }.padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.bleed(16.dp)) {
                // 0.95.16, the owner's pick ("poster as light"): the spotlight is no wider than [STAGE_POSTER], so a
                // ~260 px Wikipedia poster is drawn at about 1.6x instead of 2.5x and stays sharp; the size lives in
                // the blurred backdrop behind it, where softness is the point.
                val w = STAGE_POSTER
                HorizontalPager(
                    state = pager,
                    pageSize = PageSize.Fixed(w),
                    contentPadding = PaddingValues(horizontal = (maxWidth - w) / 2),
                    beyondViewportPageCount = 2,
                    // A fling can carry the cylinder several posters, not just one (0.33: more sensitive).
                    flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                        state = pager,
                        pagerSnapDistance = androidx.compose.foundation.pager.PagerSnapDistance.atMost(if (looped) 12 else n),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) { page ->
                    val f = shown[reel.index(page)]
                    Box(
                        Modifier.graphicsLayer {
                            val o = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
                            val a = abs(o)
                            // Turned away and pulled in toward the middle, like chambers going round. 0.95.16: the
                            // neighbours smaller and dimmer, so the sharp spotlight leads and they stay clear of it.
                            rotationY = o * 34f
                            scaleX = 1f - 0.22f * a.coerceAtMost(1.5f)
                            scaleY = scaleX
                            translationX = o * size.width * 0.05f
                            alpha = 1f - 0.6f * a.coerceAtMost(1.2f)
                            cameraDistance = 14f * density
                            // A soft shadow under the spotlight only, lifting it off the backdrop.
                            shadowElevation = 18.dp.toPx() * (1f - a.coerceAtMost(1f))
                            shape = RoundedCornerShape(STAGE_CORNER)
                            clip = false
                        },
                    ) {
                        Poster(
                            f.title, w, corner = STAGE_CORNER,
                            edge = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier.clip(RoundedCornerShape(STAGE_CORNER)).clickable {
                                if (page != pager.currentPage) scope.launch { pager.animateScrollToPage(page) }
                                else if (f.watchId != null) nav.open(Route.Progress(f.watchId))
                                else nav.open(Route.TitlePage(f.title.id))
                            },
                        )
                        // Seen titles wear your score (0.47), as the coral pill on posters (0.85).
                        if (f.seen && f.score != null) PillOn(PillSurface.POSTER) { ScorePill(Scores.text(f.score), Modifier.align(Alignment.TopEnd).padding(8.dp)) }
                    }
                }
            }
            val now = shown[reel.index(pager.currentPage)]
            // A crossfade, not AnimatedContent: no size animation, so nothing below jumps or overlaps mid-scrub.
            androidx.compose.animation.Crossfade(now, Modifier.then(if (n > 1) slide else Modifier), animationSpec = tween(180), label = "spotlight") { f ->
                // The title page's own order and type (1.1.0): genres in small spaced capitals, the name in the serif, then
                // the facts with a dot between. Every row keeps its height, so nothing below moves as the stage turns.
                Column(Modifier.fillMaxWidth().padding(top = 26.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        Genres.of(f.title).take(2).joinToString(" · ").uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.2.em, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        f.title.name,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = QuoteFont, fontSize = 34.sp, lineHeight = 40.sp),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                    )
                    Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                        DateLine(if (f.next != null) listOf("Up next", f.next.short) else listOfNotNull(Fmt.years(f.title, short = true), Fmt.length(f.title)).filter { it.isNotBlank() })
                    }
                    // The score is the pill on the poster; here, only when you last saw it.
                    if (f.seen) {
                        Text(
                            f.last?.takeIf { it.precision != Precision.UNKNOWN }?.let { "Last watched " + lastWatched(it) } ?: "Seen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                // A seen title's main action is a rewatch (0.47).
                if (now.seen) {
                    androidx.compose.material3.Button(onClick = { nav.open(Route.Log(now.title.id)) }) {
                        Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Log a rewatch")
                    }
                }
                FilledTonalButton(
                    onClick = {
                        // A real spin, always about as long (1.1.0: it used to run through the whole list, too fast
                        // to see), landing on any other title ([Reel]).
                        // Scrolled by distance, not animateScrollToPage: that jumps most of a long way and only animates
                        // the end, which looks like a cut, not a spin. Then settle exactly on a poster. Two titles
                        // don't loop: just turn to the other one.
                        if (!looped) scope.launch { pager.animateScrollToPage(1 - pager.currentPage) } else scope.launch {
                            val from = pager.currentPage
                            val target = reel.turn(from, landing)
                            val steps = target - from
                            landing = Random.nextInt(n)
                            val step = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
                            val left = steps * step - pager.currentPageOffsetFraction * step
                            pager.animateScrollBy(left, tween(1500, easing = FastOutSlowInEasing))
                            pager.animateScrollToPage(target)
                        }
                    },
                    enabled = n > 1,
                ) {
                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Shuffle")
                }
            }
        }
    }
}

/** Which title was in the spotlight, and under which choices (1.1.0). */
internal class StageSpot(private var choice: String = "", private var id: String = "", private var index: Int = 0) {
    fun keep(choice: String, id: String, index: Int) { this.choice = choice; this.id = id; this.index = index }

    /** Where to start among [ids]: the same title, else the one that took its place (you just logged it), else the first. */
    fun find(choice: String, ids: List<String>): Int = when {
        choice != this.choice -> 0
        id in ids -> ids.indexOf(id)
        else -> index.coerceIn(0, ids.lastIndex)
    }

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<StageSpot, Any>({ listOf(it.choice, it.id, it.index) }, { StageSpot(it[0] as String, it[1] as String, it[2] as Int) })
    }
}

/**
 * Which title each page of the stage shows (1.1.0): your list round and round, except that a Shuffle joins on another
 * stretch of it just out of sight, so a spin of [SPIN] posters can land on any title. Until then it ran through
 * everything on the way, up to 150 posters in two seconds, each gone before its picture had loaded.
 */
internal class Reel(private val n: Int) {
    private var seam by androidx.compose.runtime.mutableIntStateOf(Int.MAX_VALUE)
    private var before by androidx.compose.runtime.mutableIntStateOf(0)
    private var after by androidx.compose.runtime.mutableIntStateOf(0)

    private fun shift(page: Int) = if (page >= seam) after else before
    fun index(page: Int): Int = (Math.floorMod(page, n) + shift(page)) % n

    /** Where a spin to [to] ends: never on the title it starts from. */
    private fun end(page: Int, to: Int) = if (to == index(page)) (to + 1) % n else to

    /** Joins on the stretch that ends at title [to], and gives the page to stop on. */
    fun turn(page: Int, to: Int): Int {
        val end = end(page, to)
        val target = page + SPIN
        val here = shift(page)
        after = Math.floorMod(end - Math.floorMod(target, n), n)
        before = here
        seam = page + JOIN
        return target
    }

    /** The titles a flick or the next Shuffle will run past, nearest first. */
    fun ahead(page: Int, to: Int): List<Int> {
        val near = (0..12).flatMap { listOf(index(page + it), index(page - it)) }
        val end = end(page, to)
        val spin = (JOIN - SPIN..2).map { Math.floorMod(end + it, n) }
        return (near.take(6) + spin + near).distinct()
    }

    companion object {
        const val SPIN = 16
        /** Pages from the spotlight that are out of sight: two show on each side. */
        const val JOIN = 3
    }
}

/** The spotlight poster's width (0.95.16): about 1.6x a ~260 px Wikipedia file, the most it takes and stays sharp. */
private val STAGE_POSTER = 140.dp
private val STAGE_CORNER = 14.dp

/**
 * The light behind the spotlight (1.1.0): a round glow in the poster's colours, gone well before the page's edges. Until
 * then the whole page was coloured (the glow, then from 0.95.16 the blurred poster) on a layer of its own, which slid
 * apart from the page while the big title folded.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.stageGlow(pager: androidx.compose.foundation.pager.PagerState, glows: List<List<Color>>, reel: Reel) {
    if (glows.isEmpty()) return
    // Page and fraction kept apart (0.51): the looping pager sits near Int.MAX_VALUE / 2, where a Float can't hold
    // "page + fraction" (it rounds to multiples of 128), which pinned the glow to one title.
    val (i, f) = glowSpot(pager.currentPage, pager.currentPageOffsetFraction)
    val (main, second) = mixGlow(glows[reel.index(i)], glows[reel.index(i + 1)], f)
    val c = androidx.compose.ui.geometry.Offset(size.width / 2, 28.dp.toPx() + STAGE_POSTER.toPx() * 0.8f)
    val r = STAGE_LIGHT.toPx()
    fun light(color: Color, a: Float, at: androidx.compose.ui.geometry.Offset, radius: Float) =
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = a), 0.55f to color.copy(alpha = a * 0.4f), 1f to Color.Transparent, center = at, radius = radius), radius, at)
    // Flattened to end where the stage does: the list cuts it off there, and that showed as a line under the title.
    withTransform({ scale(1f, c.y / r, c) }) {
        light(main, GLOW_DARK * 1.3f, c, r)
        light(second, GLOW_DARK * 0.5f, c + androidx.compose.ui.geometry.Offset(r * 0.3f, r * 0.15f), r * 0.75f)
    }
}

/** How far the light reaches from the poster's middle. */
private val STAGE_LIGHT = 190.dp

/** Where the stage goes when a swipe of [drag] px on the name, begun on [from], ends: one title on or back, never more. */
internal fun nameTurn(from: Int, drag: Float, enough: Float, count: Int): Int =
    (if (drag <= -enough) from + 1 else if (drag >= enough) from - 1 else from).coerceIn(0, count - 1)

/** The page the glow comes from and how far toward the next: a negative offset is part-way from the one before. */
internal fun glowSpot(page: Int, offset: Float): Pair<Int, Float> = if (offset < 0f) (page - 1) to (1f + offset) else page to offset

/** A genre tile: its count, backed by one of its posters. */
internal data class Mood(val genre: String, val count: Int, val cover: Title?)

@Composable
private fun MoodTile(m: Mood, selected: Boolean, dimmed: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val grow by animateFloatAsState(if (selected) 1f else if (dimmed) 0.94f else 0.97f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "mood")
    val fade by animateFloatAsState(if (dimmed) 0.55f else 1f, label = "dim")
    val ring by animateDpAsState(if (selected) 2.dp else 0.dp, label = "ring")
    val ringColor by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "ringColor")
    val shape = RoundedCornerShape(STAGE_CORNER)
    Box(
        modifier
            .width(112.dp)
            .height(148.dp)
            .scale(grow)
            .graphicsLayer { alpha = fade }
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(ring, ringColor, shape)
            .clickable(onClick = onClick),
    ) {
        val plain = m.cover == null
        // No title fits the mood well: a plain neutral tile with the genre's icon, not a misleading poster (0.43).
        val tile = scheme.surfaceContainerHighest
        val onTile = scheme.onSurface
        if (plain) {
            Box(Modifier.fillMaxSize().background(tile)) {
                Icon(moodIcon(m.genre), null, tint = onTile.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(32.dp))
            }
        } else {
            Poster(m.cover, 112.dp, corner = 0.dp, showName = false)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.85f))))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(m.genre, style = MaterialTheme.typography.titleMedium, color = if (plain) onTile else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.count}", style = MaterialTheme.typography.labelMedium, color = (if (plain) onTile else Color.White).copy(alpha = 0.8f))
        }
        AnimatedVisibility(selected, Modifier.align(Alignment.TopEnd).padding(8.dp), enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, "Picked", tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Reaches [by] past the list's side padding on both ends, so a row of tiles scrolls from edge to edge. */
internal fun Modifier.bleed(by: androidx.compose.ui.unit.Dp) = layout { m, c ->
    val extra = (by * 2).roundToPx()
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

/** "Dec 2026", or the year alone for a watch with only a year. */
internal fun lastWatched(w: Watch): String =
    if (w.precision == Precision.YEAR) w.date.year.toString()
    else java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.getDefault()).format(w.date)
