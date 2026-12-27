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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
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
 *  - A pressed poster lifts where it is ([PeekAnchor.POSTER]); a Diary row stays just as it is ([PeekAnchor.ROW]).
 *  - Everything else blurs ([peekBackdrop]) and darkens (58 %).
 *  - The menu is words on the page (1.1.0, the owner: the card and the pill were "too heavy"): no surface, border, shadow,
 *    icons or tint. A soft band of the dimmed page behind them hides what they'd be read over ([band]).
 *  - Tap what you held, outside it, or Back: dismiss (1.1.0, the owner: as in WhatsApp). Tap a poster's name: the title page,
 *    which slides in while the lift settles under it.
 *  - A [PeekAction.collapses] action (Remove) dismisses the menu, shrinks the poster away, then acts (Undo toast).
 */

/** One of the menu's words. [collapses]: the poster shrinks out of the wall first (Remove). */
class PeekAction(
    val label: String,
    val collapses: Boolean = false,
    /** Opens a page (1.0.8): it comes in at once, over the lift settling back, instead of after it. */
    val opens: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * What the menu says: its words, and for a poster, which shows nothing but artwork, the name, a line of facts ([meta]) and
 * where you are in a show you're watching ([progress]). A row says all that itself.
 */
class PeekContent(
    val actions: List<PeekAction>,
    val name: String? = null,
    val meta: String? = null,
    val progress: String? = null,
)

/**
 * What's pressed. A [POSTER] lifts, with its name and the words under or over it. A [ROW] (the Diary's) isn't lifted at
 * all (1.1.0, the owner: a box, an outline and a poster's colour made no sense on a list without any): it stays as it is,
 * with the words under it. It slides only from behind a bar or the button.
 */
enum class PeekAnchor { POSTER, ROW }

/**
 * A lifted poster or row ([Nav.peek]). [from]: its full rect in root coordinates (not `boundsInRoot`, which is
 * clipped for one half off screen, 0.93.8). [lifted] draws it again over the blur, at its size, given what a tap on it
 * does: put it back.
 */
/**
 * How far the lifted copy is lifted (0.94.13): 0 in place, 1 lifted, on the lift's own spring, out and back. A copy
 * that looks different from the element in place (the Diary row, out of its timeline) blends by it, so nothing
 * changes in a single frame when the layer goes.
 */
internal val LocalLiftProgress = androidx.compose.runtime.compositionLocalOf { 1f }

class PeekSpec(
    val key: String,
    val title: Title,
    val from: Rect,
    /** The element's corners where it sits, and lifted; animated corner by corner with the lift (0.93.15). */
    val shape: LiftShape,
    val scale: Float,
    val content: PeekContent,
    val onOpen: () -> Unit,
    val anchor: PeekAnchor = PeekAnchor.POSTER,
    /** Where a [PeekAnchor.ROW]'s words start, from the row's left edge: in line with its name. */
    val start: Dp = 0.dp,
    val lifted: @Composable (close: () -> Unit) -> Unit,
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
    /** The tab on screen: the ones beside it are kept ready with headers and buttons of their own (1.1.0). */
    var tab: Tab? = null
    /** The floating search bar ([QuickReturnBar]), inside the page under the top bar. */
    val headers = mutableMapOf<Tab?, androidx.compose.ui.layout.LayoutCoordinates>()
    private val header get() = headers[tab]
    /** The floating button ([FoldingFab]). */
    val fabs = mutableMapOf<Tab?, androidx.compose.ui.layout.LayoutCoordinates>()
    private val fab get() = fabs[tab]
    /** The tab bar ([TabBar]): a list ends at its top. */
    var tabs: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** What the floating button shows, so [PeekLayer] can draw a sharp copy of it in front ([FabCopy]). */
    val fabFaces = mutableMapOf<Tab?, FabFace>()
    val fabFace: FabFace? get() = fabFaces[tab]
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

/** The page as it looks around a lifted row, [t] of the way: a row that has to slide covers what it slides over, and one
 *  that doesn't shows no edge. */
internal fun dimmedPage(page: Color, t: Float): Color = Color.Black.copy(alpha = DIM * t.coerceIn(0f, 1f)).compositeOver(page)
private val WINDOW_MARGIN = 16.dp
private val WINDOW_GAP = 10.dp
/** Each word's touch height, and the room beside it; the first and last reach past the text they line up with. */
private val WORD_HEIGHT = 48.dp
private val WORD_PAD = 15.dp
/** How softly the band behind the words ends, and how much further it reaches past a row's, over the whole next entry. */
private val BAND_FADE = 32.dp
private val BAND_ROW = 20.dp
private val SLIDE = 8.dp

/** How far the backdrop blurs at full lift behind a poster. */
private val PEEK_BLUR = 7.dp
/** Behind a Diary row it's just enough that what shows around the actions doesn't read as text. */
private val PEEK_BLUR_ROW = 4.dp

/**
 * The screen behind a lifted poster: blurred by [Nav.peekAmount], read in the draw phase so nothing recomposes while
 * it animates (one GPU blur of the tabs' layer, Android 12+; older phones just dim). A live blur, the owner's call
 * against DESIGN.md's "blur only from posters", for this one moment: ask before spreading it elsewhere.
 */
internal fun Modifier.peekBackdrop(nav: Nav): Modifier = graphicsLayer {
    val r = nav.peekAmount * (if (nav.peek?.anchor == PeekAnchor.ROW) PEEK_BLUR_ROW else PEEK_BLUR).toPx()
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

/** The tab bar and its hairline, and a collapsed top bar: what a lifted row must clear. */
private val PEEK_TAB_BAR = TAB_BAR_HEIGHT + 1.dp
private val PEEK_TOP_BAR = 64.dp
/** How long the floating button takes to join the blur once a lifted element has come out from under it (1.0.3). */
private const val FAB_HAND_OFF = 120

@Composable
internal fun PeekLayer(nav: Nav) {
    val spec = nav.peek ?: return
    val scope = rememberCoroutineScope()
    val p = remember(spec) { Animatable(0f) }
    // The lifted poster leaving the wall (Remove): 1 → 0.
    val stay = remember(spec) { Animatable(1f) }
    // A row near an edge slides to where it and its words fit (0.94.1), and back on close.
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
    /** Opens a page from the lift: the page comes in now and the lift settles back under it, gone once it's covered ([Nav]). */
    fun leave(open: () -> Unit) {
        if (closing) return
        closing = true
        open()
        scope.launch { launch { slide.animateTo(0f, tween(200)) }; p.animateTo(0f, motion) }
    }
    fun open() = leave(spec.onOpen)
    // Buttons, by index, where they are on screen; the one under a held finger is lit.
    val rects = remember(spec) { mutableMapOf<Int, Rect>() }
    val hot by remember(spec) {
        androidx.compose.runtime.derivedStateOf {
            val f = PeekTouch.finger ?: return@derivedStateOf null
            if (!PeekTouch.moved) null else rects.entries.firstOrNull { it.value.contains(f) }?.key
        }
    }
    fun act(a: PeekAction) = if (a.opens) leave(a.onClick) else close(then = a.onClick, collapse = a.collapses)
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
    val page = MaterialTheme.colorScheme.surface
    val safe = WindowInsets.safeDrawing
    val place = remember(spec) { Placement() }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        val t = p.value.coerceIn(0f, 1f)
        val a0 = spec.from.translate(-origin.x, -origin.y)
        val row = spec.anchor == PeekAnchor.ROW
        // Where it all goes, decided once (0.94.4: for posters and their window too, not only a row). The menu
        // sits above the lifted element if it fits, else below; if neither fits where the element is, the
        // element slides to the nearest place where it and its window both sit whole between the top bar and the tab
        // bar. Planned at the window's first measure, when its height is known; nothing shows until then.
        var plan by remember(spec) { mutableStateOf<Pair<Float, Boolean>?>(null) }
        // The words' top and bottom, once placed.
        var words by remember(spec) { mutableStateOf<Pair<Float, Float>?>(null) }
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
        // With the header away the posters run under the clock (1.1.0); a lifted one keeps clear of it.
        val topLimit = maxOf(headerBottom, safe.getTop(density).toFloat()) + air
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
            // A row's actions go under it wherever they fit without moving it.
            val natural = row || a0.center.y < maxH / 2f
            val sides = listOfNotNull(above?.let { it to false }, below?.let { it to true })
            val least = sides.minOfOrNull { abs(it.first - a0.top) } ?: 0f
            val slack = if (row) 0f else with(density) { 48.dp.toPx() }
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
        val w = ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
        // A sliding element shows its words once it has arrived; nothing shows before the plan.
        val arrived = plan?.let { pl -> if (pl.first == 0f) 1f else (slide.value / pl.first).coerceIn(0f, 1f) } ?: 0f
        val shown = if (closing) w else minOf(w, arrived * arrived)
        // Above or below, decided once (0.94.1): it never follows the finger or flips while open.
        val below = plan?.second ?: (row || a0.center.y < maxH / 2f)
        // The dim, and the band the words are read on.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = DIM * t))
            words?.let { (from, to) -> aboveTabs { band(dimmedPage(page, t), shown, from - if (row && !below) BAND_ROW.toPx() else 0f, to + if (row && below) BAND_ROW.toPx() else 0f) } }
        }
        // The tab bar always stays in front (0.94.5). The lifted element also stays behind the header and the floating
        // button (0.94.24); its window is free over them (0.94.27).
        Box(Modifier.fillMaxSize().drawWithContent { aboveTabs { this@drawWithContent.drawContent() } }) {
        // The lifted poster, where it was, a little larger; a Diary row as it is.
        val poster = !row
        val lift = 1f + (spec.scale - 1f) * t
        val k = (if (poster) 1f else lift) * (0.85f + 0.15f * stay.value)
        val growX = if (!poster) 0.5f else when {
            a0.left < maxW * 0.2f -> 0f
            a0.right > maxW * 0.8f -> 1f
            else -> 0.5f
        }
        // A poster is laid out at its lifted size rather than scaled up to it (0.95.11).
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
                .shadow(if (row) 0.dp else 16.dp * t, shapeNow, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shapeNow),
        ) {
            // The copy can follow the lift (0.94.13): what differs from the element in place blends in and out with it, never snapping.
            androidx.compose.runtime.CompositionLocalProvider(LocalLiftProgress provides p.value.coerceIn(0f, 1f)) {
                spec.lifted { close() }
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
            // Where the words' band would cut the button in two, it goes as they come.
            val reach = with(density) { (BAND_FADE + if (row) BAND_ROW else 0.dp).toPx() }
            val cut = words?.let { (from, to) -> from - reach < fab.bottom && to + reach > fab.top } == true
            val gone = maxOf(held, if (cut) shown else 0f)
            androidx.compose.runtime.SideEffect { PeekClear.fabHeld = gone }
            FabCopy(
                face,
                Modifier
                    .offset { IntOffset(fab.left.roundToInt(), fab.top.roundToInt()) }
                    .size(with(density) { fab.width.toDp() }, with(density) { fab.height.toDp() })
                    .graphicsLayer { alpha = held },
            )
        }
        // A row's own padding is its gap.
        val gapPx = if (row) 0f else with(density) { WINDOW_GAP.toPx() }
        val top = winTop
        val bottom = winBottom
        // A poster in the first or last column has its words from that edge, so they never run off the screen.
        val side = if (row || growX == 0f) Alignment.Start else if (growX == 1f) Alignment.End else Alignment.CenterHorizontally
        Layout(
            content = {
                Window(spec.content, side, closing, hot, onRect = { i, r -> rects[i] = r }, act = ::act, onOpen = if (row) ({}) else ({ open() }))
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
            val placeable = m.first().measure(Constraints(maxWidth = width))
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
            val pad = with(density) { WORD_PAD.toPx() }
            val x = when {
                row -> final.left + with(density) { spec.start.toPx() } - pad
                side == Alignment.Start -> final.left - pad
                side == Alignment.End -> final.right + pad - placeable.width
                else -> final.center.x - placeable.width / 2f
            }.roundToInt().coerceIn(0, (c.maxWidth - placeable.width).coerceAtLeast(0))
            (y.toFloat() to (y + placeable.height).toFloat()).let { if (words != it) words = it }
            layout(c.maxWidth, c.maxHeight) { placeable.place(x, y) }
        }
        }
    }
}

/** The page around the words, solid from [from] to [to] and fading out past both. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.band(page: Color, alpha: Float, from: Float, to: Float) {
    val fade = BAND_FADE.toPx()
    val top = from - fade
    val h = to + fade - top
    if (alpha <= 0f || h <= 0f) return
    val solid = page.copy(alpha = alpha)
    val clear = page.copy(alpha = 0f)
    drawRect(
        Brush.verticalGradient(0f to clear, fade / h to solid, 1f - fade / h to solid, 1f to clear, startY = top, endY = top + h),
        topLeft = Offset(0f, top),
        size = androidx.compose.ui.geometry.Size(size.width, h),
    )
}

/** The menu: a poster's name and facts, then the words, all lined up on [side]. */
@Composable
private fun Window(content: PeekContent, side: Alignment.Horizontal, closing: Boolean, hot: Int?, onRect: (Int, Rect) -> Unit, act: (PeekAction) -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val align = when (side) { Alignment.Start -> TextAlign.Start; Alignment.End -> TextAlign.End; else -> TextAlign.Center }
    Column(
        // A tap beside the words opens the title's page (0.94.27, the owner's ask).
        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = !closing) { onOpen() },
        horizontalAlignment = side,
    ) {
        if (content.name != null) {
            Text(
                content.name,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                color = scheme.onSurface,
                textAlign = align,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = WORD_PAD),
            )
        }
        listOfNotNull(content.meta, content.progress).forEach {
            Text(
                it,
                style = rowSub().copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp),
                color = scheme.onSurfaceVariant,
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = WORD_PAD).padding(top = 3.dp),
            )
        }
        Row {
            content.actions.forEachIndexed { i, a ->
                PeekWord(a, enabled = !closing, hot = hot == i, modifier = Modifier.onGloballyPositioned { onRect(i, it.boundsInRoot()) }) { act(a) }
            }
        }
    }
}

/** One action: its word, lit only under a finger. */
@Composable
private fun PeekWord(a: PeekAction, enabled: Boolean, hot: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(WORD_HEIGHT).clip(CircleShape)
            .background(if (hot) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = WORD_PAD),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            a.label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false,
        )
    }
}

/** The menu's line of facts: a film's year and length, a show's run and seasons, then "IMDb 7.7" when known; missing parts skipped. */
internal fun peekMeta(t: Title, imdb: String? = null): String? = listOfNotNull(
    Fmt.years(t, short = true),
    if (t.kind == Kind.TV) t.seasons?.let { "$it season" + if (it == 1) "" else "s" } else Fmt.length(t, short = true),
    imdb?.let { "IMDb $it" },
).joinToString(" · ").ifBlank { null }
