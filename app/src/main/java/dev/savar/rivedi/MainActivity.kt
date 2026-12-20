@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class RivediApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.load(this)
        Net.load(this)
        Imdb.load(this)
        Drive.load(this)
    }
}

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    DIARY("Diary", Icons.Outlined.AutoStories, Icons.Rounded.AutoStories),
    WATCHLIST("Watchlist", Icons.Outlined.BookmarkBorder, Icons.Rounded.Bookmark),
    // Explore folded into the Watchlist in 0.38 (its Tonight mode). The third tab was Lines (0.38–0.39); since 0.40
    // it's Rewind, for looking back: on this day, your lines, your numbers.
    REWIND("Rewind", Icons.Outlined.History, Icons.Rounded.History),
}

/**
 * The tab bar (0.50, restored in 0.63; 0.65): Rivedi's own. Three plain labels on the page's ink (paper in light), a
 * thin line above. The open label is bold; under it, low by the bar's bottom edge like the macOS Dock's open-app mark,
 * a short thin coral pill slides between tabs. Taps still ripple; each tab reads as a selectable tab to TalkBack.
 */
@Composable
internal fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Column(Modifier.fillMaxWidth().onGloballyPositioned { PeekClear.tabs = it }.aboveFlyingPoster().background(scheme.surface).navigationBarsPadding()) {
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp)) {
            val cell = maxWidth / Tab.entries.size
            // Fade animations v1 (0.95.10, the owner: the screen changes at once, so the mark shouldn't glide): the
            // mark is under the new tab at once and grows out from its middle in 150 ms, like Material's indicator.
            val grow = remember { androidx.compose.animation.core.Animatable(1f) }
            var first by remember { mutableStateOf(true) }
            LaunchedEffect(tab) {
                if (first) { first = false; return@LaunchedEffect }
                if (FadeV1.ON) { grow.snapTo(FadeV1.MARK_FROM); grow.animateTo(1f, tween(FadeV1.MARK, easing = FadeV1.Emphasized)) }
            }
            val markWidth = if (FadeV1.ON) MarkWidth * grow.value else MarkWidth
            val glideX by androidx.compose.animation.core.animateDpAsState(cell * tab.ordinal + (cell - MarkWidth) / 2, motion.defaultSpatialSpec(), label = "dot")
            val dotX = if (FadeV1.ON) cell * tab.ordinal + (cell - markWidth) / 2 else glideX
            Row(Modifier.fillMaxSize().selectableGroup()) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    val target = if (on) scheme.onSurface else scheme.onSurfaceVariant
                    val faded by androidx.compose.animation.animateColorAsState(target, label = "tab")
                    val color = if (FadeV1.ON) target else faded
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(selected = on, onClick = { onTab(t) }, role = androidx.compose.ui.semantics.Role.Tab),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = color,
                        )
                    }
                }
            }
            Box(Modifier.offset(x = dotX, y = 56.dp - MarkHeight - 5.dp).size(markWidth, MarkHeight).clip(CircleShape).background(Brand.Coral))
        }
    }
}

/** The open tab's mark: a short, thin pill near the bar's bottom edge. */
private val MarkWidth = 18.dp
private val MarkHeight = 3.dp

/** Full-screen pages that open over the tabs. */
sealed interface Route {
    /** [from]: the key of the poster it was opened from, for the poster-to-page transition (Shared.kt). */
    data class TitlePage(val id: String, val from: String? = null) : Route
    data object LanguagePage : Route
    data object ChangelogPage : Route
    /** Settings → Bin (0.94.39): what was deleted, restorable for 30 days. */
    data object BinPage : Route
    /** [finish]: a show marked "still watching" is being finished, so it opens with today's date and watching off. */
    data class Log(val titleId: String, val watchId: String? = null, val finish: Boolean = false) : Route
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
    data class YearPage(val year: Int) : Route
    /** Tonight's stage, from the Watchlist's Tonight button (0.42: a page, no longer a mode of the tab). */
    data object Tonight : Route
    /** A line you kept as a story card (0.94.51), from Rewind's line card. */
    data class LineCard(val titleId: String, val lineId: String) : Route
    /** A Rewind section's detail page (0.94.60): one of [RewindDetails.IDS]. */
    data class RewindDetail(val id: String) : Route
    /** A detail page as a story card (0.94.60). */
    data class DetailCard(val id: String) : Route
    /** Your year in film, the shareable card (0.46). */
    data class YearCard(val year: Int) : Route
    /** A show in progress (0.76): +1 episode, set season and episode, Finished season, Stop watching. */
    data class Progress(val watchId: String, val from: String? = null) : Route
    /** The ending after logging a new watch (0.62): over its title page; Done or Back returns there. */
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
    /** Direction of the last move, for the page transition. */
    var forward = true
        private set

    /** Never the same page twice in a row (0.78). */
    fun open(r: Route) { if (stack.lastOrNull() == r) return; forward = true; stack += r }
    fun back() { forward = false; if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    /** Replaces the top page (Log → its title page after saving). */
    fun replace(r: Route) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); forward = true; stack += r }
    /**
     * After saving a log (0.78): the log comes off the stack and nothing else goes on, so you're back where you
     * started logging (the Diary, the Watchlist, Tonight, or the title page if you logged from there). The ending
     * page or the story card then opens over that. (Until 0.77 it pushed the title page, a second copy when you'd
     * come from one opened by a poster, so Back showed the same page again.)
     */
    fun afterSave() {
        if (stack.isNotEmpty() && stack.last() is Route.Log) stack.removeAt(stack.lastIndex)
        forward = false
    }

    /**
     * A watch whose story card opens as an overlay over whatever screen is showing (0.78: app-wide, not only the title
     * page): a backfill just logged, Share story on the ending page. Back closes it, and you're where you were.
     */
    var storyFor by mutableStateOf<String?>(null)

    /** A title whose "Share with friends" page is open (0.81: a page over any screen, like the story card). */
    var inviteFor by mutableStateOf<String?>(null)

    /** A Gallery poster lifted into its floating card (0.93.2, [PeekLayer]); null when none is. */
    var peek by mutableStateOf<PeekSpec?>(null)

    /** How far the lifted poster is out (0–1), for the blur behind it ([peekBackdrop]). */
    var peekAmount by androidx.compose.runtime.mutableFloatStateOf(0f)

    /** How far the floating button rises over a message at the bottom (0.93.1, [RivediSnackbarHost]). */
    var lift by mutableStateOf(0.dp)

    fun toast(msg: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }

    private var undoJob: kotlinx.coroutines.Job? = null

    /** A message with an "Undo" action (0.61): [onUndo] runs only if it's tapped. */
    fun undo(msg: String, onUndo: () -> Unit) {
        undoJob?.cancel()
        undoJob = scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(msg, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndo()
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
}

@Composable
fun RivediRoot(
    preview: Boolean = false,
    startTab: Tab = Tab.DIARY,
    startRoute: Route? = null,
    startSearch: SearchFor? = null,
) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
    val stack = remember { mutableStateListOf<Route>().apply { startRoute?.let { add(it) } } }
    var search by remember { mutableStateOf(startSearch) }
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

    BackHandler(enabled = stack.isEmpty() && tab != Tab.DIARY) { tab = Tab.DIARY }

    // Long-press the icon → Keep a line (0.94.47): over whatever is open, so Back returns there.
    LaunchedEffect(Launch.keepLine) {
        if (Launch.keepLine) {
            Launch.keepLine = false
            search = null
            nav.storyFor = null
            nav.inviteFor = null
            nav.open(Route.KeepLine(quick = true))
        }
    }

    lastNav = nav
    CompositionLocalProvider(LocalNav provides nav) {
        // Tabs and pages are one stack, so opening a page moves both screens together (Material's shared X axis,
        // as in Hiatus's editor): the new one slides in from the side while the old one slides away and fades.
        // The tabs keep their scroll position while a page is open.
        val saved = rememberSaveableStateHolder()
        val top = stack.lastOrNull()
        // Each page keeps its saved state (scroll position above all) while it's in the stack, so coming back from
        // Edit lands where you were. Popped pages forget theirs, so opening a title again starts at the top.
        val kept = remember { mutableSetOf<String>() }
        LaunchedEffect(stack.toList()) {
            val live = stack.map { it.toString() }.toSet()
            (kept - live).forEach { saved.removeState(it); ListMemory.forget(it); kept.remove(it) }
        }
        // Pages over everything (0.81, replacing bottom sheets): search, the story card, sharing with friends. They fade
        // through like any page: what's under them fades out first and is hidden while they're open.
        var storyReady by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(nav.storyFor) {
            val s = nav.storyFor
            // Once a page change under it has settled (Share story goes back first, then opens).
            if (s != null) kotlinx.coroutines.delay(Through.OUT + Through.IN.toLong())
            storyReady = s
        }
        val layer: Any? = search ?: storyReady?.let { StoryLayer(it) } ?: nav.inviteFor?.let { InviteLayer(it) }
        // When a layer closes (the search field had focus), focus mustn't land on whatever is under it (0.86: a poster
        // tile showed a stuck grey state behind its caption).
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(layer == null) { if (layer == null) focus.clearFocus(force = true) }
        Box(Modifier.fillMaxSize().hiddenWhile(layer != null)) {
        // Poster-to-page (0.50, Shared.kt): the stack sits in a SharedTransitionLayout, each page gets its scope.
        androidx.compose.animation.SharedTransitionLayout { CompositionLocalProvider(LocalShared provides this) {
        AnimatedContent(
            top,
            transitionSpec = {
                // Opening a title from its poster (or going back to it): the pages cross-fade in place while the
                // poster grows or shrinks between them; sliding them as well would pull the poster sideways.
                // Everything else fades through (0.81): the old page is gone before the new one comes in, never both.
                val hero = (targetState as? Route.TitlePage)?.from != null || (initialState as? Route.TitlePage)?.from != null ||
                    // A show you're watching flies its poster to its progress page too (0.94.81, the owner).
                    (targetState as? Route.Progress)?.from != null || (initialState as? Route.Progress)?.from != null
                // An entry opens from its card on the title page (0.94.40): the same cross-fade in place, while the card
                // grows into the page (Shared.kt, entryShared) and shrinks back on Back.
                val entry = (targetState is Route.Entry && initialState is Route.TitlePage) || (initialState is Route.Entry && targetState is Route.TitlePage)
                // A Rewind card grows into its page, and a line's poster into its film's lines (0.95.2): the same.
                val rewind = (targetState is Route.RewindDetail && initialState == null) || (initialState is Route.RewindDetail && targetState == null)
                val lines = (targetState is Route.FilmLines && (initialState == null || initialState is Route.AllLines)) ||
                    (initialState is Route.FilmLines && (targetState == null || targetState is Route.AllLines))
                // Fade animations v1 (FadeV1, 0.95.12): Rewind's pages slide like any page, all but the crowd.
                val slide = rewind && FadeV1.slides(((targetState as? Route.RewindDetail) ?: (initialState as? Route.RewindDetail))!!.id)
                if (slide) {
                    FadeV1.page(nav.forward)
                } else if (entry || rewind || lines) {
                    fadeIn(tween(Through.IN + 40, delayMillis = Through.OUT)).togetherWith(fadeOut(tween(Through.OUT)))
                } else if (hero) {
                    // In step with the poster's flight (0.95.14, [PosterTiming]): 300 ms to open, 200 ms back.
                    PosterTiming.page(nav.forward)
                } else if (FadeV1.ON) {
                    FadeV1.page(nav.forward)
                } else {
                    Through.transform
                }
            },
            label = "page",
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        ) { r -> CompositionLocalProvider(LocalPageScope provides this, LocalRouteKey provides (r?.toString() ?: "tabs")) {
            if (r == null) {
                saved.SaveableStateProvider("tabs") { Box(Modifier.fillMaxSize()) {
                    Scaffold(
                        // Blurs a little behind a lifted Gallery poster (0.93.3, [PeekLayer]).
                        modifier = Modifier.peekBackdrop(nav),
                        containerColor = MaterialTheme.colorScheme.surface,
                        // At the bottom, Gmail's way (0.93.1): the floating Log / Add button rises above it.
                        snackbarHost = { RivediSnackbarHost(snackbar) },
                        // Each tab's top bar pads for the status bar itself (and colours it).
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        bottomBar = { TabBar(tab) { tab = it } },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            // Each tab keeps its own saved state (0.51), so switching tabs and back lands where you were.
                            val tabSaved = rememberSaveableStateHolder()
                            AnimatedContent(tab, transitionSpec = { if (FadeV1.ON) FadeV1.tabs else Through.transform }, label = "tab") { t ->
                                tabSaved.SaveableStateProvider(t.name) {
                                    when (t) {
                                        Tab.DIARY -> DiaryScreen(onLog = { search = SearchFor.LOG }, onPast = { search = SearchFor.PAST })
                                        Tab.WATCHLIST -> WatchlistScreen(onAdd = { search = SearchFor.WATCHLIST }, onPast = { search = SearchFor.PAST })
                                        Tab.REWIND -> RewindScreen(onPast = { search = SearchFor.PAST })
                                    }
                                }
                            }
                        }
                    }
                    // A lifted Gallery poster (0.93.2), over the tabs and the tab bar. Inside the tabs' page (0.93.4) so
                    // its poster takes part in poster-to-page: tapping the card flies the poster from there.
                    PeekLayer(nav)
                } }
            } else {
                BackHandler { nav.back() }
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    snackbarHost = { RivediSnackbarHost(snackbar) },
                    // The title page draws its header under the status bar and pads itself.
                    contentWindowInsets = if (r is Route.TitlePage || r is Route.Entry) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) { pad ->
                    Box(Modifier.fillMaxSize().padding(pad)) {
                        val key = r.toString()
                        kept += key
                        saved.SaveableStateProvider(key) {
                            when (r) {
                                is Route.TitlePage -> TitleScreen(r.id, r.from)
                                is Route.Log -> LogScreen(r.titleId, r.watchId, finish = r.finish)
                                Route.SettingsPage -> SettingsScreen(onBack = { nav.back() })
                                is Route.KeepLine -> KeepLinePage(r.titleId, r.watchId, r.lineId, r.quick)
                                is Route.FilmLines -> FilmLinesPage(r.titleId)
                                Route.AllLines -> LinesScreen()
                                is Route.YearPage -> YearPage(r.year)
                                Route.Tonight -> ExploreScreen()
                                is Route.LineCard -> LineCardPage(r.titleId, r.lineId)
                                is Route.RewindDetail -> RewindDetailPage(r.id)
                                is Route.DetailCard -> DetailCardPage(r.id)
                                is Route.YearCard -> YearCardPage(r.year)
                                is Route.Closing -> ClosingScreen(r.watchId)
                                is Route.Progress -> ProgressPage(r.watchId, r.from)
                                is Route.Entry -> EntryPage(r.watchId)
                                Route.LanguagePage -> LanguagePage()
                                Route.ChangelogPage -> ChangelogPage()
                                Route.BinPage -> BinPage()
                            }
                        }
                    }
                }
            }
        } }
        } }
        }

        AnimatedContent(layer, transitionSpec = { Through.transform }, label = "layer", modifier = Modifier.fillMaxSize()) { k ->
            when (k) {
                is SearchFor -> SearchPage(k, onDismiss = { search = null }) { title ->
                    search = null
                    when (k) {
                        SearchFor.LOG -> nav.open(Route.Log(title.id))
                        // These add inside the page and stay open for the next one.
                        SearchFor.WATCHLIST, SearchFor.PAST -> Unit
                    }
                }
                is StoryLayer -> {
                    val w = Store.watch(k.watchId)
                    val t = w?.let { Store.title(it.titleId) }
                    if (w == null || t == null) LaunchedEffect(k) { nav.storyFor = null }
                    else StoryPage(t, w) { nav.storyFor = null }
                }
                is InviteLayer -> {
                    val t = Store.title(k.titleId)
                    if (t == null) LaunchedEffect(k) { nav.inviteFor = null } else InvitePage(t) { nav.inviteFor = null }
                }
            }
        }
    }
}

/** The layers over every screen (0.81). */
private data class StoryLayer(val watchId: String)
private data class InviteLayer(val titleId: String)

