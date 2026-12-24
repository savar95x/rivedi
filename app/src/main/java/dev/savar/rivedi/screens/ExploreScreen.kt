package dev.savar.rivedi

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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    /** Tonight opening: unseen, on the Watchlist's list (Films or Shows). */
    fun opened(from: Kind = Kind.MOVIE) { pool = Pool.UNSEEN; kind = from; openedKind = from }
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
    var stagePager by remember { mutableStateOf<androidx.compose.foundation.pager.PagerState?>(null) }
    val list = rememberKeptListState("tonight")
    Page("Tonight", onBack = { nav.back() }, serif = true, backdrop = { TonightBackdrop(stagePager, shown, list) }) { pad ->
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
            item("chips") { Choices() }
            item("stage") { Stage(shown) { stagePager = it } }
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
 * The quick chips (0.41): the time you have and films or shows, each a small menu; moods are the tiles below the
 * stage. Reset appears once anything narrows.
 */
@Composable
private fun Choices() {
    val p = ExplorePrefs
    Row(
        Modifier.bleed(16.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuChip(p.pool.label, p.pool != Pool.UNSEEN, Pool.entries.map { o -> o.label to { p.pool = o } }, p.pool.ordinal)
        if (p.kind != Kind.TV) {
            MenuChip(
                if (p.time == TimeFit.ANY) "Time" else p.time.label,
                p.time != TimeFit.ANY,
                TimeFit.entries.map { t -> t.label to { p.time = t } },
                p.time.ordinal,
            )
        } else {
            // Shows: the episode's length (0.94.18).
            MenuChip(
                if (p.episode == EpisodeFit.ANY) "Time" else p.episode.label,
                p.episode != EpisodeFit.ANY,
                EpisodeFit.entries.map { t -> t.label to { p.episode = t } },
                p.episode.ordinal,
            )
        }
        // Films | Shows (0.76): films each time Tonight opens; shows bring what you're watching first.
        val kinds = listOf(Kind.MOVIE, Kind.TV)
        MenuChip(
            if (p.kind == Kind.TV) "Shows" else "Films",
            p.kind == Kind.TV,
            kinds.map { k -> (if (k == Kind.TV) "Shows" else "Films") to { p.kind = k } },
            kinds.indexOf(p.kind),
        )
        val narrowing = p.kind != p.openedKind || p.genres.isNotEmpty() || p.time != TimeFit.ANY || p.episode != EpisodeFit.ANY || p.query.isNotBlank() || p.pool != Pool.UNSEEN
        AnimatedVisibility(narrowing, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            TextButton(onClick = { p.reset() }) { Text("Reset") }
        }
    }
}

@Composable
private fun MenuChip(label: String, selected: Boolean, options: List<Pair<String, () -> Unit>>, current: Int) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
            shape = androidx.compose.foundation.shape.CircleShape,
            colors = chipColors(),
            // 0.95.18 (the owner found the borders "a bit weird"): the default outline is an opaque grey that reads
            // as a dull line on the poster's light; a see-through cream hairline instead, as on the Watchlist's
            // Tonight button, so it takes the backdrop's colour.
            border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f),
                selectedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                borderWidth = 1.dp,
            ),
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, (text, pick) -> MenuChoice(text, i == current) { pick(); open = false } }
        }
    }
}

/**
 * The stage: one poster in the spotlight, the others turning away to either side as on a revolver's cylinder,
 * endlessly round (the last wraps to the first). Each step ticks. Tap the one in the spotlight to open it, a side
 * one to bring it round; Shuffle spins the cylinder and lands somewhere.
 */
@Composable
private fun Stage(shown: List<Found>, onPager: (androidx.compose.foundation.pager.PagerState?) -> Unit) {
    val nav = LocalNav.current
    if (shown.isEmpty()) {
        LaunchedEffect(Unit) { onPager(null) }
        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
            Text("Nothing fits", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val n = shown.size
    // A new set of titles starts a fresh cylinder, at its first title.
    key(shown.map { it.title.id }) {
        // Two titles don't loop (0.31): on a cylinder the same other poster would sit on both sides.
        val looped = n > 2
        val start = if (looped) (Int.MAX_VALUE / 2).let { it - it % n } else 0
        val pager = rememberPagerState(initialPage = start) { if (looped) Int.MAX_VALUE else n }
        val scope = rememberCoroutineScope()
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
        // Sliding sideways on the title runs through the titles, one per 6 dp (0.33: the owner wanted it far more sensitive; 18 dp felt slow): the fast way through a long set
        // (0.32: no visible scrubber; the owner wanted the dots gone). Only sideways drags count, so the page
        // still scrolls up and down from here. While sliding, the facts line becomes "12 / 45".
        var sliding by remember { mutableStateOf(false) }
        val slide = Modifier.pointerInput(n, looped) {
            var acc = 0f
            var at = 0
            val step = 6.dp.toPx()
            fun go(d: Int) {
                at = if (looped) at + d else (at + d).coerceIn(0, n - 1)
                val to = at
                scope.launch { pager.scrollToPage(to) }
            }
            detectHorizontalDragGestures(
                onDragStart = { acc = 0f; at = pager.currentPage; sliding = true },
                onDragEnd = { sliding = false },
                onDragCancel = { sliding = false },
            ) { change, dx ->
                change.consume()
                acc += dx
                // Drag left for the next title, as the posters move.
                while (acc <= -step) { acc += step; go(1) }
                while (acc >= step) { acc -= step; go(-1) }
            }
        }
        // The glow behind the page follows this cylinder (0.50): hand it up.
        LaunchedEffect(pager) { onPager(pager) }
        Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                    val f = shown[page % n]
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
            val now = shown[pager.currentPage % n]
            // A crossfade, not AnimatedContent: no size animation, so nothing below jumps or overlaps mid-scrub.
            androidx.compose.animation.Crossfade(now, Modifier.then(if (n > 1) slide else Modifier), animationSpec = tween(180), label = "spotlight") { f ->
                Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 4.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The film's name in the serif, as on its title page (DESIGN.md: serif means "this is the film").
                    Text(
                        f.title.name,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = QuoteFont, fontSize = 34.sp, lineHeight = 40.sp),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (sliding) "${pager.currentPage % n + 1} / $n" else if (f.next != null) "Up next · " + f.next.short else listOfNotNull(
                            Fmt.years(f.title, short = true),
                            Fmt.length(f.title),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        // Cream at 80 %, not the page's muted grey (1.0.7): it sits on the poster's light, where grey sank.
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    // Its genres as quiet pills (0.95.16): the row keeps its height when a title has none, so nothing
                    // below moves as the stage turns.
                    Row(
                        Modifier.padding(top = 10.dp).height(24.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Genres.of(f.title).take(2).forEach { g ->
                            Box(
                                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                Text(g, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                            }
                        }
                    }
                    if (f.seen && !sliding) {
                        Text(
                            listOfNotNull("Seen", f.score?.let(Scores::text), f.last?.takeIf { it.precision != Precision.UNKNOWN }?.let { "last watched " + lastWatched(it) }).joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), // scores aren't coral (0.84)
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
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
                        // A real spin: at least once round (a few chambers for a big set), landing anywhere.
                        val steps = minOf(n, 12) + Random.nextInt(n)
                        // Scrolled by distance, not animateScrollToPage: that jumps most of a long way and only animates
                        // the end, which looks like a cut, not a spin. Then settle exactly on a poster. Two titles
                        // don't loop: just turn to the other one.
                        if (!looped) scope.launch { pager.animateScrollToPage(1 - pager.currentPage) } else scope.launch {
                            val target = pager.currentPage + steps
                            val step = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
                            val left = steps * step - pager.currentPageOffsetFraction * step
                            pager.animateScrollBy(left, tween(1100 + minOf(steps, 30) * 30, easing = FastOutSlowInEasing))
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

/** The spotlight poster's width (0.95.16): about 1.6x a ~260 px Wikipedia file, the most it takes and stays sharp. */
private val STAGE_POSTER = 140.dp
private val STAGE_CORNER = 16.dp

/** The backdrop's blur (0.95.16): heavy enough that no poster's resolution can show through. */
private val BACKDROP_BLUR = 28.dp

/** How much of the page's height the backdrop covers before it has faded into the page. */
private const val BACKDROP_BAND = 0.72f

/** The page colour laid over the backdrop, so cream text on it stays easy to read. */
private const val BACKDROP_VEIL = 0.3f

/**
 * Tonight's backdrop. 0.50–0.95.15: the glow of the poster in the spotlight. **0.95.16, the owner's pick ("poster as
 * light"):** the spotlight's poster itself, blurred into a soft wash across the top of the page and fading into it,
 * blending into the next poster's as you swipe; the glow stays underneath while a blur is being made and for titles
 * without a poster. Blurs are pre-blurred and cached (`rememberBlurred`), never a live blur. Only the page changes
 * recompose this (to fetch the neighbours' blurs); the swipe itself is read while drawing.
 */
@Composable
private fun TonightBackdrop(pager: androidx.compose.foundation.pager.PagerState?, shown: List<Found>, list: androidx.compose.foundation.lazy.LazyListState) {
    // It scrolls with the page too (0.59): drawn from where the list's top is now, gone within about a screen.
    val extent = remember(list) { Extent() }
    val glows = remember(shown) { shown.map { f -> Glow.now(f.title).map { Glow.tone(it) } } }
    val alpha = GLOW_DARK
    val page = MaterialTheme.colorScheme.surface
    val vivid = remember { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.3f) }) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val px = with(density) { maxWidth.roundToPx() }
        val r = with(density) { BACKDROP_BLUR.roundToPx() }
        val n = shown.size
        val here = pager?.currentPage ?: 0
        // The blurs of the spotlight and its two neighbours, kept by page so a step reuses what's already made.
        val near = if (pager == null || n == 0) emptyMap() else (here - 1..here + 1).associateWith { pg ->
            key(pg) { rememberBlurred(shown[Math.floorMod(pg, n)].title.poster, px, r) }
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val p = pager ?: return@drawBehind
                if (n == 0) return@drawBehind
                // Page and fraction kept apart (0.51): the looping pager sits near Int.MAX_VALUE / 2, where a Float
                // can't hold "page + fraction" (it rounds to multiples of 128), which pinned the glow to one title.
                val (i, f) = glowSpot(p.currentPage, p.currentPageOffsetFraction)
                val info = list.layoutInfo
                extent.note(info)
                val first = info.visibleItemsInfo.firstOrNull()
                val scrolled = if (first == null) 0f else extent.before(first.index) - first.offset
                val h = size.height * BACKDROP_BAND
                if (scrolled >= h) return@drawBehind
                translate(top = -scrolled) {
                    if (glows.isNotEmpty()) {
                        val (main, second) = mixGlow(glows[Math.floorMod(i, glows.size)], glows[Math.floorMod(i + 1, glows.size)], f)
                        glowBand(main, second, alpha, size.height * 0.9f)
                    }
                    val dst = androidx.compose.ui.unit.IntSize(size.width.toInt(), h.toInt())
                    fun layer(img: androidx.compose.ui.graphics.ImageBitmap?, a: Float) {
                        if (img == null || a <= 0f) return
                        drawImage(img, dstSize = dst, alpha = a, colorFilter = vivid)
                    }
                    layer(near[i], 1f - f)
                    // Over the first at its own share, so the two cross-fade; alone when the first isn't made yet.
                    layer(near[i + 1], f)
                    if (near[i] != null || near[i + 1] != null) {
                        drawRect(
                            Brush.verticalGradient(
                                0f to page.copy(alpha = BACKDROP_VEIL),
                                0.5f to page.copy(alpha = BACKDROP_VEIL),
                                1f to page,
                                endY = h,
                            ),
                            size = androidx.compose.ui.geometry.Size(size.width, h),
                        )
                    }
                }
            },
        )
    }
}

/** The page the glow comes from and how far toward the next: a negative offset is part-way from the one before. */
internal fun glowSpot(page: Int, offset: Float): Pair<Int, Float> = if (offset < 0f) (page - 1) to (1f + offset) else page to offset

/** A genre tile: its count, backed by one of its posters. */
internal data class Mood(val genre: String, val count: Int, val cover: Title?)

@Composable
private fun MoodTile(m: Mood, selected: Boolean, dimmed: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val grow by animateFloatAsState(if (selected) 1f else if (dimmed) 0.94f else 0.97f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "mood")
    val fade by animateFloatAsState(if (dimmed) 0.55f else 1f, label = "dim")
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, label = "ring")
    val ringColor by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "ringColor")
    val shape = RoundedCornerShape(22.dp)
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
