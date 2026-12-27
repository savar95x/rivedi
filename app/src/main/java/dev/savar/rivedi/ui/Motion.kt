package dev.savar.rivedi

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * **How Rivedi moves (1.0.8): one rule.** Every page comes in from the right over the one under it, which drifts a
 * quarter of the way left and dims; Back sends it off to the right again, and follows the finger while you swipe. It
 * makes no difference what was tapped: a row, a card, a button or a menu.
 *
 * Quick since 1.1.0 (the owner, of Instagram's: "it's just, I think, a lot faster than the normal sliding"). For a few
 * days of 1.1.0, in Rivedi Dev, a Gallery poster's page zoomed out of the poster instead; dropped to keep one rule.
 *
 * It replaced five kinds of transition that had grown side by side (a poster flying into its page, a card growing into
 * its page, the crowd's graph moving, a fade-through for search and sharing, a slide for the rest). The owner: "half
 * of the places we allow the posters to zoom … and half of the times we just slide … I would want it to be uniform."
 * Don't give a page a transition of its own again.
 *
 * What isn't a page has its own fixed manner: a swipe moves between the tabs under your finger, a tap on one switches
 * at once ([RivediRoot]), and a long-press lifts (Peek.kt).
 */
internal object Motion {
    /** A page coming in, and going off. Closing is quicker than opening. */
    const val OPEN = 220
    const val BACK = 180

    /** How far the page underneath drifts, as a share of the width, and how much it dims. */
    const val DRIFT = 0.25f
    const val DIM = 0.45f

    /** Material 3's emphasized curve: quick away, a gentle settle. */
    private val curve = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun page(open: Boolean): TweenSpec<Float> = tween(if (open) OPEN else BACK, easing = curve)

    /** Where the page sits while a back swipe is held at [progress] (0–1): it gives easily at first, then resists. */
    fun follow(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return 0.45f * (1f - (1f - p) * (1f - p))
    }

    /** A tab that was tapped, Gmail's way (the owner kept it, 0.95.10): there at once, up from this alpha in 90 ms. */
    const val TAB_FROM = 0.4f
    val tab: TweenSpec<Float> = tween(90)
    /** The coral mark growing out under it. */
    val mark: TweenSpec<Float> = tween(150, easing = curve)

    /** A tab let go of mid-swipe: how it settles, and how far across it has to be to go on without a flick. */
    val tabSettle: SpringSpec<Float> = spring(stiffness = 700f)
    const val TAB_CROSS = 0.35f
}

/** One page on screen: [x] is how far it is from being open (0 in place, 1 gone, off to the right). */
@Stable
class PageLayer internal constructor(val route: Route?, at: Float) {
    internal val x = Animatable(at)
    /** On its way off: Back was pressed. */
    internal var leaving by mutableStateOf(false)
    internal var job: Job? = null
    val key: String = route?.toString() ?: "tabs"

    /**
     * The same for every layer of a page (1.1.0). What a page saves is filed under the hashes of the keys around it, and
     * [PageStack] keys by layer: with a layer's own hash, coming back (a new layer) found nothing under it, so a page
     * forgot all but its scroll position. Two layers are still never equal.
     */
    override fun hashCode(): Int = key.hashCode()
    override fun equals(other: Any?): Boolean = this === other
}

/**
 * Draws [Nav.layers]: the open page, and while something moves, whatever is under it. Moving a page only moves its
 * layer on the GPU: nothing recomposes or lays out during a slide.
 */
@Composable
internal fun PageStack(nav: Nav, page: @Composable (Route?) -> Unit) {
    // Before the pages, so a page's own Back (an open search, unsaved changes, a selection) comes first.
    PredictiveBackHandler(nav.canGoBack) { nav.backSwipe(it) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val layers = nav.layers.toList()
        layers.forEachIndexed { i, l ->
            key(l) {
                val above = layers.drop(i + 1)
                Slid(
                    at = { l.x.value }, covered = { above.maxOfOrNull { 1f - it.x.value } ?: 0f },
                    under = above.isNotEmpty(), inert = above.any { !it.leaving },
                ) {
                    page(l.route)
                }
            }
        }
    }
}

/**
 * A page within a page (the log's date page and recording view, Keep a line's film picker): [over] slides over [under]
 * exactly as a page does, and Back follows the finger, while [under] keeps its state.
 */
@Composable
internal fun OverPage(
    open: Boolean,
    onBack: () -> Unit,
    /** Off when there's nothing under it to go back to: Back is then the whole page's. */
    back: Boolean = true,
    over: @Composable () -> Unit,
    under: @Composable () -> Unit,
) {
    val x = remember { Animatable(if (open) 0f else 1f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) { x.animateTo(if (open) 0f else 1f, Motion.page(open)) }
    val showing by remember { derivedStateOf { x.value < 1f } }
    Box(Modifier.fillMaxSize()) {
        Slid(at = { 0f }, covered = { 1f - x.value }, under = open || showing, inert = open, content = under)
        if (open || showing) Slid(at = { x.value }, covered = { 0f }, under = false, inert = false) {
            over()
        }
    }
    PredictiveBackHandler(open && back) { swipe ->
        try {
            swipe.collect { x.snapTo(Motion.follow(it.progress)) }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { x.animateTo(0f, Motion.page(true)) }
            throw e
        }
    }
}

/** One page: sliding ([at], 0–1 to the right), or under another ([covered], 0–1), drifting aside. */
@Composable
private fun Slid(
    at: () -> Float, covered: () -> Float, under: Boolean, inert: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val c = covered()
            // Wholly covered: nothing of it shows, so nothing is drawn.
            alpha = if (c >= 1f) 0f else 1f
            translationX = size.width * (at() - Motion.DRIFT * c)
        },
    ) {
        content()
        if (under) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = Motion.DIM * covered() }
                    .background(MaterialTheme.colorScheme.surface)
                    // A second quick tap mustn't open another page through the one coming in.
                    .then(if (inert) Modifier.pointerInput(Unit) {} else Modifier),
            )
        }
    }
}

/** For a page whose film or watch is gone (deleted, finished): goes back once, and only if it's the open page. */
@Composable
internal fun BackWhenGone() {
    val nav = LocalNav.current
    val mine = LocalRouteKey.current
    LaunchedEffect(nav.openKey) { if (nav.openKey == mine) nav.back() }
}

/** Raises the keyboard on a page that opens with it: once the page is in, never sliding up over one still moving. */
@Composable
internal fun FocusWhenIn(focus: FocusRequester, on: Boolean = true) {
    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        delay(Motion.OPEN.toLong())
        runCatching { focus.requestFocus() }
    }
}
