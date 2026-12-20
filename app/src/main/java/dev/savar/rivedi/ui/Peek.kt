package dev.savar.rivedi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Long-press, everywhere (0.93.11, the owner's redesign, "mockup v2"): an **anchored floating window**. It replaced
 * 0.93.2–0.93.10's peek (a poster grown into a card, then an iOS-style menu under it), which the owner found too iOS.
 *
 *  - The pressed poster (or list row) stays exactly where it is and lifts: scale 1.06 for a poster (1.03 for a row,
 *    which is wide), a thin cream outline, a soft shadow, a faint halo in the poster's glow colour behind it. Posters
 *    are low resolution (~220–300 px), so it never grows past that.
 *  - Everything else blurs (10 dp, [peekBackdrop]) and darkens (58 %).
 *  - One floating window, the screen's width less 16 dp a side, 28 dp corners, a hairline, a soft shadow; above the
 *    pressed row when it's in the lower half of the screen, below it otherwise, 14 dp away, inside the safe area. Its
 *    surface is tinted with the poster's glow colour on the edge facing the poster, fading to plain on the far edge.
 *  - Inside: the name in the serif, a muted meta line, your part ([PeekContent.yours]), then three equal buttons
 *    ([PeekAction]: icon over label; [PeekStyle.PRIMARY] filled cream, [PeekStyle.DESTRUCTIVE] in coral).
 *  - Tap the lifted poster: the title page (poster-to-page from it). Tap outside, Back, or swipe the window: dismiss.
 *  - A [PeekAction.collapses] action (Remove) dismisses the window, shrinks the poster away, then acts (Undo toast).
 */

/** How a window button looks: plain (white 7 %), the main action (filled cream), or destructive (coral). */
enum class PeekStyle { PLAIN, PRIMARY, DESTRUCTIVE }

/** One of the window's three buttons. [collapses]: the poster shrinks out of the wall first (Remove). */
class PeekAction(
    val label: String,
    val icon: ImageVector,
    val style: PeekStyle = PeekStyle.PLAIN,
    val collapses: Boolean = false,
    val onClick: () -> Unit,
)

/** What the window says: the name, a muted meta line, your part in it (a row), and its buttons. */
class PeekContent(
    val name: String,
    val meta: String?,
    val yours: (@Composable RowScope.() -> Unit)?,
    val actions: List<PeekAction>,
    /** For a lifted row (0.93.14): the one muted line of what the row doesn't show ([peekRowLine]). */
    val rowLine: String? = null,
)

/**
 * What's lifted (0.93.14), which decides the window's header: **the window adds only what the anchor doesn't show.**
 * A [POSTER] shows nothing but artwork, so the window says the name, the meta line and your part (score and date, or
 * IMDb). A [ROW] already shows the name, date and score, so the window is compact: [PeekContent.rowLine] and the
 * buttons, and the only score on screen is the row's own. A [PILL] (0.94.1, the Diary's rows) gets no window at all:
 * the row lifts on a lighter surface and a pill of the actions floats over or under it ([ActionPill]).
 */
enum class PeekAnchor { POSTER, ROW, PILL }

/**
 * A lifted poster or row ([Nav.peek]). [from]: its full rect in root coordinates (not `boundsInRoot`, which is
 * clipped for one half off screen, 0.93.8). [lifted] draws it again over the blur, at its size: with [shared] as its
 * poster's shared key (so tapping it flies the poster into the page), and [open] for a tap on it.
 */
/**
 * How far the lifted copy is lifted (0.94.13): 0 in place, 1 lifted, on the lift's own spring, out and back. A copy
 * that looks different from the element in place (the Diary row's lighter surface and glow) blends by it, so nothing
 * changes in a single frame when the layer goes.
 */
internal val LocalLiftProgress = androidx.compose.runtime.compositionLocalOf { 1f }

/** A lifted List row's surface (0.94.1): a step lighter than the row in place. */
internal val LIFTED_ROW = Color(0xFF232327)

/**
 * A List row's lifted copy (0.94.1 for the Diary; 0.94.31 the Watchlist's rows and Watching too, the owner: one
 * look): [row] gets the lighter surface and the wash of the poster's colour from its side, both blending in with the
 * lift (0.94.13), and its score pill turns solid on the way ([LocalPillLift]), as on every tinted surface.
 */
@Composable
internal fun LiftedRow(t: Title, row: @Composable (color: Color, tint: Color?) -> Unit) {
    val g = rememberGlow(t).firstOrNull()
    val page = MaterialTheme.colorScheme.surface
    val tint = remember(g, page) { g?.let { it.copy(alpha = heroAlpha(it, LIFTED_ROW, page, 0.30f)) } }
    val lift = LocalLiftProgress.current
    val rest = MaterialTheme.colorScheme.surfaceContainer
    CompositionLocalProvider(LocalPillLift provides lift) {
        row(androidx.compose.ui.graphics.lerp(rest, LIFTED_ROW, lift), tint?.let { it.copy(alpha = it.alpha * lift) })
    }
}

class PeekSpec(
    val key: String,
    val shared: String?,
    val title: Title,
    val from: Rect,
    /** The element's corners where it sits, and lifted; animated corner by corner with the lift (0.93.15). */
    val shape: LiftShape,
    val scale: Float,
    val content: PeekContent,
    val onOpen: () -> Unit,
    val anchor: PeekAnchor = PeekAnchor.POSTER,
    val lifted: @Composable (shared: String?, open: () -> Unit) -> Unit,
)

/** Four corner radii, top start, top end, bottom end, bottom start. */
class Corners(val ts: Dp, val te: Dp, val be: Dp, val bs: Dp) {
    companion object {
        fun all(r: Dp) = Corners(r, r, r, r)
    }
}

/**
 * A lifted element's shape (0.93.15): [from] its corners in place (a grouped row's 24 / 6 dp), [to] lifted (24 dp all
 * round). [at] draws the shape [t] of the way, each corner on its own, on the lift's own curve: no shape changes in a
 * single frame, out or back.
 */
class LiftShape(val from: Corners, val to: Corners) {
    fun at(t: Float, grow: Float = 1f): Shape = RoundedCornerShape(
        topStart = androidx.compose.ui.unit.lerp(from.ts, to.ts, t) * grow,
        topEnd = androidx.compose.ui.unit.lerp(from.te, to.te, t) * grow,
        bottomEnd = androidx.compose.ui.unit.lerp(from.be, to.be, t) * grow,
        bottomStart = androidx.compose.ui.unit.lerp(from.bs, to.bs, t) * grow,
    )

    companion object {
        fun same(r: Dp) = LiftShape(Corners.all(r), Corners.all(r))
    }
}

/** [shape]'s corners in dp, for a [LiftShape] (a `RoundedCornerShape`; anything else reads as square). */
@Composable
internal fun rememberCorners(shape: Shape): Corners {
    val density = LocalDensity.current
    return remember(shape, density) {
        val r = shape as? androidx.compose.foundation.shape.CornerBasedShape ?: return@remember Corners.all(0.dp)
        val big = androidx.compose.ui.geometry.Size(4000f, 4000f)
        fun d(c: androidx.compose.foundation.shape.CornerSize) = with(density) { c.toPx(big, density).toDp() }
        Corners(d(r.topStart), d(r.topEnd), d(r.bottomEnd), d(r.bottomStart))
    }
}

/** Where a liftable poster or row is (its full rect), kept up to date by [liftAnchor]. */
class LiftAnchor { var rect: Rect = Rect.Zero }

@Composable
internal fun rememberLiftAnchor(): LiftAnchor = remember { LiftAnchor() }

/** Tracks the element's rect for [lift], and hides it while it's the one lifted (its copy is drawn over the blur). */
internal fun Modifier.liftAnchor(a: LiftAnchor, lifted: Boolean): Modifier =
    onGloballyPositioned { a.rect = Rect(it.positionInRoot(), it.size.toSize()) }
        .graphicsLayer { alpha = if (lifted) 0f else 1f }

/**
 * What a lifted element must stay behind (0.94.24, the owner's call): the header (the collapsed top bar plus the
 * floating search bar when it shows) and the floating Log / Add button, as the tab bar already was (0.94.5). Each
 * registers its live coordinates; the layer reads them once, when an element lifts, so a detached one (another tab,
 * no button) simply doesn't count.
 */
internal object PeekClear {
    /** The floating search bar ([QuickReturnBar]), inside the page under the top bar. */
    var header: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** The floating button ([FoldingFab]). */
    var fab: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** The tab bar ([TabBar]): a list ends at its top. */
    var tabs: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** What the floating button shows, so [PeekLayer] can draw a sharp copy of it in front ([FabCopy]). */
    var fabFace: FabFace? = null
    /** 1 while a lifted element is still under the floating button: the copy shows and the real one hides (1.0.3). */
    var fabHeld by androidx.compose.runtime.mutableFloatStateOf(0f)

    /** The tab bar's top edge in root px. */
    fun tabsTop(): Float? = tabs?.takeIf { it.isAttached }?.positionInRoot()?.y

    /** The header's bottom edge in root px: the search bar's bottom while it shows, else the top bar's. */
    fun headerBottom(): Float? {
        val c = header?.takeIf { it.isAttached } ?: return null
        val page = c.parentLayoutCoordinates?.takeIf { it.isAttached }?.positionInRoot()?.y ?: 0f
        return maxOf(page, c.localToRoot(Offset(0f, c.size.height.toFloat())).y)
    }

    /** The floating button's rect in root px, wherever it has risen to. */
    fun fabRect(): Rect? {
        val c = fab?.takeIf { it.isAttached } ?: return null
        if (c.size.width == 0) return null
        return Rect(c.positionInRoot(), c.size.toSize())
    }
}

/** Lifts [spec] with a haptic tick (nothing before the element has been laid out). */
internal fun Nav.lift(haptics: HapticFeedback, spec: PeekSpec) {
    if (spec.from.width <= 0f) return
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    peek = spec
}

/** Is [key] the one lifted right now? */
internal fun Nav.isLifted(key: String): Boolean = peek?.key == key

private const val DIM = 0.58f
private val WINDOW_MARGIN = 16.dp
/** 0.94.31: 10 dp, the same as the List's action pill (14 dp left a gap that read as a separate card). */
private val WINDOW_GAP = 10.dp
private val WINDOW_CORNER = 28.dp
private val WINDOW_PAD = 20.dp
/** The action buttons, the same in the pill and the window (0.94.31). */
private val ACTION_HEIGHT = 44.dp
private val SLIDE = 8.dp

/** How far the backdrop blurs at full lift (0.93.11: 10 dp). */
private val PEEK_BLUR = 10.dp

/**
 * The screen behind a lifted poster: blurred by [Nav.peekAmount], read in the draw phase so nothing recomposes while
 * it animates (one GPU blur of the tabs' layer, Android 12+; older phones just dim). A live blur, the owner's call
 * against DESIGN.md's "blur only from posters", for this one moment: ask before spreading it elsewhere.
 */
internal fun Modifier.peekBackdrop(nav: Nav): Modifier = graphicsLayer {
    val r = nav.peekAmount * PEEK_BLUR.toPx()
    renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
}

/**
 * The finger that opened the window, while it's still down (0.94.1): press, drag, release, as in a context menu. The
 * pressed element's [liftDrag] reports it here in root coordinates; the layer lights the button under it and, on a
 * release after a drag, runs that button or closes. A release without a drag leaves the window open for taps.
 */
internal object PeekTouch {
    var finger by mutableStateOf<Offset?>(null)
    var moved by mutableStateOf(false)
    internal var start: Offset = Offset.Zero
    internal var onRelease: ((Offset) -> Unit)? = null
}

/**
 * For a liftable element (0.94.1): once its long-press has lifted it ([Nav.peek] is [key]), the rest of that gesture
 * belongs to the window. Every move is consumed, so the list under it never scrolls, and the finger is reported to
 * [PeekTouch]. Put it outside the element's clickable, so it sees the events after it and before the list.
 */
internal fun Modifier.liftDrag(nav: Nav, key: String, anchor: LiftAnchor): Modifier = pointerInput(key) {
    // A drag means a deliberate move (0.94.27): the finger rolling a little while it's held, or as it lifts off, used
    // to count as one, and letting go then closed the window it had just opened.
    val slop = maxOf(viewConfiguration.touchSlop * 2.5f, 24.dp.toPx())
    awaitEachGesture {
        // Where the press began: a drag is measured from there, not from the first event after the lift (0.94.9).
        val down = anchor.rect.topLeft + awaitFirstDown(requireUnconsumed = false).position
        var held = false
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull() ?: break
            val root = anchor.rect.topLeft + c.position
            if (!held && nav.peek?.key == key) {
                held = true
                PeekTouch.start = down
                PeekTouch.moved = false
            }
            if (held) {
                c.consume()
                if (c.pressed) {
                    PeekTouch.finger = root
                    if (!PeekTouch.moved && (root - PeekTouch.start).getDistance() > slop) PeekTouch.moved = true
                } else {
                    PeekTouch.finger = null
                    PeekTouch.onRelease?.invoke(root)
                    PeekTouch.moved = false
                    break
                }
            } else if (!c.pressed) break
        }
    }
}

/** Where the window goes, decided once when it opens (0.94.1): its near edge, and the lifted row's slide. */
private class Placement {
    /** The window's top (below) or bottom (above) edge in px, fixed at the first measure. */
    var edge: Float? = null
}

private val ACTION_PILL_GAP = 10.dp
/** The tabs' bar at the bottom (56 dp and its hairline), and a collapsed top bar: what a lifted row must clear. */
private val PEEK_TAB_BAR = 57.dp
private val PEEK_TOP_BAR = 64.dp
/** The floating button's corners (Material 3's FAB: 16 dp), for the hole it keeps in the layer. */
private val FAB_CORNER = 16.dp
/** How long the floating button takes to join the blur once a lifted element has come out from under it (1.0.3). */
private const val FAB_HAND_OFF = 120

@Composable
internal fun PeekLayer(nav: Nav) {
    val spec = nav.peek ?: return
    val scope = rememberCoroutineScope()
    val p = remember(spec) { Animatable(0f) }
    // The lifted poster leaving the wall (Remove): 1 → 0.
    val stay = remember(spec) { Animatable(1f) }
    // A row near an edge slides to where it and its pill fit (0.94.1), and back on close.
    val slide = remember(spec) { Animatable(0f) }
    var closing by remember(spec) { mutableStateOf(false) }
    // No overshoot, about 200 ms each way.
    val motion = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    LaunchedEffect(spec) { p.animateTo(1f, motion) }
    LaunchedEffect(p) { snapshotFlow { p.value }.collect { nav.peekAmount = it.coerceIn(0f, 1f) } }
    DisposableEffect(spec) { onDispose { nav.peekAmount = 0f; PeekClear.fabHeld = 0f } }
    fun close(then: (() -> Unit)? = null, collapse: Boolean = false) {
        if (closing) return
        closing = true
        scope.launch {
            launch { slide.animateTo(0f, tween(200)) }
            if (collapse) {
                launch { p.animateTo(0f, motion) }
                stay.animateTo(0f, tween(200))
            } else {
                p.animateTo(0f, motion)
            }
            then?.invoke()
            if (nav.peek === spec) nav.peek = null
        }
    }
    fun open() {
        if (closing) return
        closing = true
        // The page opens over us; the poster flies from the lifted copy (shared key). Let go once the page is there.
        spec.onOpen()
        Bg.scope.launch {
            kotlinx.coroutines.delay(600)
            if (nav.peek === spec) nav.peek = null
        }
    }
    // Buttons, by index, where they are on screen; the one under a held finger is lit.
    val rects = remember(spec) { mutableMapOf<Int, Rect>() }
    val hot by remember(spec) {
        androidx.compose.runtime.derivedStateOf {
            val f = PeekTouch.finger ?: return@derivedStateOf null
            if (!PeekTouch.moved) null else rects.entries.firstOrNull { it.value.contains(f) }?.key
        }
    }
    fun act(a: PeekAction) = close(then = a.onClick, collapse = a.collapses)
    DisposableEffect(spec) {
        PeekTouch.onRelease = { at ->
            // Released after a drag: on a button runs it, anywhere else closes. Without a drag, it stays open.
            if (PeekTouch.moved && !closing) {
                val i = rects.entries.firstOrNull { it.value.contains(at) }?.key
                val a = i?.let { spec.content.actions.getOrNull(it) }
                if (a != null) act(a) else close()
            }
        }
        onDispose { PeekTouch.onRelease = null; PeekTouch.finger = null }
    }
    BackHandler(enabled = !closing) { close() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val glow = rememberGlow(spec.title).firstOrNull()
    val safe = WindowInsets.safeDrawing
    val place = remember(spec) { Placement() }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        val t = p.value.coerceIn(0f, 1f)
        val a0 = spec.from.translate(-origin.x, -origin.y)
        val pill = spec.anchor == PeekAnchor.PILL
        // Where it all goes, decided once (0.94.4: for posters and their window too, not only a row's pill). The window
        // (or pill) sits above the lifted element if it fits, else below; if neither fits where the element is, the
        // element slides to the nearest place where it and its window both sit whole between the top bar and the tab
        // bar. Planned at the window's first measure, when its height is known; nothing shows until then.
        var plan by remember(spec) { mutableStateOf<Pair<Float, Boolean>?>(null) }
        val maxH = constraints.maxHeight
        val maxW = constraints.maxWidth
        // What stays in front (0.94.24): the header above, the tab bar below, and the floating button. All in this
        // layer's coordinates, read once at the lift.
        val tabTop = constraints.maxHeight - safe.getBottom(density) - with(density) { PEEK_TAB_BAR.toPx() }
        val headerBottom = remember(spec) {
            PeekClear.headerBottom()?.minus(origin.y) ?: (safe.getTop(density) + with(density) { PEEK_TOP_BAR.toPx() })
        }
        val fab = remember(spec) { PeekClear.fabRect()?.translate(-origin.x, -origin.y) }
        val air = with(density) { 8.dp.toPx() }
        // The element stays clear of the header, the tab bar and (in its column) the button. The window may sit over
        // the header and the button (0.94.27, the owner's call), only not under the status bar or the tab bar, so the
        // element moves only when it has to (0.94.24 kept the window above the button too, so a poster at the top of an
        // unscrolled list slid far down for no visible reason).
        val topLimit = headerBottom + air
        val tabLimit = tabTop - air
        val winTop = safe.getTop(density) + air
        val winBottom = tabLimit
        val elemBottom = if (fab != null && a0.right + air > fab.left && a0.left - air < fab.right) minOf(tabLimit, fab.top - air) else tabLimit
        fun planFor(wh: Float, g: Float): Pair<Float, Boolean> {
            val e = a0.height * (spec.scale - 1f) / 2f
            val h = a0.height
            fun clamp(lo: Float, hi: Float) = if (hi >= lo) a0.top.coerceIn(lo, hi) else null
            val above = clamp(maxOf(topLimit + e, winTop + wh + g + e), elemBottom - h - e)
            val below = clamp(topLimit + e, minOf(elemBottom - h - e, winBottom - h - e - g - wh))
            // Least movement first; on a tie, the natural side: below for an element in the upper half, else above.
            // 0.94.29, the owner: a top-row poster's window belongs below it, under the thumb, even if that means a
            // small move; the natural side wins unless it moves the element 48 dp more than the other side would.
            val natural = a0.center.y < maxH / 2f
            val sides = listOfNotNull(above?.let { it to false }, below?.let { it to true })
            val least = sides.minOfOrNull { abs(it.first - a0.top) } ?: 0f
            val slack = with(density) { 48.dp.toPx() }
            val choice = sides.firstOrNull { it.second == natural && abs(it.first - a0.top) <= least + slack }
                ?: sides.minByOrNull { abs(it.first - a0.top) }
                // Too tall for either side: at least the element itself comes fully into view.
                ?: ((if (elemBottom - h - e >= topLimit + e) a0.top.coerceIn(topLimit + e, elemBottom - h - e) else a0.top) to (a0.center.y < maxH / 2f))
            return choice.first - a0.top to choice.second
        }
        // Everything the layer draws stays behind the header, the tab bar and the button: an element pressed half
        // under one slides out from behind it, never over it.
        val fabPath = remember(fab) {
            fab?.let { r -> androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(with(density) { FAB_CORNER.toPx() }))) } }
        }
        fun androidx.compose.ui.graphics.drawscope.DrawScope.aboveTabs(draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
            clipRect(bottom = tabTop) { draw() }
        }
        fun androidx.compose.ui.graphics.drawscope.DrawScope.behindBars(draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
            clipRect(top = headerBottom, bottom = tabTop) {
                if (fabPath != null) clipPath(fabPath, androidx.compose.ui.graphics.ClipOp.Difference) { draw() } else draw()
            }
        }
        LaunchedEffect(plan) { plan?.let { if (it.first != 0f && !closing) slide.animateTo(it.first, tween(200)) } }
        val a = a0.translate(0f, slide.value)
        // The dim, and the halo in the poster's colour behind the lifted poster.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = DIM * t))
            // Behind the tab bar only: cut around the button too, the halo left a dark ring there (0.94.29).
            if (glow != null) aboveTabs {
                val r = maxOf(a.width, a.height) * 0.85f
                drawRect(
                    Brush.radialGradient(
                        0f to glow.copy(alpha = 0.55f * t * stay.value),
                        1f to Color.Transparent,
                        center = a.center,
                        radius = r.coerceAtLeast(1f),
                    ),
                )
            }
        }
        // The tab bar always stays in front (0.94.5). The lifted element also stays behind the header and the floating
        // button (0.94.24); its window is free over them (0.94.27).
        Box(Modifier.fillMaxSize().drawWithContent { aboveTabs { this@drawWithContent.drawContent() } }) {
        // The lifted poster or row, where it was, a little larger: outlined in cream, or (a row with its pill) on a
        // lighter surface with a deep shadow; both keep the cream outline (0.94.2).
        val poster = spec.anchor == PeekAnchor.POSTER
        val lift = 1f + (spec.scale - 1f) * t
        val k = (if (poster) 1f else lift) * (0.85f + 0.15f * stay.value)
        val growX = if (!poster) 0.5f else when {
            a0.left < maxW * 0.2f -> 0f
            a0.right > maxW * 0.8f -> 1f
            else -> 0.5f
        }
        // A poster is laid out at its lifted size rather than scaled up to it (0.95.11, the owner: opening a lifted
        // Gallery poster, its cream edge went and it snapped smaller before growing into the page). The flight starts
        // from the poster's laid-out bounds, which a scale doesn't change, so it set off from the tile's size; and the
        // edge was drawn here, where the poster leaves. Now the copy is as big as it looks, draws its own edge
        // ([PeekSpec.lifted], [Poster]'s edge) and its corners scale with it, so the flight starts where it is.
        val grow = if (poster) lift else 1f
        val shapeNow = spec.shape.at(t, grow)
        val e = Rect(
            a.left - a.width * (grow - 1f) * growX,
            a.top - a.height * (grow - 1f) * 0.5f,
            a.right + a.width * (grow - 1f) * (1f - growX),
            a.bottom + a.height * (grow - 1f) * 0.5f,
        )
        Box(Modifier.fillMaxSize().drawWithContent { behindBars { this@drawWithContent.drawContent() } }) {
        Box(
            Modifier
                .offset { IntOffset(e.left.roundToInt(), e.top.roundToInt()) }
                .size(with(density) { e.width.toDp() }, with(density) { e.height.toDp() })
                // A poster in the first or last column grows inwards from its outer edge, so that edge stays in line
                // with the window's (0.94.29, the owner); the middle column and rows grow from the centre.
                .graphicsLayer { scaleX = k; scaleY = k; alpha = stay.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(growX, 0.5f) }
                .shadow((if (pill) 24.dp else 16.dp) * t, shapeNow, ambientColor = Color.Black, spotColor = Color.Black)
                // The cream outline, on a lifted row with its pill too (0.94.2, the owner's call). A poster draws its own.
                .then(if (poster) Modifier else Modifier.border(1.5.dp, Brand.Cream.copy(alpha = 0.85f * t), shapeNow))
                .clip(shapeNow),
        ) {
            // The copy can follow the lift (0.94.13): its surface and glow blend in and out with it, never snapping.
            androidx.compose.runtime.CompositionLocalProvider(LocalLiftProgress provides p.value.coerceIn(0f, 1f)) {
                spec.lifted(spec.shared) { open() }
            }
        }
        }
        // 1.0.3 (the owner): the floating button stays as it is, sharp and in front, while the lifted element is still
        // under it, and only then joins the blur (a 120 ms cross-fade), so it never blurs over a poster coming out from
        // behind it. Closing, the element slides back under it and it sharpens again.
        val face = remember(spec) { PeekClear.fabFace }
        if (fab != null && face != null) {
            val over = e.overlaps(fab)
            val held by androidx.compose.animation.core.animateFloatAsState(if (over) 1f else 0f, tween(FAB_HAND_OFF), label = "fabHeld")
            androidx.compose.runtime.SideEffect { PeekClear.fabHeld = held }
            FabCopy(
                face,
                Modifier
                    .offset { IntOffset(fab.left.roundToInt(), fab.top.roundToInt()) }
                    .size(with(density) { fab.width.toDp() }, with(density) { fab.height.toDp() })
                    .graphicsLayer { alpha = held },
            )
        }
        val gapPx = with(density) { (if (pill) ACTION_PILL_GAP else WINDOW_GAP).toPx() }
        val top = winTop
        val bottom = winBottom
        // Above or below, decided once (0.94.1): it never follows the finger or flips while open.
        val below = plan?.second ?: (a0.center.y < maxH / 2f)
        val w = ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
        // A sliding element shows its window once it has arrived; nothing shows before the plan.
        val arrived = plan?.let { pl -> if (pl.first == 0f) 1f else (slide.value / pl.first).coerceIn(0f, 1f) } ?: 0f
        val shown = if (closing) w else minOf(w, arrived * arrived)
        Layout(
            content = {
                if (pill) {
                    ActionPill(spec.content.actions, glow, below, hot, closing, onRect = { i, r -> rects[i] = r }, act = ::act)
                } else {
                    Window(spec.content, spec.anchor, glow, below, closing, hot, onRect = { i, r -> rects[i] = r }, act = ::act, onOpen = { open() })
                }
            },
            modifier = Modifier
                // 0.94.29, the owner: the window doesn't move under the finger at all (0.94.27's damped drag felt
                // unfinished). As in a system context menu, it closes by a tap outside it or Back.
                .graphicsLayer {
                    alpha = shown
                    translationY = (1f - shown) * SLIDE.toPx() * (if (below) -1f else 1f)
                },
        ) { m, c ->
            val margin = with(density) { WINDOW_MARGIN.roundToPx() }
            val width = c.maxWidth - margin * 2
            val placeable = m.first().measure(if (pill) Constraints(maxWidth = width) else Constraints.fixedWidth(width))
            val pl = plan ?: planFor(placeable.height.toFloat(), gapPx).also { plan = it }
            val under = pl.second
            // The element's final place (after its slide), not where it is mid-slide.
            val final = a0.translate(0f, pl.first)
            val edge = place.edge ?: run {
                // From the lifted element's scaled edge (0.94.25), so the gap is the same at any lift scale.
                val grow = a0.height * (spec.scale - 1f) / 2f
                val want = if (under) final.bottom + grow + gapPx else final.top - grow - gapPx - placeable.height
                val y = want.coerceIn(top, (bottom - placeable.height).coerceAtLeast(top))
                (if (under) y else y + placeable.height).also { place.edge = it }
            }
            val y = (if (under) edge else edge - placeable.height).roundToInt()
            val x = if (pill) (final.center.x - placeable.width / 2f).roundToInt().coerceIn(margin, (c.maxWidth - margin - placeable.width).coerceAtLeast(margin)) else margin
            layout(c.maxWidth, c.maxHeight) { placeable.place(x, y) }
        }
        }
    }
}

/** The action pill over a lifted list row (0.94.1): one rounded pill of icon-and-label buttons, nothing else. */
@Composable
private fun ActionPill(actions: List<PeekAction>, glow: Color?, below: Boolean, hot: Int?, closing: Boolean, onRect: (Int, Rect) -> Unit, act: (PeekAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // 0.94.3, the owner: as polished as the Gallery's window. The same surface, tinted with the poster's colour on the
    // edge facing the row (~30 %, never darker than the page) and plain by the far edge, with the window's hairline.
    val surface = scheme.surfaceContainerHigh
    val tint = remember(glow, surface) { glow?.let { g -> g.copy(alpha = heroAlpha(g, surface, scheme.surface, 0.30f)) } }
    CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
        Row(
            Modifier
                .shadow(20.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(surface)
                .then(
                    if (tint == null) Modifier
                    else Modifier.background(Brush.verticalGradient(if (below) listOf(tint, Color.Transparent) else listOf(Color.Transparent, tint))),
                )
                .border(1.dp, Color.White.copy(alpha = 0.07f), CircleShape)
                // A tap on the pill itself doesn't dismiss it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEachIndexed { i, a ->
                PeekChip(a, enabled = !closing, hot = hot == i, modifier = Modifier.onGloballyPositioned { onRect(i, it.boundsInRoot()) }) { act(a) }
            }
        }
    }
}

/**
 * One action, the same in the List's pill and the Gallery's window (0.94.31, the owner: one family): a round button,
 * icon beside its label. Plain is clear (lit white 12 % under a held finger), the main action a soft white 12 % fill (0.94.33),
 * destructive in coral. [fill] spreads it to an equal share of the row (the window's three).
 */
@Composable
private fun PeekChip(a: PeekAction, enabled: Boolean, hot: Boolean, modifier: Modifier, fill: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (bg, ink) = when (a.style) {
        // 0.94.33, the owner: a solid cream button was the loudest thing over the dimmed, poster-lit screen. The main
        // action is now a soft white 12 % fill with cream text: still the one filled button, never a block of light.
        PeekStyle.PRIMARY -> Color.White.copy(alpha = if (hot) 0.20f else 0.12f) to scheme.onSurface
        PeekStyle.DESTRUCTIVE -> (if (hot) Color.White.copy(alpha = 0.12f) else Color.Transparent) to scheme.error
        PeekStyle.PLAIN -> (if (hot) Color.White.copy(alpha = 0.12f) else Color.Transparent) to scheme.onSurface
    }
    Surface(onClick = onClick, enabled = enabled, shape = CircleShape, color = bg, contentColor = ink, modifier = modifier.height(ACTION_HEIGHT)) {
        Row(
            Modifier.padding(horizontal = if (fill) 8.dp else 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(a.icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(if (fill) 6.dp else 8.dp))
            Text(a.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The floating window itself: tinted on the edge facing the poster, then name, meta, your part and three buttons. */
@Composable
private fun Window(content: PeekContent, anchor: PeekAnchor, glow: Color?, below: Boolean, closing: Boolean, hot: Int?, onRect: (Int, Rect) -> Unit, act: (PeekAction) -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(WINDOW_CORNER)
    val surface = scheme.surfaceContainerHigh
    // The poster's colour mixed in at ~30 % on the facing edge (never darker than the page), plain by the far edge.
    val tint = remember(glow, surface) { glow?.let { g -> g.copy(alpha = heroAlpha(g, surface, scheme.surface, 0.30f)) } }
    val hairline = Color.White.copy(alpha = 0.07f)
    // Tinted by the poster: its score pill is solid (0.93.13).
    CompositionLocalProvider(LocalContentColor provides scheme.onSurface, LocalPillSurface provides PillSurface.TINTED) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(24.dp, shape)
                .clip(shape)
                .background(surface)
                .background(
                    if (tint == null) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    else Brush.verticalGradient(if (below) listOf(tint, Color.Transparent) else listOf(Color.Transparent, tint)),
                )
                .border(1.dp, hairline, shape)
                // A tap on the window (not a button) opens the title's page (0.94.27, the owner's ask).
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = !closing) { onOpen() }
                .padding(WINDOW_PAD),
        ) {
          if (anchor == PeekAnchor.ROW) {
            // A lifted row: the row says the name, date and score; the window adds one line and the buttons.
            if (!content.rowLine.isNullOrBlank()) {
                Text(content.rowLine, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          } else {
            Text(
                content.name,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont, fontSize = 26.sp, lineHeight = 31.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!content.meta.isNullOrBlank()) {
                Text(
                    content.meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            content.yours?.let { y ->
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) { y() }
            }
          }
            if (content.actions.isNotEmpty()) {
                val gap = if (anchor == PeekAnchor.ROW && content.rowLine.isNullOrBlank()) 0.dp else if (anchor == PeekAnchor.ROW) 16.dp else 18.dp
                // 0.94.31: the List's action pill, set into the window (a faint round track, the same buttons), so a
                // poster's window and a row's pill read as one family.
                Row(
                    Modifier.fillMaxWidth().padding(top = gap)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    content.actions.forEachIndexed { i, a ->
                        PeekChip(a, enabled = !closing, hot = hot == i, fill = true, modifier = Modifier.weight(1f).onGloballyPositioned { onRect(i, it.boundsInRoot()) }) { act(a) }
                    }
                }
            }
        }
    }
}

/** "IMDb 7.7" for the window: quiet, the number in cream, semibold. */
@Composable
internal fun RowScope.PeekImdb(score: String) {
    Text("IMDb ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(score, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
}

/** A muted line in the window's "yours" row ("Watched 8 Dec 2026", "Moved on yesterday"). */
@Composable
internal fun PeekMuted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/**
 * The compact window's line for a lifted row (0.93.14): what the row doesn't show. Films: year · director · runtime;
 * shows: years · seasons. [imdb] ("7.7", the Watchlist) is added as "IMDb 7.7".
 */
internal fun peekRowLine(t: Title, imdb: String? = null): String? {
    val parts = if (t.kind == Kind.TV) {
        listOfNotNull(Fmt.years(t, short = true), t.seasons?.let { "$it season" + if (it == 1) "" else "s" })
    } else {
        listOfNotNull(Fmt.years(t, short = true), t.credit.ifBlank { null }, Fmt.length(t))
    }
    return (parts + listOfNotNull(imdb?.let { "IMDb $it" })).joinToString(" · ").ifBlank { null }
}

/** The meta line: year · director · runtime (for shows: run · creators · "8 seasons · 22m"), missing parts skipped. */
internal fun peekMeta(t: Title): String? =
    listOfNotNull(Fmt.years(t, short = true), t.credit.ifBlank { null }, Fmt.length(t, short = true)).joinToString(" · ").ifBlank { null }
