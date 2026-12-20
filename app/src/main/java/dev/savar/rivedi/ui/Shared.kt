@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Poster-to-page (0.50): the poster you tap grows into the title page's header, and Back shrinks it home. The route
 * stack's AnimatedContent sits in a SharedTransitionLayout ([LocalShared]); each page gets its AnimatedContent scope
 * ([LocalPageScope]). A poster that can open its page carries a key unique on its screen ("w:<title>", "d:<watch>",
 * "t:<page>") and opens `Route.TitlePage(id, from = key)`; the page's header takes the same key.
 */
val LocalShared = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun Modifier.posterShared(key: String?, clip: Shape? = null): Modifier {
    if (key == null) return this
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) {
        val state = rememberSharedContentState("poster:$key")
        DisposableEffect(state) {
            PosterFlight.states += state
            onDispose { PosterFlight.states -= state }
        }
        val active = isTransitionActive
        androidx.compose.runtime.LaunchedEffect(active) { if (!active) PosterCorners.clipped -= "poster:$key" }
        // No dip mid-flight (0.94.81, the owner: the poster "fades a bit and comes back, like darkens a bit"). Both
        // copies used to fade at once, so halfway each was half see-through and the dark page showed through them.
        // Now the poster arriving is drawn on top and fades in over the one leaving, which stays solid until the
        // new one is fully there, then goes.
        val incoming = page.transition.targetState == EnterExitState.Visible
        val nav = LocalNav.current
        val fade = PosterTiming.fade(nav.forward)
        this@posterShared.sharedBounds(
            state,
            page,
            enter = fadeIn(tween(fade)),
            exit = fadeOut(tween(40, delayMillis = fade)),
            // Faster (0.95.14, the owner: "make them faster"): about 250 ms to open and 200 ms back, on a set curve,
            // where the default spring took about half a second to settle.
            boundsTransform = remember(nav) { androidx.compose.animation.BoundsTransform { _, _ -> PosterTiming.flight(nav.forward) } },
            zIndexInOverlay = if (incoming) 0.5f else 0f,
            // The poster's corners while it flies (0.95.6, [posterShape]): one clip at its size in flight.
            clipInOverlayDuringTransition = remember(key, clip) { FlightClip("poster:$key", clip ?: androidx.compose.ui.graphics.RectangleShape) },
        )
    }
}

/**
 * Entry card to entry page (0.94.40, the owner's pick): the card or row you tap under Your entries grows into the
 * entry's page, and Back shrinks the page into it. Both carry "entry:<watch>"; the bounds morph on the shared
 * default spring, clipped to the card's 24 dp corners, while the card's content fades out and the page's fades in.
 */
@Composable
fun Modifier.entryShared(watchId: String): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) {
        this@entryShared.sharedBounds(
            rememberSharedContentState("entry:$watchId"),
            page,
            enter = fadeIn(tween(220, delayMillis = 60)),
            exit = fadeOut(tween(120)),
            clipInOverlayDuringTransition = OverlayClip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)),
        )
    }
}

/**
 * How long a poster takes to fly to its page and back (0.95.14, the owner: "definitely make them faster" once tabs
 * switched near instantly): 300 ms to open (250 in 0.95.14), 200 ms back, since closing should feel quicker than opening. The pages
 * cross-fade over the same time ([page]), and the poster arriving fades in over the first four fifths of it ([fade])
 * while the one leaving stays solid under it; before this the flight was the default spring (about half a second
 * to settle) and the copy fade 260 ms.
 */
internal object PosterTiming {
    // 0.95.15 (the owner's pick): the open is 300 ms on a curve that picks up speed before it slows into place. On
    // 0.95.14's 250 ms the poster covered most of the way in its first 100 ms, a jump more than a zoom. Back, a small
    // quick shrink, keeps 200 ms on the quicker-starting curve.
    const val OPEN = 300
    const val BACK = 200
    private val openCurve = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    private val backCurve = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
    fun flight(forward: Boolean) = if (forward) tween<Rect>(OPEN, easing = openCurve) else tween<Rect>(BACK, easing = backCurve)
    fun fade(forward: Boolean) = (if (forward) OPEN else BACK) * 4 / 5
    /** The old page's fade out; the new page then fades in over the rest of the flight. */
    private fun out(forward: Boolean) = if (forward) Through.OUT else 70
    fun pageIn(forward: Boolean) = tween<Float>((if (forward) OPEN else BACK) - out(forward), delayMillis = out(forward))
    fun pageOut(forward: Boolean) = tween<Float>(out(forward))
    /**
     * The tab bar and the Add button over a poster that opens from under them (0.95.21, the owner: "I want the navbar
     * and the button to always stay in front"): they stay solid until the poster has risen clear of them (about 50 ms
     * in), then fade out in 60 ms. Faded with the page from the start, the poster showed through them as it left.
     */
    fun barsOut(forward: Boolean) = if (forward) tween<Float>(60, delayMillis = 50) else pageOut(forward)
    val page: (Boolean) -> androidx.compose.animation.ContentTransform = { forward ->
        fadeIn(pageIn(forward)).togetherWith(fadeOut(pageOut(forward)))
    }
}

/**
 * One corner for both copies of a flying poster (the owner: the corners "snap into more roundedness" at the end).
 * Each copy clipped to its own corner, so the page's rounder copy fading in sat over the tile's squarer one, whose
 * corners showed behind it until it went, and then the poster looked rounder all at once. Each copy says where it
 * rests ([PosterCorners]: its width and corner). 0.95.4 clipped each copy with this shape, which did nothing: the
 * copies are scaled to the flying bounds, not laid out at them, so each only ever saw its own resting size. Since
 * 0.95.6 the shape clips the flight itself ([posterShared]'s overlay clip, given the bounds as they move) and
 * [Poster] drops its own corner while flying: both copies get the corner that goes with the poster's width right
 * now, the tile's at the tile's size easing to the page's at the page's.
 */
@Composable
internal fun posterShape(key: String?, corner: androidx.compose.ui.unit.Dp, width: androidx.compose.ui.unit.Dp): Shape {
    if (key == null || LocalShared.current == null) return RoundedCornerShape(corner)
    val d = LocalDensity.current
    val k = "poster:$key"
    val end = remember(k, corner, width, d) { with(d) { floatArrayOf(width.toPx(), corner.toPx()) } }
    DisposableEffect(k, end) {
        PosterCorners.add(k, end)
        onDispose { PosterCorners.remove(k, end) }
    }
    return remember(k, end) { FlightCorners(k, end[1]) }
}

/** Where each copy of a poster rests, by key: its width and corner in px (see [posterShape]). Main thread only. */
internal object PosterCorners {
    private val ends = HashMap<String, MutableList<FloatArray>>()
    /** Keys whose flight's clip has been used since this flight began ([FlightClip]); cleared when it lands. */
    val clipped = androidx.compose.runtime.mutableStateListOf<String>()
    fun add(key: String, end: FloatArray) { ends.getOrPut(key) { mutableListOf() } += end }
    fun remove(key: String, end: FloatArray) {
        val l = ends[key] ?: return
        l.remove(end)
        if (l.isEmpty()) ends.remove(key)
    }
    /** The corner at [width]: [own] unless two copies are on screen, then eased between theirs by width. */
    fun at(key: String, width: Float, own: Float): Float {
        val l = ends[key] ?: return own
        if (l.size < 2) return own
        val a = l[0]
        val b = l[1]
        val span = b[0] - a[0]
        if (kotlin.math.abs(span) < 1f) return own
        val t = ((width - a[0]) / span).coerceIn(0f, 1f)
        return a[1] + (b[1] - a[1]) * t
    }
}

private class FlightCorners(private val key: String, private val own: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(PosterCorners.at(key, size.width, own))))
}

/**
 * The flight's clip, which also says when it is first asked for (0.95.13, the owner: a Gallery poster's corners
 * snapped on the way back). On a flight's first frame the copies are already drawn without their own corners
 * ([Poster]'s `inFlight`) but this clip isn't applied yet, so for one frame the poster had square corners. Each copy
 * now keeps its own corner until this clip has been used ([PosterCorners.clipped]).
 */
private class FlightClip(private val key: String, private val shape: Shape) : SharedTransitionScope.OverlayClip {
    private val path = androidx.compose.ui.graphics.Path()
    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): androidx.compose.ui.graphics.Path {
        if (key !in PosterCorners.clipped) PosterCorners.clipped += key
        path.reset()
        path.addOutline(shape.createOutline(bounds.size, layoutDirection, density))
        path.translate(bounds.topLeft)
        return path
    }
}

/** Every poster on screen that can fly; one is flying when it and its partner on the other page are both there. */
internal object PosterFlight {
    val states = mutableStateListOf<SharedTransitionScope.SharedContentState>()
    val flying: Boolean get() = states.any { it.isMatchFound }
}

/**
 * The tab bar stays in front of a flying poster (0.94.74, the owner: a poster under the bottom bar "abruptly comes
 * through" it; "fix that" for the bar at the bottom). A shared poster is drawn in the transition's overlay, above both
 * pages; while one flies, the tab bar is drawn there too, one layer up, faded as its page fades (the overlay doesn't
 * see the page's own fade, so the same specs as MainActivity's poster cross-fade). Not while a poster is lifted (the
 * bar sits blurred under it). The floating button too (0.95.21, the owner: "I want the navbar and the button to always
 * stay in front"). Only those two for now: the top bars are still being decided with the owner, and
 * 0.94.54–0.94.68's attempts at them were undone in 0.94.72.
 */
@Composable
internal fun Modifier.aboveFlyingPoster(): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    val nav = LocalNav.current
    val fade by page.transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) PosterTiming.pageIn(nav.forward) else PosterTiming.barsOut(nav.forward)
        },
        label = "aboveFlyingPoster",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    val lifted: () -> Boolean = { shared.isTransitionActive && PosterFlight.flying && nav.peekAmount == 0f }
    return with(shared) {
        this@aboveFlyingPoster
            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f, renderInOverlay = lifted)
            .graphicsLayer { if (lifted()) alpha = fade }
    }
}

/**
 * A poster half under the search bar comes fully into view before it flies (0.94.78, the owner's pick, "Scroll it into
 * view first"). The title page's poster sits where the header and search bar are, so a flying poster has to cross
 * them; what read as a jump was a tile that started (or landed back) partly hidden under the search bar and so passed
 * from behind it to in front. [revealThen] scrolls the list just enough that the tile sits below the search bar as it
 * shows, then opens. On Back the list comes back where it was, with the search bar shown, so the tile lands in view.
 *
 * The same at the bottom (1.0.3, the owner: "I would like that scroll behavior over there as well"): a tile cut off by
 * the tab bar, or (in its column) partly under the floating button, scrolls up until it sits whole above them. At the
 * very end of a list there may be no room to scroll; it opens from where it is. The button doesn't fold for this
 * scroll ([moving]): only the user's own scrolling folds it.
 */
@Stable
internal class Reveal(val requester: BringIntoViewRequester, private val scope: CoroutineScope, private val margin: Float) {
    var coords: LayoutCoordinates? = null

    fun revealThen(open: () -> Unit) {
        val tile = coords?.takeIf { it.isAttached } ?: return open()
        val top = tile.positionInRoot().y
        val bottom = top + tile.size.height
        // Above: the search bar's bottom while it shows (it may be scrolled away now, but it shows again on Back).
        val bar = PeekClear.header?.takeIf { it.isAttached }
        val barTop = bar?.parentLayoutCoordinates?.takeIf { it.isAttached }?.positionInRoot()?.y
        val shown = if (bar != null && barTop != null) barTop + bar.size.height else null
        // Below: the tab bar's top, or the floating button's top when the tile is in its column.
        val tabs = PeekClear.tabsTop()
        val fab = PeekClear.fabRect()
        val left = tile.positionInRoot().x
        val underFab = fab != null && left + tile.size.width > fab.left && left < fab.right && bottom > fab.top
        val floor = listOfNotNull(tabs, fab?.top?.takeIf { underFab }).minOrNull()
        val hiddenAbove = shown != null && top < shown + margin
        val hiddenBelow = floor != null && bottom > floor - margin
        if (!hiddenAbove && !hiddenBelow) return open()
        scope.launch {
            val w = tile.size.width.toFloat()
            val h = tile.size.height.toFloat()
            // A taller rect than the tile, so the list scrolls until it clears the bar above or the bars below.
            val rect = if (hiddenAbove) Rect(0f, -(bar!!.size.height + margin), w, h)
            else Rect(0f, 0f, w, h + ((tabs ?: floor!!) - floor!!) + margin)
            moving = true
            val scroll = launch {
                try { runCatching { requester.bringIntoView(rect) } } finally { moving = false }
            }
            // Open as soon as the tile is clear (1.0.3): the scroll's last fraction of a pixel took ~120 ms more
            // and the tap sat still for it. The scroll finishes under the page.
            fun clear(): Boolean {
                val c = coords?.takeIf { it.isAttached } ?: return true
                val y = c.positionInRoot().y
                // Within half the margin is clear enough: the last few px of the scroll ease out slowly.
                val slack = margin / 2f
                return (!hiddenAbove || y >= shown!! + margin - slack) && (!hiddenBelow || y + c.size.height <= floor!! - margin + slack)
            }
            while (scroll.isActive && !clear()) androidx.compose.runtime.withFrameNanos { }
            open()
        }
    }

    companion object {
        /** True while a tile is being scrolled into view, so the floating button doesn't fold for it. */
        @Volatile var moving = false
    }
}

@Composable
internal fun rememberReveal(): Reveal {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val margin = with(LocalDensity.current) { 8.dp.toPx() }
    return remember(requester, scope, margin) { Reveal(requester, scope, margin) }
}

internal fun Modifier.reveal(r: Reveal): Modifier =
    bringIntoViewRequester(r.requester).onGloballyPositioned { r.coords = it }
