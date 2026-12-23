package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The Diary's one card slot (0.41, the owner's spec): something pending first (a score to give),
 * else a memory (on this day, or a line you kept), else nothing at all. Pure logic here, tested in ModelTest.
 */
sealed interface Spot {
    /** Dismissing hides this exact action card for good. Memories can't be dismissed (0.42); they rotate daily. */
    val key: String

    /** Memorable, a few days on (Advanced logging only: that's where the score lives). */
    data class StillWithYou(val w: Watch, val days: Long) : Spot { override val key get() = "memorable:" + w.id }
    /** Finished recently, no headline score yet. */
    data class Unrated(val w: Watch, val days: Long) : Spot { override val key get() = "rate:" + w.id }
    data class Memory(val w: Watch, val exact: Boolean, val day: Long) : Spot { override val key get() = "memory:${w.id}:$day" }
    data class KeptLine(val t: Title, val l: Line, val day: Long) : Spot { override val key get() = "line:${l.id}:$day" }
}

object Spotlight {
    /** How far back a finished watch still counts as pending. */
    const val RECENT_DAYS = 14L

    fun pick(
        diary: List<Watch>,
        settings: Settings,
        today: LocalDate,
        dismissed: Set<String>,
        lines: List<Pair<Title, Line>> = emptyList(),
    ): Spot? {
        fun ok(s: Spot) = s.key !in dismissed
        val day = today.toEpochDay()
        val recent = diary.filter { !it.watching && it.dated && ChronoUnit.DAYS.between(it.date, today) in 0..RECENT_DAYS }
            .sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })
        // Memorable is asked later, for every watch: how memorable it was, not a second score (0.93.17).
        val memorable = settings.axes.any { it.id == "memorable" }
        val actions = sequence {
            // Only once it has its headline score: an unrated watch is asked for that first.
            if (memorable) recent.filter { "memorable" !in it.scores && (settings.headline?.id ?: "overall") in it.scores && ChronoUnit.DAYS.between(it.date, today) >= 2 }
                .forEach { yield(Spot.StillWithYou(it, ChronoUnit.DAYS.between(it.date, today))) }
            val head = settings.headline?.id
            if (head != null) recent.filter { head !in it.scores }.forEach { yield(Spot.Unrated(it, ChronoUnit.DAYS.between(it.date, today))) }
            // Shows in progress live on the Watching shelf above (0.76), never here: nothing shows twice.
        }
        actions.firstOrNull(::ok)?.let { return it }

        val otd = Rewind.onThisDay(diary, today)
        otd.watches.sortedByDescending { it.memos.isNotEmpty() }.map { Spot.Memory(it, otd.exact, day) }.firstOrNull(::ok)?.let { return it }
        if (lines.isNotEmpty()) {
            // A line of the day: the same one all day, a different one tomorrow; starred lines more often (0.94.63).
            val (t, l) = LinesFeed.ofDay(lines, day)!!
            Spot.KeptLine(t, l, day).takeIf(::ok)?.let { return it }
        }
        return null
    }

    fun ago(days: Long): String = when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }

    /**
     * How long since you last moved a show on (the Watching rows, 0.79): "Today", "Yesterday", "3d", "2w", "3mo", "2y".
     */
    fun since(then: LocalDate, today: LocalDate): String {
        val d = java.time.temporal.ChronoUnit.DAYS.between(then, today).coerceAtLeast(0)
        return when {
            d == 0L -> "Today"
            d == 1L -> "Yesterday"
            d < 7 -> "${d}d"
            d < 30 -> "${d / 7}w"
            d < 365 -> "${java.time.temporal.ChronoUnit.MONTHS.between(then, today).coerceAtLeast(1)}mo"
            else -> "${java.time.temporal.ChronoUnit.YEARS.between(then, today).coerceAtLeast(1)}y"
        }
    }

    /** "S2" for one season, otherwise the scope as written ("Seasons 1–3"), or nothing. */
    fun season(w: Watch): String = if (w.seasons.size == 1 && !w.whole) "S${w.seasons[0]}" else Fmt.scope(w, withEpisodes = false)
}

/** Cards you closed, kept across launches. */
object SpotPrefs {
    var dismissed by mutableStateOf<Set<String>>(emptySet())
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        dismissed = ctx.getSharedPreferences("spotlight", Context.MODE_PRIVATE).getStringSet("dismissed", emptySet()).orEmpty().toSet()
    }

    fun dismiss(ctx: Context, key: String) {
        // Memories and lines are keyed by day; yesterday's keys are dropped so the set never grows without end.
        val today = LocalDate.now().toEpochDay().toString()
        dismissed = dismissed.filter { !(it.startsWith("memory:") || it.startsWith("line:")) || it.endsWith(":$today") }.toSet() + key
        ctx.getSharedPreferences("spotlight", Context.MODE_PRIVATE).edit().putStringSet("dismissed", dismissed).apply()
    }

    /** Undo for [dismiss] (0.93.1). */
    fun undismiss(ctx: Context, key: String) {
        dismissed = dismissed - key
        ctx.getSharedPreferences("spotlight", Context.MODE_PRIVATE).edit().putStringSet("dismissed", dismissed).apply()
    }

    internal fun reset() { dismissed = emptySet(); loaded = true }
}

/** The card itself, or nothing. */
@Composable
fun SpotlightCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    remember { SpotPrefs.load(ctx) }
    val diary = Store.diary()
    val spot = remember(diary, Store.settings, SpotPrefs.dismissed, Store.titles) {
        Spotlight.pick(diary, Store.settings, LocalDate.now(), SpotPrefs.dismissed, Store.lines())
    } ?: return
    val w = when (spot) {
        is Spot.StillWithYou -> spot.w
        is Spot.Unrated -> spot.w
        is Spot.Memory -> spot.w
        is Spot.KeptLine -> null
    }
    val t = (if (spot is Spot.KeptLine) spot.t else w?.let { Store.title(it.titleId) }) ?: return
    SpotCard(spot, t, modifier)
}

/** One card in the slot, by kind (split out so the screenshots can render each kind). */
@Composable
internal fun SpotCard(spot: Spot, t: Title, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    when (spot) {
        is Spot.Memory -> {
            val ago = Rewind.yearsAgo(spot.w, LocalDate.now())
            MemoryHero(t, spot.w, if (spot.exact) ago else "This week, " + ago.replaceFirstChar { it.lowercase() }, modifier, shared = HERO_KEY + t.id)
        }
        // The poster flies to the film's lines page, whose header carries "lines:<title>" (0.95.9).
        is Spot.KeptLine -> HeroCard(t, onClick = { nav.open(Route.FilmLines(t.id)) }, modifier = modifier, shared = "lines:" + t.id) {
            HeroLabel("A line you kept")
            HeroTitle(t.name, lines = 1)
            Text(
                "\u201c" + spot.l.text.trim() + "\u201d",
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 16.sp, lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        is Spot.StillWithYou, is Spot.Unrated -> {
            val w: Watch
            val days: Long
            val ask: String
            when (spot) {
                is Spot.StillWithYou -> { w = spot.w; days = spot.days; ask = "Still with you?" }
                is Spot.Unrated -> { w = spot.w; days = spot.days; ask = "No score yet" }
                else -> return
            }
            HeroCard(
                t,
                onClick = { nav.open(Route.TitlePage(t.id, from = HERO_KEY + t.id)) },
                modifier = modifier,
                shared = HERO_KEY + t.id,
                // Only actions can be closed (0.42): memories aren't a task, they just change each day.
                trailing = { IconButton(onClick = { SpotPrefs.dismiss(ctx, spot.key); nav.undo("Card hidden") { SpotPrefs.undismiss(ctx, spot.key) } }) { Icon(Icons.Rounded.Close, "Hide", Modifier.size(20.dp), tint = quiet) } },
            ) {
                // The question alone as the label (0.92: "2 days ago · Still with you?" was cut off beside the ×; the
                // meaning never gets cut off, 0.79's rule), the name, then the button with when, muted, beside it.
                HeroLabel(ask)
                HeroTitle(t.name)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionButton("Rate it") { nav.open(Route.Log(t.id, w.id)) }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        Spotlight.ago(days).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * A memory of one watch (the Diary's card slot and Rewind's on-this-day, 0.89): the label, the name, the day you
 * watched it and your score. No review text. A memo plays from the corner.
 */
@Composable
internal fun MemoryHero(t: Title, w: Watch, label: String, modifier: Modifier = Modifier, talked: Boolean = false, shared: String? = null) {
    val nav = LocalNav.current
    val memo = w.memos.firstOrNull()
    // Rewind's on-this-day (0.94.51): how long you talked about it, on a line of its own; the name keeps to one line.
    val talk = if (talked) w.memos.sumOf { it.durationMs }.takeIf { it > 0 }?.let { "You talked for " + Fmt.talk(it) } else null
    HeroCard(
        t,
        onClick = { nav.open(Route.TitlePage(t.id, from = shared)) },
        modifier = modifier,
        shared = shared,
        trailing = memo?.let { m -> { MemoPlay(m) } },
    ) {
        HeroLabel(label)
        HeroTitle(t.name, lines = if (talk != null) 1 else 2)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            heroDate(w)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.width(10.dp))
            }
            Store.settings.headlineOf(w)?.let { ScorePill(Scores.text(it)) }
        }
        if (talk != null) {
            Text(talk, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private val HERO_DATE = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/** "10 Dec 2024"; "2019" when only the year is known; null otherwise. */
internal fun heroDate(w: Watch): String? = when {
    w.dated -> HERO_DATE.format(w.date)
    w.precision == Precision.YEAR -> w.date.year.toString()
    else -> null
}

/**
 * The card slot's poster flies to the title page (0.95.9, the owner's ask), keyed apart from the Diary's own rows
 * ("d:<watch>"), so the same film in the card and in the list never share a key.
 */
internal const val HERO_KEY = "hero:"

/** A row's height (52 dp poster at 2:3 + 12 dp above and below = 102 dp), times one and a half. */
internal val HERO_HEIGHT = 152.dp

/**
 * The hero (0.89, the owner's spec): one shell for every card in the slot and Rewind's on-this-day, always
 * [HERO_HEIGHT] tall so the Diary never jumps from one day to the next. The card's own surface, lit by a soft
 * gradient in the poster's colour from behind the poster ([heroGlow]), never darker than the page. A large poster on
 * the left, the content beside it, centred.
 */
@Composable
internal fun HeroCard(
    t: Title,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shared: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // The poster's shadow stays behind while it flies (0.95.9, as on the title page): it belongs to the card, not the
    // flying poster, so it would sit there empty. It comes back once the poster has landed.
    val flying = shared != null && LocalShared.current?.isTransitionActive == true && PosterFlight.flying
    val landed by androidx.compose.animation.core.animateFloatAsState(if (flying) 0f else 1f, androidx.compose.animation.core.tween(if (flying) 0 else 220), label = "heroLanded")
    Surface(onClick = onClick, color = scheme.surfaceContainer, contentColor = scheme.onSurface, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        // Tinted by the poster's glow: its score pills are solid (0.93.13).
        Box(Modifier.fillMaxSize().heroGlow(t, scheme.surfaceContainer, scheme.surface)) { PillOn(PillSurface.TINTED) {
            Row(Modifier.fillMaxSize().padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // As tall as the card allows: 120 dp, 80 across.
                Poster(t, (HERO_HEIGHT - 32.dp) / 1.5f, Modifier.shadow(6.dp * landed, RoundedCornerShape(12.dp)), corner = 12.dp, showName = false, shared = shared)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, content = content)
                if (trailing != null) Box(Modifier.align(Alignment.Top)) { trailing() } else Spacer(Modifier.width(16.dp))
            }
        } }
    }
}

/**
 * The poster's colour behind the hero: from the left, behind the poster, fading out across the card; in the dark its
 * second colour from the top right as well. Every tint is bounded by [heroAlpha] so the card is only ever lighter than
 * the page.
 */
@Composable
internal fun Modifier.heroGlow(t: Title, card: Color, page: Color, max: Float = 0.30f): Modifier {
    val colors = rememberGlow(t)
    val shown by androidx.compose.animation.core.animateFloatAsState(if (colors.isEmpty()) 0f else 1f, androidx.compose.animation.core.tween(450), label = "hero")
    val tints = remember(colors, card, page, max) { colors.take(2).map { c -> c to heroAlpha(c, card, page, max) } }
    return drawBehind {
        if (shown <= 0f || tints.isEmpty()) return@drawBehind
        val (main, a) = tints[0]
        drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                0f to main.copy(alpha = a * shown),
                0.4f to main.copy(alpha = a * shown * 0.55f),
                0.9f to Color.Transparent,
            ),
        )
        tints.getOrNull(1)?.let { (second, a2) ->
            drawRect(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    0f to second.copy(alpha = a2 * shown * 0.5f),
                    1f to Color.Transparent,
                    center = androidx.compose.ui.geometry.Offset(size.width, 0f),
                    radius = size.width * 0.7f,
                ),
            )
        }
    }
}

/**
 * The strongest alpha (up to [max]) at which [tint] over [card] is still at least as light as [page]: what "never
 * darker than the page" means, measured on the colour actually drawn (src-over in sRGB). On ink the card and any
 * glow are lighter than the page already, so this is [max] there.
 */
internal fun heroAlpha(tint: Color, card: Color, page: Color, max: Float): Float {
    fun over(a: Float) = Color(
        card.red + (tint.red - card.red) * a,
        card.green + (tint.green - card.green) * a,
        card.blue + (tint.blue - card.blue) * a,
    ).luminance()
    val floor = page.luminance()
    if (over(max) >= floor) return max
    if (over(0f) < floor) return 0f
    var lo = 0f
    var hi = max
    repeat(16) { val mid = (lo + hi) / 2; if (over(mid) >= floor) lo = mid else hi = mid }
    return lo
}

/** The muted line above the name: "This week, 2 years ago", "A line you kept", "Still with you?". */
@Composable
internal fun HeroLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The film's name on the hero: the serif, a step larger than a row's title. */
@Composable
internal fun HeroTitle(name: String, lines: Int = 2) {
    Text(
        name,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontSize = 22.sp, lineHeight = 27.sp),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    androidx.compose.material3.Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.padding(top = 8.dp).height(36.dp)) {
        Text(label)
    }
}

/** A memo plays right here, from the hero's corner. */
@Composable
private fun MemoPlay(m: Memo) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val playing = Player.playing == m.file && !Player.paused
    IconButton(onClick = { play(ctx, nav, scope, m, here) { here = true } }, enabled = here || Drive.on) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause memo" else "Play memo", Modifier.size(22.dp))
    }
}

/**
 * A year at a glance (0.41): opened from the Diary's "14 films in 2026 ›". The year card moved here, off the
 * home screen, because its numbers never changed what the owner did next.
 */
@Composable
fun YearPage(start: Int) {
    val nav = LocalNav.current
    val diary = Store.diary()
    val years = remember(diary) { diary.filter { !it.watching }.mapNotNull { it.year }.distinct().sortedDescending() }
    var year by remember { mutableIntStateOf(start) }
    val ofYear = remember(diary, year) { diary.filter { it.year == year } }
    val n = remember(ofYear) { Rewind.numbers(ofYear, Store.titles, Store.rewatchIds()) }
    val head = Store.settings.headline?.id
    val best = remember(ofYear, head) {
        if (head == null) emptyList() else ofYear.filter { !it.watching && head in it.scores }
            .sortedWith(compareByDescending<Watch> { it.scores[head] }.thenByDescending { it.day }).take(5)
    }
    val great = remember(ofYear, head) { ofYear.count { !it.watching && Band.of(head?.let { h -> it.scores[h] }) == Band.GOAT } }
    Page(year.toString(), onBack = { nav.back() }, serif = true, actions = {
        // The year as a story card (0.46).
        if (ofYear.any { !it.watching }) {
            FilledTonalButton(onClick = { nav.open(Route.YearCard(year)) }, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.padding(end = 12.dp).height(36.dp)) {
                Text("Share your year")
            }
        }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = rememberKeptListState("year"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (years.size > 1) {
                item("years") {
                    // Rewind's quiet period line (1.0.7), not chips; it slides sideways once there are many years.
                    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        QuietSwitch(years.map { it.toString() }, years.indexOf(year), Modifier.padding(bottom = 12.dp)) { year = years[it] }
                    }
                }
            }
            item("card") {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                    // Films and shows counted apart (0.76), side by side since 1.0.7, each over its own hours: Rewind's
                    // card and figures, and no hole where the shows' hours aren't known.
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
                        YearStat(n.films, if (n.films == 1) "film" else "films", n.filmHours, Modifier.weight(1f))
                        if (n.shows > 0) YearStat(n.shows, if (n.shows == 1) "show" else "shows", n.showHours, Modifier.weight(1f))
                    }
                }
            }
            val facts = listOfNotNull(
                great.takeIf { it > 0 }?.let { "Goated, 9 or more" to it.toString() },
                n.topGenres.takeIf { it.isNotEmpty() }?.let { "Most watched" to it.joinToString(", ") },
                n.busiest?.let { (m, c) -> "Busiest month" to "${m.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())} · $c" },
                n.rewatches.takeIf { it > 0 }?.let { "Rewatches" to it.toString() },
            )
            if (facts.isNotEmpty()) item("gap") { Spacer(Modifier.height(12.dp)) }
            facts.forEachIndexed { i, (k, v) ->
                item(key = "f:$k") {
                    Box(Modifier.padding(bottom = if (i == facts.lastIndex) 0.dp else ListGap)) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = groupShape(i, facts.size), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(horizontal = CONTENT_INSET, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(k, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(v, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (best.isNotEmpty()) {
                item("best") {
                    Text(
                        "Your best of $year",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = CONTENT_INSET, top = 24.dp, bottom = 8.dp),
                    )
                }
                best.forEachIndexed { i, w ->
                    val t = Store.title(w.titleId) ?: return@forEachIndexed
                    item(key = "b:" + w.id) {
                        Box(Modifier.padding(bottom = if (i == best.lastIndex) 0.dp else ListGap)) {
                            // The Diary's row since 1.0.7, as everywhere else: the old one put the score under the date.
                            PosterRow(
                                t, groupShape(i, best.size), onClick = { nav.open(Route.TitlePage(t.id, from = "r:" + w.id)) }, shared = "r:" + w.id,
                                line = {
                                    val sub = listOfNotNull(
                                        Fmt.day(w.date).takeIf { w.dated },
                                        Shows.part(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() },
                                        "Rewatch".takeIf { w.id in Store.rewatchIds() },
                                    ).joinToString(" · ").ifBlank { t.year?.toString() ?: t.kind.label }
                                    Text(sub, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                trailing = { Store.settings.headlineOf(w)?.let { ScorePill(Scores.text(it)) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearStat(n: Int, label: String, hours: Int, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        Text(n.toString(), style = MaterialTheme.typography.displayMedium, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (hours > 0) Text(if (hours == 1) "1 hour" else "$hours hours", style = MaterialTheme.typography.bodyMedium, color = muted)
    }
}

/** "14 films in 2026", "14 films · 1 show in 2026" (0.81: shows count as shows), or null with nothing finished. */
internal fun yearLine(films: Int, shows: Int, year: Int): String? {
    if (films == 0 && shows == 0) return null
    val parts = listOfNotNull(
        films.takeIf { it > 0 }?.let { "$it " + if (it == 1) "film" else "films" },
        shows.takeIf { it > 0 }?.let { "$it " + if (it == 1) "show" else "shows" },
    )
    return parts.joinToString(" · ") + " in $year"
}
