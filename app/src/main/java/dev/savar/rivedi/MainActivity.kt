@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.PressInteraction
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RivediApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.load(this)
        Net.load(this)
        Imdb.load(this)
        Drive.load(this)
        Parakeet.load(this)
        SpeechTest.load(this) // speech test v1
        Chapters.load(this) // chapters v1
    }
}

enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val openIcon: androidx.compose.ui.graphics.vector.ImageVector) {
    DIARY("Diary", TabIcons.Diary, TabIcons.DiaryOpen),
    WATCHLIST("Watchlist", TabIcons.Watchlist, TabIcons.WatchlistOpen),
}

/** Which tab a screen is drawn in; null on a page over the tabs. */
internal val LocalTab = staticCompositionLocalOf<Tab?> { null }

/**
 * Is this the tab on screen (1.1.0)? The ones either side are kept ready for a swipe, so being composed no longer means
 * being seen: Back, "to the top" and Tonight's question ask this first. Always true on a page.
 */
internal val LocalTabOpen = androidx.compose.runtime.compositionLocalOf { true }

/**
 * The tab bar: 1.0.8's look with 1.1.0's motion (the owner's ask). Two fine line icons of Rivedi's own ([TabIcons])
 * over their names, on the page's ink with a thin line above; the open one is filled with coral and its name semibold.
 * Both go along with a swipe between tabs ([at]): the coral drains from one icon as it fills the next, and the names
 * thicken and thin ([TabItem]). No pill under them: the icon is the mark, and it answers a tap too, with no ripple ([TabMove]). Tapping the open tab again takes its list back to the top ([Nav.toTop]).
 */
@Composable
internal fun TabBar(tab: Tab, at: () -> Float = { tab.ordinal.toFloat() }, onOther: () -> Unit = {}, onTab: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().onGloballyPositioned { PeekClear.tabs = it }.background(scheme.surface).navigationBarsPadding()) {
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
        Row(Modifier.fillMaxWidth().height(TAB_BAR_HEIGHT).selectableGroup()) {
            Tab.entries.forEach { t ->
                val on = t == tab
                val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                var taps by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics { selected = on }
                        .combinedClickable(
                            interactionSource = touch, indication = null, role = androidx.compose.ui.semantics.Role.Tab,
                            onLongClickLabel = if (t == Tab.WATCHLIST) (if (WatchlistPrefs.segment == Kind.MOVIE) "Shows" else "Films") else null,
                            onLongClick = if (t == Tab.WATCHLIST) ({ taps++; onOther() }) else null,
                            onClick = { taps++; onTab(t) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    TabItem(t, touch, taps) { 1f - kotlin.math.abs(at() - t.ordinal) }
                }
            }
        }
    }
}

/**
 * A tab's icon and name: the icon fuller and more coral, the name thicker and brighter, the more its tab is on screen
 * ([open], 0–1): along with the finger in a swipe, and
 * over 150 ms when tapped (1.1.0, the owner's ask: "instead of abruptly bolding the active section").
 * DM Sans is a variable font, so every weight between regular and semibold is really there; ten steps look continuous.
 */
@Composable
private fun TabItem(t: Tab, touch: androidx.compose.foundation.interaction.InteractionSource, taps: Int, open: () -> Float) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val now = remember { androidx.compose.animation.core.Animatable(open().coerceIn(0f, 1f)) }
    val latest = androidx.compose.runtime.rememberUpdatedState(open)
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { latest.value().coerceIn(0f, 1f) }.collectLatest {
            // A swipe comes in small steps, a tap all at once.
            if (kotlin.math.abs(it - now.value) < 0.35f) now.snapTo(it) else now.animateTo(it, Motion.mark)
        }
    }
    val press = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(touch) {
        var going: kotlinx.coroutines.Job? = null
        touch.interactions.collect {
            when (it) {
                is PressInteraction.Press -> { going?.cancel(); going = launch { press.animateTo(TabMove.PRESSED, androidx.compose.animation.core.tween(80)) } }
                // A quick tap still goes all the way in first.
                is PressInteraction.Release, is PressInteraction.Cancel -> { val down = going; going = launch { down?.join(); press.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 900f)) } }
            }
        }
    }
    val since = remember { androidx.compose.animation.core.Animatable(TabMove.MS.toFloat()) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        since.snapTo(0f)
        since.animateTo(TabMove.MS.toFloat(), androidx.compose.animation.core.tween(TabMove.MS, easing = androidx.compose.animation.core.LinearEasing))
    }
    val step by remember { androidx.compose.runtime.derivedStateOf { (now.value * NAME_STEPS).roundToInt() } }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val far = step / NAME_STEPS.toFloat()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // The filled twin over the outline, which has the same shape; no description, the name is right under it.
        val glyph: @Composable (Modifier, androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.vector.ImageVector) -> Unit = { m, line, full ->
            Box(m.size(24.dp)) {
                androidx.compose.material3.Icon(line, null, Modifier.graphicsLayer { alpha = 1f - now.value }, tint = androidx.compose.ui.graphics.lerp(scheme.onSurfaceVariant, Accent.fill, far))
                androidx.compose.material3.Icon(full, null, Modifier.graphicsLayer { alpha = now.value }, tint = Accent.fill)
            }
        }
        Box(Modifier.graphicsLayer { scaleX = press.value; scaleY = press.value }) {
            when (t) {
                Tab.DIARY -> glyph(Modifier.graphicsLayer { scaleX = TabMove.bookWidth(since.value) }, t.icon, t.openIcon)
                Tab.WATCHLIST -> glyph(Modifier.graphicsLayer { translationY = TabMove.markDown(since.value).dp.toPx() }, t.icon, t.openIcon)
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
        // Thicker letters are wider, which pushed the name's letters apart as it changed (up to 1.5 dp in Watchlist). So every
        // weight is spaced to one width, halfway between the thinnest and the thickest, and placed by fractions of a pixel.
        val base = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated)
        val styles = remember(base, measurer) {
            val plain = (0..NAME_STEPS).map { val w = 400 + 200 * it / NAME_STEPS; base.copy(fontFamily = Fonts.at(ctx, w) ?: base.fontFamily, fontWeight = FontWeight(w)) }
            // Measured ten times over, since a width comes back in whole pixels.
            val widths = plain.map { measurer.measure(t.label.repeat(10), it, softWrap = false, maxLines = 1).size.width / 10f }
            val even = (widths.first() + widths.last()) / 2
            plain.mapIndexed { i, st -> st.copy(letterSpacing = (st.letterSpacing.value + with(density) { ((even - widths[i]) / t.label.length).toSp() }.value).sp) }
        }
        Text(
            t.label,
            style = styles[step].copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            // A box of its own size at every step moved by a pixel as it was centred.
            modifier = Modifier.fillMaxWidth(),
            maxLines = 1, softWrap = false,
            color = androidx.compose.ui.graphics.lerp(scheme.onSurfaceVariant, scheme.onSurface, far),
        )
    }
}

/**
 * How a tab answers a tap (the owner's pick, over a ripple): its icon presses in under the finger and springs back, and
 * once tapped it makes its own small move: the book closes a little, the bookmark sinks. Both go about [FAR] dp and straight back, from rest, with no jump and no bounce: bigger ones
 * drew the eye from the page that was opening. The name stays still, and a swipe between tabs moves nothing.
 */
private object TabMove {
    const val PRESSED = 0.88f
    const val MS = 320
    private const val FAR = 2f
    private val ease = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0f, 0.2f, 1f)

    /** Out and back, 0 to 1 to 0, [ms] after the tap. */
    private fun away(ms: Float): Float {
        val f = (ms / 280f).coerceIn(0f, 1f)
        return if (f < 0.35f) ease.transform(f / 0.35f) else 1f - ease.transform((f - 0.35f) / 0.65f)
    }

    /** The book's width: each of its edges, 12 dp from the middle, comes in by [FAR]. */
    fun bookWidth(ms: Float) = 1f - FAR / 12f * away(ms)
    /** How far the bookmark has sunk, in dp. */
    fun markDown(ms: Float) = FAR * away(ms)
}

private const val NAME_STEPS = 10

/** The tab bar without its hairline and the system's own bar. */
internal val TAB_BAR_HEIGHT = 64.dp

/** Full-screen pages that open over the tabs. */
sealed interface Route {
    data class TitlePage(val id: String) : Route
    /** Find a title to log, add to the watchlist or mark as seen (a page like any other since 1.0.8). */
    data class Search(val purpose: SearchFor) : Route
    /** A watch as a story card. */
    data class Story(val watchId: String) : Route
    /** A title as a card for friends. */
    data class Invite(val titleId: String) : Route
    data object LanguagePage : Route
    /** Settings → Speech to text: the phone's recognizer or Parakeet. */
    data object SpeechPage : Route
    // chapters v1: these three
    data object Chapters : Route
    data class ChapterPage(val id: String) : Route
    data class ChapterEdit(val id: String? = null, val from: Long? = null, val to: Long? = null, val ending: Boolean = false) : Route
    data object ChangelogPage : Route
    /** Settings → Bin (0.94.39): what was deleted, restorable for 30 days. */
    data object BinPage : Route
    /** [finish]: a show marked "still watching" is being finished, so it opens with today's date and watching off. [start]: straight into recording or Thoughts. */
    data class Log(val titleId: String, val watchId: String? = null, val finish: Boolean = false, val start: LogStart? = null) : Route
    /** Settings left the tab bar in 0.25: it opens from the ⋮ at the top of each tab. */
    data object SettingsPage : Route
    /**
     * Keep a line (0.94.47): one page for every way in. [titleId] null: Rivedi guesses the film (or asks); [watchId]:
     * the watch it goes with (the ending page); [lineId]: editing that line; [quick]: from the app shortcut.
     */
    data class KeepLine(val titleId: String? = null, val watchId: String? = null, val lineId: String? = null, val quick: Boolean = false) : Route
    /** One film's lines under one header (0.39). */
    data class FilmLines(val titleId: String) : Route
    /** Every line, by film, with search (0.40: was the Lines tab). */
    data object AllLines : Route
    /** A year at a glance, from the Diary's subtitle (0.41). */
    /** Tonight's stage, from the Watchlist's Tonight button (0.42: a page, no longer a mode of the tab). */
    data object Tonight : Route
    /** A line you kept as a story card (0.94.51), from its own page or right after you keep it. */
    data class LineCard(val titleId: String, val lineId: String) : Route
    /** Looking back: a tab until 1.1.3, now opened from the top of Settings. */
    data object RewindPage : Route
    /** A Rewind section's detail page (0.94.60): one of [RewindDetails.IDS]. */
    data class RewindDetail(val id: String) : Route
    /** A detail page as a story card (0.94.60). */
    data class DetailCard(val id: String) : Route
    /** Your year in film, the shareable card (0.46). */
    data class YearCard(val year: Int) : Route
    /** A show in progress (0.76): +1 episode, set season and episode, Finished season, Stop watching. */
    data class Progress(val watchId: String) : Route
    /** The ending after logging a new watch (0.62); Done or Back returns to where you started logging. */
    data class Closing(val watchId: String) : Route
    /** One entry on its own page (0.94), from the title page's entry card and rows. */
    data class Entry(val watchId: String) : Route
}

/** Navigation and messages for every screen. */
class Nav(
    private val stack: MutableList<Route>,
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    /**
     * What's on screen (1.0.8, drawn by [PageStack]): the open page last, and while something moves, what's under it.
     * Every change to the stack goes through [enter] or [leave], so every page moves the same way, and a move started
     * before the last one finished carries on from where things are.
     */
    val layers = mutableStateListOf(PageLayer(stack.lastOrNull(), 0f))

    /** Where each page's lists were ([rememberKeptListState]). */
    internal val lists = ListMemory()

    val canGoBack: Boolean get() = stack.isNotEmpty()

    /** The open page's key ([LocalRouteKey]). */
    val openKey: String get() = stack.lastOrNull()?.toString() ?: "tabs"

    /** Never the same page twice in a row (0.78). */
    fun open(r: Route) { if (stack.lastOrNull() == r) return; stack += r; enter() }

    fun back() { if (stack.isEmpty()) return; stack.removeAt(stack.lastIndex); leave() }

    /** To [r], which may be the page this one was opened from (an entry and its film link to each other): then it's Back. */
    fun toOrBack(r: Route) { if (stack.getOrNull(stack.lastIndex - 1) == r) back() else open(r) }

    /** The new page slides over the open one, which is gone from the stack: Back goes to what was under that. */
    fun replace(r: Route) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack += r; enter() }

    /**
     * After saving a log (0.78): the log comes off the stack, so you're back where you started logging (the Diary, the
     * Watchlist, Tonight, or the title page). [then], the ending page or the story card, takes its place, and Back from
     * that goes there too.
     */
    fun afterSave(then: Route? = null) {
        if (stack.lastOrNull() !is Route.Log) { if (then != null) open(then); return }
        if (then != null) replace(then) else back()
    }

    private fun move(l: PageLayer, to: Float, open: Boolean, then: () -> Unit) {
        l.job?.cancel()
        l.job = scope.launch { l.x.animateTo(to, Motion.page(open)); then() }
    }

    /** Once [l] is in place, whatever it covers goes. */
    private fun settle(l: PageLayer) = move(l, 0f, true) {
        val i = layers.indexOf(l)
        if (i > 0) {
            layers.removeRange(0, i)
            peek = null // a lifted poster it was opened from
        }
    }

    private fun enter() {
        val r = stack.last()
        // The same page still on its way off comes back from where it is.
        val l = layers.lastOrNull { it.route == r }?.also { layers.remove(it) } ?: PageLayer(r, 1f)
        l.leaving = false
        layers += l
        settle(l)
    }

    /** [r]'s layer in place, put under everything if it isn't on screen. */
    private fun underneath(r: Route?): PageLayer {
        // A copy of it still sliding off would be the same page twice.
        layers.filter { it.leaving && it.route == r }.forEach { it.job?.cancel(); layers.remove(it) }
        return layers.firstOrNull { it.route == r } ?: PageLayer(r, 0f).also { layers.add(0, it) }
    }

    private fun leave() {
        val under = underneath(stack.lastOrNull())
        layers.drop(layers.indexOf(under) + 1).filter { !it.leaving }.forEach { l ->
            l.leaving = true
            move(l, 1f, false) { layers.remove(l) }
        }
    }

    /** Android's back swipe: the page follows the finger, then goes, or settles back if you let go of the idea. */
    suspend fun backSwipe(swipe: kotlinx.coroutines.flow.Flow<androidx.activity.BackEventCompat>) {
        val r = stack.lastOrNull() ?: return
        val l = layers.lastOrNull { !it.leaving && it.route == r }
        var held = false
        try {
            swipe.collect { e ->
                if (l == null) return@collect
                if (!held) {
                    held = true
                    l.job?.cancel()
                    underneath(stack.getOrNull(stack.lastIndex - 1))
                }
                l.x.snapTo(Motion.follow(e.progress))
            }
            if (stack.lastOrNull() == r) back()
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (held && l != null) settle(l)
            throw e
        }
    }

    /** Counts taps on the tab that's already open: its list goes back to the top ([TopOnReselect]). */
    var toTop by androidx.compose.runtime.mutableIntStateOf(0)

    /** A Gallery poster lifted into its floating card (0.93.2, [PeekLayer]); null when none is. */
    var peek by mutableStateOf<PeekSpec?>(null)

    /** How far the lifted poster is out (0–1), for the blur behind it ([peekBackdrop]). */
    var peekAmount by androidx.compose.runtime.mutableFloatStateOf(0f)

    /** How far the floating button rises over a message at the bottom (0.93.1, [RivediSnackbarHost]). */
    var lift by mutableStateOf(0.dp)

    fun toast(msg: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }

    private var undoJob: kotlinx.coroutines.Job? = null

    /** A message with an "Undo" action (0.61): [onUndo] runs only if it's tapped. */
    fun undo(msg: String, onUndo: () -> Unit) = offer(msg, "Undo", onUndo)

    /** A message with something to do next: [act] runs only if [action] is tapped. */
    fun offer(msg: String, action: String, act: () -> Unit) {
        undoJob?.cancel()
        undoJob = scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(msg, actionLabel = action, duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) act()
        }
    }

    /** Takes back a pending Undo when the screen it belongs to closes, so it can't act on a page that's gone. */
    fun dropUndo() { undoJob?.cancel(); undoJob = null }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

/** What the app was opened to do from outside (0.94.47): the launcher shortcut. */
object Launch {
    const val KEEP_LINE = "dev.savar.rivedi.KEEP_LINE"
    var keepLine by mutableStateOf(false)
}

/** The running root's [Nav], for tests that drive a gesture and check what it did. */
internal var lastNav: Nav? = null

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.load(this)
        if (savedInstanceState == null) handle(intent)
        setContent { RivediTheme { RivediRoot() } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** The launcher's long-press shortcut (0.94.47): Keep a line, over whatever screen is open. */
    private fun handle(intent: android.content.Intent?) {
        if (intent?.action == Launch.KEEP_LINE) Launch.keepLine = true
    }

    override fun onStop() {
        super.onStop()
        Player.stop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) Images.trim()
    }
}

@Composable
fun RivediRoot(
    preview: Boolean = false,
    startTab: Tab = Tab.DIARY,
    startRoute: Route? = null,
    /** Keep the tabs either side ready, so a swipe starts smoothly; off in tests, which look for text on one tab. */
    ready: Boolean = !preview,
) {
    val ctx = LocalContext.current
    // The tabs side by side (1.1.0, the owner's ask): swipe between them, or tap one.
    val pager = rememberPagerState(startTab.ordinal) { Tab.entries.size }
    // An update can bring back a screen saved on a tab that's gone (Rewind, until 1.1.3).
    val tab = Tab.entries.getOrElse(pager.currentPage) { Tab.DIARY }
    val tabFade = remember { androidx.compose.animation.core.Animatable(1f) }
    val stack = remember { mutableStateListOf<Route>().apply { startRoute?.let { add(it) } } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val nav = remember { Nav(stack, snackbar, scope) }

    if (!preview) LifecycleResumeEffect(Unit) {
        Updater.checkIfDue(ctx)
        Updater.resumeAfterPermission(ctx)
        Imdb.refreshIfDue(ctx)
        Drive.syncIfStale(ctx)
        onPauseOrDispose { }
    }

    // Saved shows pick up new details (runs, posters) in the background once per app start, not only when opened.
    if (!preview) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3000) // after the first screen has settled
        Bg.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            Wiki.refreshStaleShows(Store.titles.values.toList()) { t -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Store.putTitle(t) } }
        }
        // Shows' average episode length from TVmaze, for the ones saved before 0.93.3.
        Bg.scope.launch { kotlinx.coroutines.delay(4000); Shows.fillRuntimes(Store.titles.values.toList()) }
        // Every poster's colours, worked out once and kept, so a film's page opens already lit (0.50).
        Bg.scope.launch(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Store.sharpenPosters() }; Glow.sweep(ctx) }
    }

    // A tapped tab is there at once, however far along: gliding past the one between would only be in the way.
    fun goTo(t: Tab) {
        pager.requestScrollToPage(t.ordinal)
        scope.launch { tabFade.snapTo(Motion.TAB_FROM); tabFade.animateTo(1f, Motion.tab) }
    }
    BackHandler(enabled = stack.isEmpty() && tab != Tab.DIARY) { goTo(Tab.DIARY) }

    // Long-press the icon → Keep a line (0.94.47): over whatever is open, so Back returns there.
    // Posters this phone doesn't have yet, fetched before you scroll to them (1.1.0); again when titles arrive (a restore).
    if (!preview) LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { Store.titles.size }.collectLatest {
            kotlinx.coroutines.delay(3000)
            Images.keepAll(ctx, Store.titles.values.filter { !it.gone }.sortedByDescending { it.updatedAt }.map { it.poster })
        }
    }

    LaunchedEffect(Launch.keepLine) {
        if (Launch.keepLine) {
            Launch.keepLine = false
            nav.open(Route.KeepLine(quick = true))
        }
    }

    lastNav = nav
    CompositionLocalProvider(LocalNav provides nav) {
        // Tabs and pages are one stack ([PageStack]): the tabs at the bottom, each page over what it was opened from.
        // The tabs keep their scroll position while a page is open.
        val saved = rememberSaveableStateHolder()
        // Each page keeps its saved state (scroll position above all) while it's in the stack, so coming back from
        // Edit lands where you were. Popped pages forget theirs, so opening a title again starts at the top.
        val kept = remember { mutableSetOf<String>() }
        LaunchedEffect(stack.toList(), nav.layers.toList()) {
            // Once it's off the screen too: a list writes down where it was as it goes.
            val live = stack.map { it.toString() }.toSet() + nav.layers.map { it.key }
            (kept - live).forEach { saved.removeState(it); nav.lists.forget(it); kept.remove(it) }
        }
        // Opening or closing a page lets go of the keyboard, and focus never lands on what's under it (0.86: a poster
        // tile showed a stuck grey state). A page that wants the keyboard asks once it's in ([FocusWhenIn]).
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(stack.lastOrNull()) { focus.clearFocus(force = true) }
        PageStack(nav) { r -> CompositionLocalProvider(LocalRouteKey provides (r?.toString() ?: "tabs")) {
            if (r == null) {
                // Watchlist held: its other list, films or shows, wherever you are. A second quick tap used to do it, but the
                // first had already sent the list to its top.
                fun other() {
                    if (Select.on(SELECT_WATCHLIST)) return
                    WatchlistPrefs.choose(ctx, if (WatchlistPrefs.segment == Kind.MOVIE) Kind.TV else Kind.MOVIE)
                    if (tab != Tab.WATCHLIST) goTo(Tab.WATCHLIST)
                }
                saved.SaveableStateProvider("tabs") { Box(Modifier.fillMaxSize()) {
                    Scaffold(
                        // Blurs a little behind a lifted Gallery poster (0.93.3, [PeekLayer]).
                        modifier = Modifier.peekBackdrop(nav),
                        containerColor = MaterialTheme.colorScheme.surface,
                        // At the bottom, Gmail's way (0.93.1): the floating Log / Add button rises above it.
                        snackbarHost = { RivediSnackbarHost(snackbar) },
                        // Each tab's top bar pads for the status bar itself (and colours it).
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        bottomBar = { TabBar(tab, at = { pager.currentPage + pager.currentPageOffsetFraction }, onOther = ::other) { if (it == tab) nav.toTop++ else goTo(it) } },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            // Leaving a tab ends selecting there and puts the keyboard away.
                            val focusNow = androidx.compose.ui.platform.LocalFocusManager.current
                            LaunchedEffect(pager) {
                                androidx.compose.runtime.snapshotFlow { pager.currentPage }.drop(1).collect { Select.end(); focusNow.clearFocus() }
                            }
                            androidx.compose.runtime.SideEffect { PeekClear.tab = tab }
                            // The neighbours are built once you've been still for a moment, so neither opening the app nor
                            // coming back from a page waits for them; then a swipe has nothing left to build.
                            var warm by remember { mutableStateOf(false) }
                            val stirs = remember { intArrayOf(0) }
                            val watch = remember {
                                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                                    override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                                        stirs[0]++
                                        return androidx.compose.ui.geometry.Offset.Zero
                                    }
                                }
                            }
                            if (ready) LaunchedEffect(Unit) {
                                do { val before = stirs[0]; kotlinx.coroutines.delay(600) } while (stirs[0] != before)
                                warm = true
                            }
                            // Each tab keeps its own saved state (0.51), so switching tabs and back lands where you were.
                            HorizontalPager(
                                pager,
                                Modifier.fillMaxSize().graphicsLayer { alpha = tabFade.value }.nestedScroll(watch),
                                key = { Tab.entries[it].name },
                                beyondViewportPageCount = if (warm) 1 else 0,
                                // Not from under a lifted poster, nor out of a selection.
                                userScrollEnabled = nav.peek == null && Select.scope == null,
                                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                                    pager, snapAnimationSpec = Motion.tabSettle, snapPositionalThreshold = Motion.TAB_CROSS,
                                ),
                            ) { i ->
                                val t = Tab.entries[i]
                                CompositionLocalProvider(LocalTab provides t, LocalTabOpen provides (i == pager.currentPage)) {
                                    when (t) {
                                        Tab.DIARY -> DiaryScreen(onLog = { nav.open(Route.Search(SearchFor.LOG)) }, onPast = { nav.open(Route.Search(SearchFor.PAST)) })
                                        Tab.WATCHLIST -> WatchlistScreen(onAdd = { nav.open(Route.Search(SearchFor.WATCHLIST)) })
                                    }
                                }
                            }
                        }
                    }
                    // A lifted Gallery poster (0.93.2), over the tabs and the tab bar, inside the tabs' page so it slides
                    // away with it when it opens one.
                    PeekLayer(nav)
                } }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    snackbarHost = { RivediSnackbarHost(snackbar) },
                    // The title page draws its header under the status bar, and these pad themselves.
                    contentWindowInsets = if (r is Route.TitlePage || r is Route.Entry || r is Route.Search || r is Route.Story || r is Route.Invite) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) { pad ->
                    // Consumed, so a page's own keyboard or navigation bar padding doesn't add it a second time.
                    Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
                        val key = r.toString()
                        kept += key
                        saved.SaveableStateProvider(key) {
                            when (r) {
                                is Route.TitlePage -> TitleScreen(r.id)
                                is Route.Search -> SearchPage(r.purpose, onDismiss = { nav.back() }) { title ->
                                    // Not if you've gone back while its details were still loading.
                                    if (nav.openKey == key) nav.replace(Route.Log(title.id))
                                }
                                is Route.Story -> {
                                    val w = Store.watch(r.watchId)
                                    val t = w?.let { Store.title(it.titleId) }
                                    if (w == null || t == null) BackWhenGone() else StoryPage(t, w) { nav.back() }
                                }
                                is Route.Invite -> {
                                    val t = Store.title(r.titleId)
                                    if (t == null) BackWhenGone() else InvitePage(t) { nav.back() }
                                }
                                is Route.Log -> LogScreen(r.titleId, r.watchId, finish = r.finish, start = r.start)
                                Route.SettingsPage -> SettingsScreen(onBack = { nav.back() })
                                is Route.KeepLine -> KeepLinePage(r.titleId, r.watchId, r.lineId, r.quick)
                                is Route.FilmLines -> FilmLinesPage(r.titleId)
                                Route.AllLines -> LinesScreen()
                                Route.Tonight -> ExploreScreen()
                                is Route.LineCard -> LineCardPage(r.titleId, r.lineId)
                                Route.RewindPage -> RewindScreen()
                                is Route.RewindDetail -> RewindDetailPage(r.id)
                                is Route.DetailCard -> DetailCardPage(r.id)
                                is Route.YearCard -> YearCardPage(r.year)
                                is Route.Closing -> ClosingScreen(r.watchId)
                                is Route.Progress -> ProgressPage(r.watchId)
                                is Route.Entry -> EntryPage(r.watchId)
                                Route.LanguagePage -> LanguagePage()
                                Route.SpeechPage -> SpeechPage()
                                Route.Chapters -> ChaptersPage() // chapters v1
                                is Route.ChapterPage -> ChapterPage(r.id) // chapters v1
                                is Route.ChapterEdit -> ChapterEditPage(r.id, r.from, r.to, r.ending) // chapters v1
                                Route.ChangelogPage -> ChangelogPage()
                                Route.BinPage -> BinPage()
                            }
                        }
                    }
                }
            }
        } }
    }
}
