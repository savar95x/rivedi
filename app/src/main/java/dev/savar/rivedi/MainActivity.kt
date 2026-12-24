@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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

enum class Tab(val label: String, val icon: ImageVector, val openIcon: ImageVector) {
    DIARY("Diary", TabIcons.Diary, TabIcons.DiaryOpen),
    WATCHLIST("Watchlist", TabIcons.Watchlist, TabIcons.WatchlistOpen),
    // Explore folded into the Watchlist in 0.38 (its Tonight mode). The third tab was Lines (0.38–0.39); since 0.40
    // it's Rewind, for looking back: on this day, your lines, your numbers.
    REWIND("Rewind", TabIcons.Rewind, TabIcons.RewindOpen),
}

/**
 * The tab bar (1.0.8): three fine line icons of Rivedi's own ([TabIcons]) over their names, on the page's ink with a
 * hairline above. The open one is filled in coral with its name in cream. Nothing slides: the colour changes in place,
 * which says "tap me", while the coral bar that slides belongs to Films | Shows, the one pair you can swipe. Tapping
 * the open tab again takes its list back to the top ([Nav.toTop]).
 */
@Composable
internal fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().onGloballyPositioned { PeekClear.tabs = it }.background(scheme.surface).navigationBarsPadding()) {
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
        Row(Modifier.fillMaxWidth().height(TAB_BAR_HEIGHT).selectableGroup()) {
            Tab.entries.forEach { t ->
                val on = t == tab
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(
                            selected = on,
                            onClick = { onTab(t) },
                            role = androidx.compose.ui.semantics.Role.Tab,
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            // Round, from the icon: a third of the bar lighting up as a block looked crude.
                            indication = androidx.compose.material3.ripple(bounded = false, radius = 44.dp),
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    androidx.compose.material3.Icon(
                        if (on) t.openIcon else t.icon,
                        contentDescription = null, // the name is right under it
                        tint = if (on) Accent.fill else scheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
                    Text(
                        t.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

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

    val canGoBack: Boolean get() = stack.isNotEmpty()

    /** The open page's key ([LocalRouteKey]). */
    val openKey: String get() = stack.lastOrNull()?.toString() ?: "tabs"

    /** Never the same page twice in a row (0.78). */
    fun open(r: Route) { if (stack.lastOrNull() == r) return; stack += r; enter() }

    fun back() { if (stack.isEmpty()) return; stack.removeAt(stack.lastIndex); leave() }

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
) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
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

    BackHandler(enabled = stack.isEmpty() && tab != Tab.DIARY) { tab = Tab.DIARY }

    // Long-press the icon → Keep a line (0.94.47): over whatever is open, so Back returns there.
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
            (kept - live).forEach { saved.removeState(it); ListMemory.forget(it); kept.remove(it) }
        }
        // Opening or closing a page lets go of the keyboard, and focus never lands on what's under it (0.86: a poster
        // tile showed a stuck grey state). A page that wants the keyboard asks once it's in ([FocusWhenIn]).
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(stack.lastOrNull()) { focus.clearFocus(force = true) }
        PageStack(nav) { r -> CompositionLocalProvider(LocalRouteKey provides (r?.toString() ?: "tabs")) {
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
                        bottomBar = { TabBar(tab) { if (it == tab) nav.toTop++ else tab = it } },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            // Each tab keeps its own saved state (0.51), so switching tabs and back lands where you were.
                            val tabSaved = rememberSaveableStateHolder()
                            AnimatedContent(tab, transitionSpec = { Motion.tabs }, label = "tab") { t ->
                                tabSaved.SaveableStateProvider(t.name) {
                                    when (t) {
                                        Tab.DIARY -> DiaryScreen(onLog = { nav.open(Route.Search(SearchFor.LOG)) }, onPast = { nav.open(Route.Search(SearchFor.PAST)) })
                                        Tab.WATCHLIST -> WatchlistScreen(onAdd = { nav.open(Route.Search(SearchFor.WATCHLIST)) }, onPast = { nav.open(Route.Search(SearchFor.PAST)) })
                                        Tab.REWIND -> RewindScreen(onPast = { nav.open(Route.Search(SearchFor.PAST)) })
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
                                is Route.Progress -> ProgressPage(r.watchId)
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
    }
}
