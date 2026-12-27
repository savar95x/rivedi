@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import kotlinx.coroutines.ensureActive
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.draggable
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Settings building blocks shared with Minutia and Hiatus, so the apps look and behave alike.

/** Collects the rows of a [Group]; rows can be added conditionally. */
internal class GroupScope {
    val items = mutableListOf<@Composable () -> Unit>()
    fun item(content: @Composable () -> Unit) { items += content }
}

/**
 * Material 3 Expressive list group (Android 16 Settings style): each row is its own tonal container,
 * 2dp apart, with large corners on the outside of the group and small corners between rows.
 */
@Composable
/** [color]: the rows' fill, surfaceContainer unless given (the log's top rows are translucent over the glow, 0.59). */
internal fun Group(title: String? = null, modifier: Modifier = Modifier, color: Color? = null, build: GroupScope.() -> Unit) {
    val items = GroupScope().apply(build).items
    if (items.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            // Small muted grey caps (0.52), like the rest of the app's section labels.
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = CONTENT_INSET, bottom = 8.dp),
            )
        }
        Column(
            Modifier.fillMaxWidth().animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { i, content ->
                Surface(
                    color = color ?: MaterialTheme.colorScheme.surfaceContainer,
                    shape = groupShape(i, items.size),
                    modifier = Modifier.fillMaxWidth(),
                ) { content() }
            }
        }
    }
}

internal fun groupShape(i: Int, count: Int): RoundedCornerShape {
    val big = 24.dp
    val small = 6.dp
    return RoundedCornerShape(
        topStart = if (i == 0) big else small,
        topEnd = if (i == 0) big else small,
        bottomStart = if (i == count - 1) big else small,
        bottomEnd = if (i == count - 1) big else small,
    )
}

/** Padding for free-form content (chips, pickers) inside a group row. */
@Composable
internal fun Pad(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), content = content)
}

/** Material 3 single-choice segmented buttons. */
@Composable
internal fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                colors = segmentColors(),
            ) { Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Material filter chip: selected chips show a leading check. */
@Composable
internal fun Chip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        colors = chipColors(),
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

internal fun openUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * A screen with Material 3's large title bar: the title starts big and shrinks into the top bar as you scroll
 * (exit-until-collapsed), like Settings on Android 16 and the sibling apps. [onBack] adds a back arrow.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    /** A line under the big title (Material 3 Expressive's flexible large bar), "6 films in 2026". */
    subtitle: String? = null,
    /** Makes the subtitle a link ("14 films in 2026 ›"). */
    onSubtitle: (() -> Unit)? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    /** A big serif title, smaller serif once collapsed (0.50): the tabs, Tonight and Lines. */
    serif: Boolean = false,
    /** Drawn behind the whole page, under the bar (a film's glow); the bar goes clear over it. */
    backdrop: (@Composable () -> Unit)? = null,
    /** A small, fixed bar instead of the large collapsing title (0.64): task screens (Log, Edit) start right below it. */
    small: Boolean = false,
    /**
     * The tabs' (1.1.0): the collapsed bar leaves as you scroll down ([QuickBarState]). The content then reaches up
     * behind it, so its list pads its own top by [headerHeight].
     */
    header: QuickBarState? = null,
    /** The tab's search field ([QuickReturnBar]): under the large title at the top, and in the bar's own row once you've scrolled. */
    search: (@Composable () -> Unit)? = null,
    /** Beside the large title, at the right edge, gone once it collapses (1.1.0: Rewind's period). */
    titleEnd: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = if (small) TopAppBarDefaults.pinnedScrollBehavior()
        // A tab's title never stops halfway: [finishTitle] sees to it, with the search bar and the list.
        else if (header != null) TopAppBarDefaults.exitUntilCollapsedScrollBehavior(snapAnimationSpec = null, flingAnimationSpec = null)
        else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val barType = remember(type, serif) {
        if (!serif) type else type.copy(
            // Expanded (the large bars use headlineMedium / displaySmall) and collapsed (titleLarge), in the serif.
            headlineMedium = type.headlineMedium.copy(fontFamily = QuoteFont, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal),
            displaySmall = type.displaySmall.copy(fontFamily = QuoteFont, fontWeight = FontWeight.Normal),
            titleLarge = type.titleLarge.copy(fontFamily = QuoteFont, fontSize = 24.sp, fontWeight = FontWeight.Normal),
        )
    }
    if (backdrop != null) Box(Modifier.fillMaxSize().background(scheme.surface)) { backdrop() }
    if (header != null) {
        val barPx = with(androidx.compose.ui.platform.LocalDensity.current) { TOP_BAR.toPx() }
        val statusPx = with(androidx.compose.ui.platform.LocalDensity.current) { TopAppBarDefaults.windowInsets.asPaddingValues().calculateTopPadding().toPx() }
        androidx.compose.runtime.SideEffect { header.bar = barPx; header.status = statusPx; header.searchable = search != null; header.title = scroll.state }
        LaunchedEffect(header.pinned, header.returning) { if (header.pinned || header.returning) header.settle(0f) }
    }
    // The big title belongs to the top of the list. A list moved from code (put back in its place, or grown above) takes
    // the bar with it, so the title and its button never float over a scrolled page.
    if (header != null) LaunchedEffect(scroll, header) {
        androidx.compose.runtime.snapshotFlow {
            val l = header.list
            l != null && l.canScrollBackward && !l.isScrollInProgress && scroll.state.heightOffset > scroll.state.heightOffsetLimit
        }.collect { if (it) scroll.state.heightOffset = scroll.state.heightOffsetLimit }
    }
    if (header != null) {
        LaunchedEffect(header) { header.finishTitle() }
        // The open tab tapped again ([TopOnReselect]) wants the real top, big title and all.
        val nav = LocalNav.current
        val tabOpen = androidx.compose.runtime.rememberUpdatedState(LocalTabOpen.current)
        LaunchedEffect(header) { androidx.compose.runtime.snapshotFlow { nav.toTop }.drop(1).collect { if (tabOpen.value) header.goTop() } }
    }
    val under = if (header != null) headerHeight() else 0.dp
    Scaffold(
        modifier = Modifier.fillMaxSize().then(if (header != null) Modifier.nestedScroll(header.connection) else Modifier).nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = if (backdrop != null) Color.Transparent else scheme.surface,
        // Said outright: a clear container has no content colour of its own, and text would fall back to black.
        contentColor = scheme.onSurface,
        topBar = { MaterialTheme(typography = barType) {
            val colors = if (header != null) {
                // Clear: [headerGround] draws what the header sits on.
                TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
            } else if (backdrop != null) {
                // Clear over the glow at the top; the page's own colour once content scrolls under it (0.59), so nothing
                // runs under the title (the glow has scrolled away by then).
                TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = scheme.surface)
            } else {
                // Material's own scrolled tint, as in 1.0.0; Pure black stays black.
                if (ThemePrefs.pureBlack) TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface, scrolledContainerColor = scheme.surface)
                else TopAppBarDefaults.topAppBarColors()
            }
            val backArrow: @Composable () -> Unit = {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            }
            if (small) {
                androidx.compose.material3.TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = backArrow,
                    actions = actions,
                    scrollBehavior = scroll,
                    windowInsets = TopAppBarDefaults.windowInsets,
                    colors = colors,
                )
            } else if (subtitle != null) {
                LargeFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = {
                        Text(
                            if (onSubtitle != null) "$subtitle  ›" else subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (onSubtitle != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSubtitle) else Modifier,
                        )
                    },
                    navigationIcon = backArrow,
                    actions = actions,
                    scrollBehavior = scroll,
                    windowInsets = TopAppBarDefaults.windowInsets,
                    colors = colors,
                )
            } else Box(if (header != null) Modifier.drawBehind { headerGround(header, scheme.surface, scheme.outlineVariant.copy(alpha = 0.6f)) } else Modifier) {
                LargeTopAppBar(
                    modifier = if (header != null) Modifier.graphicsLayer { translationY = header.shown(); alpha = header.melt(header.status + header.bar / 2f, MELT.toPx()) } else Modifier,
                    title = {
                        // The bar draws this twice: large (headlineMedium) and collapsed (titleLarge). With a search bar the
                        // collapsed one isn't seen: that row is the search bar's.
                        val small = androidx.compose.material3.LocalTextStyle.current.fontSize == MaterialTheme.typography.titleLarge.fontSize
                        if (!small && titleEnd != null) {
                            // 12 dp: with the bar's own 4 the button ends on the cards' edge.
                            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                titleEnd()
                            }
                        } else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (small && search != null) Modifier.graphicsLayer { alpha = 0f } else Modifier)
                    },
                    navigationIcon = backArrow,
                    actions = { if (header == null) actions() else Row(Modifier.onSizeChanged { header.actions = it.width.toFloat() }, verticalAlignment = Alignment.CenterVertically) { actions() } },
                    scrollBehavior = scroll,
                    // The bar reaches up behind the status bar, so its colour (black, or the scrolled tint) fills it too.
                    windowInsets = TopAppBarDefaults.windowInsets,
                    colors = colors,
                )
            }
        } },
        content = { pad ->
            if (header == null) content(pad)
            else Box(Modifier.fillMaxSize().graphicsLayer { translationY = -header.lack() }) {
                content(PaddingValues(top = (pad.calculateTopPadding() - under).coerceAtLeast(0.dp), bottom = pad.calculateBottomPadding()))
            }
        },
    )
    // Over the bar, not in the page under it: a bar takes every tap on it, and the field sits in its row.
    if (header != null && search != null) QuickReturnBar(header, { scroll.state.heightOffset - scroll.state.heightOffsetLimit }, search)
}

/**
 * Gmail's shrinking button: folds to its icon while you scroll down the list and opens again when you scroll back
 * up. Put [connection] on a container around the list (it only watches, never consumes). Small jitters are
 * ignored: it takes a deliberate 24 dp of travel either way to switch.
 */
internal class FabState(private val threshold: Float) {
    var expanded by mutableStateOf(true)
    private var travel = 0f
    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            val dy = available.y
            if (dy == 0f) return androidx.compose.ui.geometry.Offset.Zero
            if ((dy < 0) != (travel < 0)) travel = 0f
            travel += dy
            if (travel < -threshold) expanded = false else if (travel > threshold) expanded = true
            return androidx.compose.ui.geometry.Offset.Zero
        }
    }
}

@Composable
internal fun rememberFabState(): FabState {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    return remember { FabState(px) }
}

/** What the floating button shows, so [PeekLayer] can draw it again in front of a lift (1.0.3). */
@androidx.compose.runtime.Immutable
internal data class FabFace(val icon: ImageVector, val text: String, val expanded: Boolean)

/**
 * A still copy of the floating button, at its size: the same cream surface, shadow, icon and label, not clickable.
 * [PeekLayer] draws it in front of a lifted poster that's still under the button (1.0.3).
 */
@Composable
internal fun FabCopy(face: FabFace, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(FAB_CORNER),
        color = Accent.action,
        contentColor = Accent.onAction,
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(face.icon, null)
            if (face.expanded) Text(face.text, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
        }
    }
}

/** The floating button's corners (1.1.0, the owner): Material You's squircle, not a full pill. */
internal val FAB_CORNER = 16.dp

/**
 * The extended FAB, folding the way it should: the label fades out first and the button closes up around the icon
 * on the theme's spring (M3's own clips the label as it shrinks, which reads as "Lo…"). Opening reverses it.
 */
@Composable
internal fun FoldingFab(expanded: Boolean, icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val motion = MaterialTheme.motionScheme
    // Rises over a message at the bottom and settles back after (0.93.1, as Gmail does), never covered by it.
    val lift by androidx.compose.animation.core.animateDpAsState(LocalNav.current.lift, motion.defaultSpatialSpec(), label = "lift")
    // Behind a lifted poster the screen blurs, and the button's shadow blurred into a dark ring around it (0.94.25,
    // the owner): the shadow fades out as the lift comes in, and back after.
    // 1.0.3 (the owner: the button "starts to get blurry or change its form even before the poster is out of its
    // view"): while a lifted poster is still under it, the button keeps its shadow and a sharp copy of it is drawn in
    // front of the lift ([PeekClear.fabHeld], [PeekLayer]); it blurs only once the poster has come out from under it.
    val nav = LocalNav.current
    val held = if (nav.peek != null) PeekClear.fabHeld else 0f
    val flat = 1f - nav.peekAmount * (1f - held)
    val face = FabFace(icon, text, expanded)
    val tab = LocalTab.current
    androidx.compose.runtime.SideEffect { PeekClear.fabFaces[tab] = face }
    val elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
        defaultElevation = 6.dp * flat, pressedElevation = 6.dp * flat, focusedElevation = 6.dp * flat, hoveredElevation = 8.dp * flat,
    )
    androidx.compose.material3.FloatingActionButton(onClick = onClick, elevation = elevation, shape = RoundedCornerShape(FAB_CORNER), modifier = modifier.offset { androidx.compose.ui.unit.IntOffset(0, -lift.roundToPx()) }.onGloballyPositioned { PeekClear.fabs[tab] = it }
        // The real button (blurred with the screen) hides while its sharp copy stands in front of a lift.
        .graphicsLayer { alpha = if (nav.peek != null) 1f - PeekClear.fabHeld else 1f }, containerColor = Accent.action, contentColor = Accent.onAction) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, if (expanded) null else text)
            androidx.compose.animation.AnimatedVisibility(
                visible = expanded,
                enter = androidx.compose.animation.expandHorizontally(motion.defaultSpatialSpec(), expandFrom = Alignment.Start) +
                    androidx.compose.animation.fadeIn(motion.slowEffectsSpec()),
                exit = androidx.compose.animation.shrinkHorizontally(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Start) +
                    androidx.compose.animation.fadeOut(motion.fastEffectsSpec()),
            ) {
                Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
            }
        }
    }
}

/**
 * Messages at the bottom (0.93.1, the owner's ask: Gmail's way). The message takes the bottom of the screen and the
 * floating button rises above it ([Nav.lift], read by [FoldingFab]); a swipe to the right dismisses it.
 */
@Composable
internal fun RivediSnackbarHost(state: androidx.compose.material3.SnackbarHostState) {
    val nav = LocalNav.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.material3.SnackbarHost(
        state,
        Modifier.onSizeChanged { size ->
            // The snackbar draws 12 dp in from the host's edge; the button's own 16 dp margin sits over that.
            nav.lift = with(density) { (size.height.toDp() - 12.dp).coerceAtLeast(0.dp) }
        },
    ) { data -> SwipeAway(onGone = { data.dismiss() }) { androidx.compose.material3.Snackbar(data) } }
}

/** Swipe right to send it away (0.93.1): past a third of its width, or flung, it slides off; otherwise it springs back. */
@Composable
internal fun SwipeAway(onGone: () -> Unit, content: @Composable () -> Unit) {
    var dx by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    Box(
        Modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .offset { androidx.compose.ui.unit.IntOffset(dx.roundToInt(), 0) }
            .graphicsLayer { alpha = 1f - (dx / width).coerceIn(0f, 1f) * 0.8f }
            .draggable(
                state = androidx.compose.foundation.gestures.rememberDraggableState { d -> dx = (dx + d).coerceAtLeast(0f) },
                orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
                onDragStopped = { v ->
                    val gone = dx > width / 3 || v > 1200f
                    androidx.compose.animation.core.animate(dx, if (gone) width else 0f, animationSpec = if (gone) androidx.compose.animation.core.tween(160) else androidx.compose.animation.core.spring()) { value, _ -> dx = value }
                    if (gone) onGone()
                },
            ),
    ) { content() }
}

/** A scope that outlives screens and sheets: work started there finishes even if the sheet that started it closes. */
internal object Bg {
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
}

/**
 * A scrollbar for long lists: a slim thumb on the right edge that appears while you scroll and fades a second
 * after. Drag it to jump through the list; it widens while held. Hidden (and out of the way of taps) the rest of the
 * time, and absent when everything fits on screen.
 */
@Composable
internal fun ScrollThumb(state: androidx.compose.foundation.lazy.grid.LazyGridState, modifier: Modifier = Modifier) = ScrollThumb(
    scrolling = state.isScrollInProgress,
    total = state.layoutInfo.totalItemsCount,
    visible = state.layoutInfo.visibleItemsInfo.size,
    first = state.firstVisibleItemIndex,
    jump = { state.scrollToItem(it) },
    modifier = modifier,
)

@Composable
internal fun ScrollThumb(state: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier) = ScrollThumb(
    scrolling = state.isScrollInProgress,
    total = state.layoutInfo.totalItemsCount,
    visible = state.layoutInfo.visibleItemsInfo.size,
    first = state.firstVisibleItemIndex,
    jump = { state.scrollToItem(it) },
    modifier = modifier,
)

@Composable
private fun ScrollThumb(scrolling: Boolean, total: Int, visible: Int, first: Int, jump: suspend (Int) -> Unit, modifier: Modifier) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) shown = true else { kotlinx.coroutines.delay(1200); shown = false }
    }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, label = "thumb")
    val span = (total - visible).coerceAtLeast(0)
    if (span == 0 || visible == 0) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbPx = with(density) { 56.dp.toPx() }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxHeight().width(28.dp)) {
        val range = (constraints.maxHeight - thumbPx).coerceAtLeast(1f)
        var held by remember { mutableStateOf(0f) }
        val fraction = if (dragging) held else (first.toFloat() / span).coerceIn(0f, 1f)
        val latestSpan = androidx.compose.runtime.rememberUpdatedState(span)
        val latestRange = androidx.compose.runtime.rememberUpdatedState(range)
        Box(
            Modifier.align(Alignment.TopEnd)
                .offset { androidx.compose.ui.unit.IntOffset(0, (fraction * range).toInt()) }
                .padding(end = 3.dp)
                .width(if (dragging) 8.dp else 4.dp)
                .height(56.dp)
                .graphicsLayer { this.alpha = alpha }
                .background(
                    if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    androidx.compose.foundation.shape.CircleShape,
                ),
        )
        if (shown) {
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    fun go(f: Float) {
                        held = f.coerceIn(0f, 1f)
                        scope.launch { jump(kotlin.math.round(held * latestSpan.value).toInt()) }
                    }
                    detectVerticalDragGestures(
                        onDragStart = { o -> dragging = true; go((o.y - thumbPx / 2) / latestRange.value) },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dy ->
                        change.consume()
                        go(held + dy / latestRange.value)
                    }
                },
            )
        }
    }
}

/**
 * Where every section heading and inline line starts, measured from the card or grid's left edge (0.76/0.77):
 * Diary month headings, the year line, Watchlist groups, Tonight's "Mood", Rewind's titles, Lines,
 * and the Watchlist's row posters. One value, so headings never jump between tabs or views.
 */
internal val CONTENT_INSET = 20.dp

/**
 * Where headings start in poster grids (0.78): flush with the first poster column, nudged 2 dp for the label's side
 * bearing. Compact and List views keep [CONTENT_INSET] (their content sits inside cards).
 */
internal val GRID_INSET = 2.dp

/**
 * The one line of subtext under a page's search bar (0.94.26, the owner's ask for uniformity): the Diary's year line
 * and the Watchlist's Films / Shows words. 13.5 sp Medium, between the Diary's old 14 sp (felt big) and the
 * Watchlist's old 13 sp (felt small), on a 20 sp line so both rows measure the same. Placed the same way on both
 * tabs: the text's line box starts 20 dp under the search field and whatever comes next starts 20 dp under it.
 */
internal val SubtextStyle: androidx.compose.ui.text.TextStyle
    @Composable @androidx.compose.runtime.ReadOnlyComposable
    get() = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)

/** A count beside a [SubtextStyle] word ("Films 36"): regular, tabular figures, a step smaller. */
internal val SubtextCountStyle: androidx.compose.ui.text.TextStyle
    @Composable @androidx.compose.runtime.ReadOnlyComposable
    get() = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

/** Room the quick-return bar takes at the top of a list: its 44 dp field with 8 dp above and below. */
internal val QuickBarSpace = 60.dp

/** A tab's collapsed top bar, the status bar over it included: what its list pads for under a [QuickBarState] header. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun headerHeight(): androidx.compose.ui.unit.Dp =
    TopAppBarDefaults.windowInsets.asPaddingValues().calculateTopPadding() + TOP_BAR

/** Material's collapsed top bar. */
private val TOP_BAR = 64.dp

/** How far below the status bar the fade over a list reaches, and its curve: dark enough behind the clock, then gone. */
private val TOP_FADE = 20.dp
private val TOP_FADE_STOPS = listOf(0f to 0.88f, 0.35f to 0.74f, 0.65f to 0.4f, 0.85f to 0.13f, 1f to 0f)

/** How far a part of the header takes to melt into the clock's fade. */
private val MELT = 28.dp

/**
 * What a tab's header sits on. While it's away, only a fade under the clock, so posters scroll on up to the screen's
 * edge. Once it's back, the page's own colour right behind it, closed by the tab bar's thin line (the owner: on a fade,
 * the search bar was "hanging on nothingness"). Nothing at the top of the list, where it's just part of the page.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.headerGround(state: QuickBarState, page: Color, line: Color) {
    if (!state.over) return
    val fade = state.status + TOP_FADE.toPx()
    drawRect(
        androidx.compose.ui.graphics.Brush.verticalGradient(*TOP_FADE_STOPS.map { (y, a) -> y to page.copy(alpha = a) }.toTypedArray(), endY = fade),
        size = size.copy(height = fade),
    )
    val bottom = state.height + state.shown()
    val here = ((bottom - state.status) / MELT.toPx()).coerceIn(0f, 1f)
    if (here == 0f) return
    drawRect(page.copy(alpha = here), size = size.copy(height = bottom))
    val under = state.passing(12.dp.toPx())
    val thick = 0.5.dp.toPx()
    if (under > 0f) drawRect(line.copy(alpha = line.alpha * here * under), topLeft = androidx.compose.ui.geometry.Offset(0f, bottom - thick), size = size.copy(height = thick))
}

/**
 * A tab's header (the collapsed title and the search bar) and its Log / Add button as you scroll (1.1.0, the owner's
 * ask, after Instagram's; 0.73–1.0.8 moved only the search bar, and brought it back with any scroll up). Going down, the
 * search bar slides up into the row with the buttons, then the row leaves with the list, pixel for pixel, so only the posters and the tab bar are left. It comes back as one row,
 * the search bar in the title's place beside the buttons ([searchShift]). It rests only as that row or whole at the top,
 * never between ([finishTitle]), and a list that starts over under the row leaves the row where it is ([startOver]). Going up slowly it stays
 * away: you're looking back over something you just passed. It comes back, and the button opens again, once you
 * scroll up faster than [openSpeed] px/s for [openAfter] px, or flick; and at the top of the list it always arrives with
 * the list itself. Let go halfway, it settles to the nearer end. [Page] draws it (`header`) and listens; it never
 * consumes a scroll.
 */
@Stable
internal class QuickBarState(private val foldPx: Float, private val openAfter: Float, private val openSpeed: Float) {
    /** 0 = fully shown, −[height] = fully hidden. Drawn as [shown]. */
    var offset by mutableFloatStateOf(0f)
        private set
    /** The collapsed top bar without the status bar ([Page]), and its buttons' width. */
    var bar by mutableFloatStateOf(0f)
    var actions by mutableFloatStateOf(0f)
    /** The search bar with its margins ([QuickReturnBar]), and whether the tab has one. */
    var search by mutableFloatStateOf(0f)
    var searchable by mutableStateOf(false)
    /** The status bar over them: the header slides past it, right off the screen. */
    var status by mutableFloatStateOf(0f)
    val height: Float get() = bar + status
    /** The list under it. */
    var list by mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null)
    /** Searching keeps it in place. */
    var searching by mutableStateOf(false)
    /** At the top of the list or searching: fully shown. */
    val pinned: Boolean get() = searching || list?.canScrollBackward != true
    /** A fast scroll up is bringing it back. */
    var returning by mutableStateOf(false)
        private set
    private var open by mutableStateOf(true)
    /** The Log / Add button's label. */
    val fabExpanded: Boolean get() = pinned || open

    /** The large title above it ([Page]): 0 while it's open, 1 once it has folded away. */
    var title by mutableStateOf<androidx.compose.material3.TopAppBarState?>(null)
    private val folded: Float get() = title?.let { if (it.heightOffsetLimit < 0f) it.collapsedFraction else 0f } ?: 0f
    private var headedUp = false

    /** The row stays put though the list starts over, even one too short to scroll up to it ([lack]). */
    private var held by mutableStateOf(false)

    /** How much higher than its own scroll the list has to be drawn to start right under the held row. */
    fun lack(): Float = if (!held || !searchable) 0f else (climb - scrolled()).coerceAtLeast(0f) * folded

    /** How far the list is from its top, while that's still within its top padding; else endless. */
    private fun fromTop(): Float = scrolled() + lack()

    /**
     * The list has something else to show, from its start (the other kind, another sort, a search). In the row, the row
     * stays and only the list under it changes; near the top, it's the top. With [at], a place further down it was left
     * at, it goes there instead, under the row. Call it as the change lands (a SideEffect): a
     * frame later a shorter list has already been cut back to its top.
     */
    fun startOver(searching: Boolean = false, at: Pair<Int, Int>? = null) {
        val l = list ?: return
        if (at != null && (at.first > 0 || at.second >= climb)) {
            held = false
            headedUp = false
            comeBack()
            l.requestScrollToItem(at.first, at.second)
            return
        }
        val row = !topping && searchable && folded == 1f && scrolled() + lack() >= climb - 1f
        if (row) {
            held = true
            if (!searching) comeBack()
        } else headedUp = true
        l.requestScrollToItem(0, if (row) kotlin.math.ceil(climb).toInt() else 0)
    }

    /** Back to a header that follows its list. */
    fun release() { held = false }

    // On its way to the top, whatever the list does meanwhile.
    private var topping = false
    fun goTop() { release(); topping = true }

    // At rest with neither the whole title nor the row.
    private val unfinished: Boolean
        get() {
            val l = list ?: return false
            val t = title ?: return false
            if (l.isScrollInProgress || t.heightOffset >= 0f || t.heightOffsetLimit >= 0f) return false
            if (t.heightOffset > t.heightOffsetLimit) return true
            if (held) return false
            return if (searchable) scrolled() < climb - 1f else !l.canScrollBackward && (topping || headedUp)
        }

    /**
     * Takes a header left between its two places on to one of them, in one move of the title and the list: the top if
     * you were heading there or had barely left it, else the row.
     */
    suspend fun finishTitle() {
        while (true) {
            androidx.compose.runtime.snapshotFlow { unfinished }.first { it }
            androidx.compose.runtime.withFrameNanos { }
            val l = list
            val t = title
            if (!unfinished || l == null || t == null) continue
            val up = topping || headedUp || (scrolled() == 0f && folded < 0.5f)
            val way = if (up) scrolled() - t.heightOffset else t.heightOffset - t.heightOffsetLimit + if (searchable) climb - scrolled() else 0f
            if (!up) comeBack()
            try {
                // In the list's own scroll, so a finger on it takes over.
                l.scroll {
                    var done = 0f
                    androidx.compose.animation.core.animate(0f, kotlin.math.ceil(way), animationSpec = androidx.compose.animation.core.spring(stiffness = 380f)) { v, _ ->
                        var step = v - done
                        done = v
                        fun turn(by: Float): Float { val was = t.heightOffset; t.heightOffset = was + by; return t.heightOffset - was }
                        if (up) { step += scrollBy(-step); turn(step) } else { step += turn(-step); scrollBy(step) }
                    }
                }
                if (up) { t.contentOffset = 0f; held = false; topping = false }
                // Too short a list to get there.
                else if (searchable && scrolled() < climb - 1f) headedUp = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
            }
        }
    }

    private fun scrolled(): Float {
        val l = list ?: return 0f
        if (!l.canScrollBackward) return 0f
        val first = l.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
        return if (first.index == 0) -first.offset.toFloat() else Float.MAX_VALUE
    }

    /**
     * Where to draw it: [offset], but never further away than the list has scrolled, or the top would open on a gap. The
     * first stretch of that scroll only slides the search bar up into the row; then the row leaves (the owner's ask).
     */
    fun shown(): Float = offset.coerceAtLeast(-room())
    private fun room(): Float = (fromTop() - if (searchable) climb else 0f).coerceAtLeast(0f)

    val hidden: Boolean get() = height > 0f && shown() <= -height

    // The search bar's way from its place under the title up into the middle of the title's row.
    private val climb: Float get() = (bar + search) / 2f

    /** Where to draw the search bar, from its place under the title: with the list near its top, else in the title's row. */
    fun searchShift(): Float = maxOf(shown() - climb, -fromTop())

    /** How much of the title's row the search bar has taken: 0 while it's clear of it, 1 once it's nearly in. */
    fun docked(reach: Float): Float = if (!searchable) 0f else ((climb - (searchShift() - shown() + climb)) / reach).coerceIn(0f, 1f)

    /** How surely something is passing under the header, over [reach] px of scroll. */
    fun passing(reach: Float): Float = ((fromTop() - if (searchable) climb else 0f) / reach).coerceIn(0f, 1f)

    /** [melt] for the search bar, wherever it is. */
    fun meltSearch(reach: Float): Float = if (shown() == 0f) 1f else ((bar + search / 2f + searchShift()) / reach).coerceIn(0f, 1f)

    /** Something has scrolled under the header. */
    val over: Boolean get() = list?.canScrollBackward == true || lack() > 0f

    /**
     * How visible a part of the header is, its middle [y] px down when it's all there: whole in its place, melting away
     * over [reach] px as it nears the clock, the way the posters do, and out of the same fade on its way back.
     */
    fun melt(y: Float, reach: Float): Float = if (shown() == 0f) 1f else ((y + shown() - status) / reach).coerceIn(0f, 1f)

    fun moveTo(v: Float) {
        offset = v.coerceIn(-height, 0f)
    }

    // Scroll speed upward (px/s, smoothed over the last few frames), and how far it has gone either way.
    private var speed = 0f
    private var up = 0f
    private var down = 0f
    private var last = 0L

    private fun comeBack() {
        open = true
        returning = true
    }

    private fun track(dy: Float) {
        val now = System.nanoTime()
        val dt = (now - last) / 1e9f
        last = now
        if (dy > 0f) {
            down = 0f
            up += dy
            val inst = if (dt in 0.001f..0.1f) dy / dt else 0f
            speed = if (speed > 0f && dt < 0.1f) speed * 0.5f + inst * 0.5f else inst
            if (speed >= openSpeed && up >= openAfter) comeBack()
            // The top of the list brings it in, 1:1.
            offset = shown()
        } else if (dy < 0f) {
            speed = 0f
            up = 0f
            down -= dy
            returning = false
            if (down > foldPx) open = false
            if (!pinned) moveTo(shown() + dy)
        }
    }

    suspend fun settle(target: Float) {
        if (offset == target) return
        androidx.compose.animation.core.animate(offset, target, animationSpec = androidx.compose.animation.core.spring(stiffness = if (target == 0f) 380f else 600f)) { v, _ -> moveTo(v) }
    }

    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            if (available.y != 0f) {
                headedUp = available.y > 0f
                topping = false
                if (held && !searching && lack() == 0f) held = false
            }
            return androidx.compose.ui.geometry.Offset.Zero
        }

        override fun onPostScroll(
            consumed: androidx.compose.ui.geometry.Offset,
            available: androidx.compose.ui.geometry.Offset,
            source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
        ): androidx.compose.ui.geometry.Offset {
            if (consumed.y != 0f) track(consumed.y)
            return androidx.compose.ui.geometry.Offset.Zero
        }

        override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            // A flick up brings it back straight away, at its release speed.
            if (available.y >= openSpeed) comeBack()
            return androidx.compose.ui.unit.Velocity.Zero
        }

        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            // Let go halfway: settle to the nearer end, never left hanging.
            if (!pinned && !returning && offset < 0f && offset > -height) settle(if (offset > -height / 2 || room() < height) 0f else -height)
            return androidx.compose.ui.unit.Velocity.Zero
        }
    }
}

@Composable
internal fun rememberQuickBarState(): QuickBarState {
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The button folds after 8 dp of scrolling down (a jitter doesn't flicker it). Neither Gmail nor Instagram publishes
    // its numbers, so these are tuned by feel.
    return remember(density) { with(density) { QuickBarState(8.dp.toPx(), 24.dp.toPx(), QUICK_OPEN_SPEED.dp.toPx()) } }
}

/** How fast (dp per second) a scroll up has to be to bring the header back and open the Log / Add button again. */
internal const val QUICK_OPEN_SPEED = 1000

/**
 * The search field of a [Page] with a `header`. At the top of the list it's right under the title, and leaves with it;
 * scrolled, it's in the title's row and stops short of the buttons ([QuickBarState.searchShift]). [open]: how much of
 * the large title shows. The list pads its top by [headerHeight] + [QuickBarSpace]. Even margins above and below.
 */
@Composable
private fun QuickReturnBar(state: QuickBarState, open: () -> Float, content: @Composable () -> Unit) {
    val tab = LocalTab.current
    androidx.compose.foundation.layout.Box(
        Modifier
            .padding(top = headerHeight())
            .onSizeChanged { state.search = it.height.toFloat() }
            .graphicsLayer { translationY = open() + state.searchShift(); alpha = state.meltSearch(MELT.toPx()) }
            // A lifted poster stays behind it (0.94.24, [PeekClear]); after the layer, so it sees the slide.
            .onGloballyPositioned { PeekClear.headers[tab] = it }
            .fillMaxWidth()
            .layout { field, room ->
                val side = 16.dp.roundToPx()
                val beside = state.docked(20.dp.toPx()).let { it * it * (3 - 2 * it) }
                val end = androidx.compose.ui.util.lerp(side.toFloat(), maxOf(side.toFloat(), state.actions + 8.dp.toPx()), beside).roundToInt()
                val width = (room.maxWidth - side - end).coerceAtLeast(0)
                val placed = field.measure(room.copy(minWidth = width, maxWidth = width))
                layout(room.maxWidth, placed.height) { placed.place(side, 0) }
            }
            .padding(vertical = 8.dp),
    ) { content() }
}

/**
 * What a score pill sits on (0.93.13), which decides its style, so no screen picks its own: [NEUTRAL] surfaces (List
 * rows, plain cards) get the tonal pill; [TINTED] ones (the long-press window, hero and memory cards with the poster's
 * glow, Rewind's glowing rows) and [POSTER]s get the solid one, because the tonal coral turns muddy and its number dim
 * over a tint. Containers declare it with [PillOn]; the default is neutral.
 */
enum class PillSurface { NEUTRAL, TINTED, POSTER }

internal val LocalPillSurface = androidx.compose.runtime.staticCompositionLocalOf { PillSurface.NEUTRAL }

/** Marks [content] as sitting on [surface], for the score pills in it. */
@Composable
internal fun PillOn(surface: PillSurface, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalPillSurface provides surface, content = content)

/**
 * A score, one component everywhere: one decimal, "10" for a perfect score ([Scores.text]); no pill when unrated. Its
 * style comes from where it sits ([LocalPillSurface]):
 *  - neutral: a **tonal** pill (0.86), coral at 18 % behind the number in coral, the body sans, medium, tabular, at the
 *    second line's size; 24 dp tall, at least as wide as "8.8" so pills line up down a list; [large] for the watch card.
 *  - tinted: a **solid** pill, `Brand.Coral` with the number in ink, the same font, sized to the text beside it
 *    (bodyMedium, "Watched 10 Dec 2026") with 4 dp above and below. No shadow.
 *  - poster: the same solid pill, small, with a very soft shadow (no ring).
 */
@Composable
internal fun ScorePill(text: String, modifier: Modifier = Modifier, large: Boolean = false,
    /**
     * The score itself (tenths), for a pill that warms with it on a neutral surface (1.1.0, the Diary's List, the owner's
     * pick): grey under 8, soft coral from 8, full coral from 9. Coral on every row had stopped being an accent.
     */
    tenths: Int? = null,
    /** The month's best in the Diary: full coral whatever the score, so a month of 7s still has its accent ([monthBest]). */
    best: Boolean = false,
    /**
     * The Diary's list (1.1.0, the owner: not too bold, coral neither overused nor missing, never louder than the name):
     * the same grey pill under every score, the number coral from 8 and in [MonoFont], and only the month's best filled.
     */
    quiet: Boolean = false,
    /** The number in cream whatever the score: the entry page, whose one accent is its day. */
    plain: Boolean = false,
) {
    val shape = CircleShape
    val type = MaterialTheme.typography
    val on = LocalPillSurface.current
    val solid = if (on != PillSurface.NEUTRAL) 0f else if (best || !quiet && tenths != null && tenths >= 90) 1f else 0f
    val grey = !best && tenths != null && tenths < 80
    val cream = MaterialTheme.colorScheme.onSurface
    val medium = androidx.compose.ui.text.font.FontWeight.Medium
    val style = when (on) {
        PillSurface.TINTED -> type.bodyMedium
        else -> if (large) type.labelLarge else type.labelMedium
    }.copy(fontFeatureSettings = "tnum", fontWeight = medium).let { if (quiet) it.copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp) else it }
    val box = when (on) {
        PillSurface.POSTER -> modifier.shadow(2.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .background(Brand.Coral, shape)
            .heightIn(min = 21.dp).widthIn(min = 34.dp).padding(horizontal = 7.dp)
        PillSurface.TINTED -> modifier.background(Brand.Coral, shape)
            .widthIn(min = 38.dp).padding(horizontal = 8.dp, vertical = 4.dp)
        PillSurface.NEUTRAL -> modifier.background(if (grey) cream.copy(alpha = 0.08f) else androidx.compose.ui.graphics.lerp(if (quiet) cream.copy(alpha = 0.08f) else Brand.Coral.copy(alpha = 0.18f), Brand.Coral, solid), shape)
            .heightIn(min = if (large) 30.dp else 24.dp).widthIn(min = if (large) 48.dp else 40.dp)
            .padding(horizontal = if (large) 10.dp else 8.dp)
    }
    Box(box, contentAlignment = Alignment.Center) {
        Text(text, style = style, color = if (on == PillSurface.NEUTRAL && plain) cream else if (on == PillSurface.NEUTRAL && grey) cream.copy(alpha = 0.8f) else if (on == PillSurface.NEUTRAL) androidx.compose.ui.graphics.lerp(Accent.text, Brand.Ink, solid) else Brand.Ink, maxLines = 1, softWrap = false)
    }
}

/** One choice on a [SwitchBar]: its word, and maybe a mark and how many there are. */
internal data class SwitchOption(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val count: Int? = null)

/**
 * The app's one switch between a few views of a page (1.1.0, the owner: "just uniformity in the whole app"): a bar with
 * the search bar's shape, height and colour, the choice under a soft pill that slides. Rewind's year
 * and All time, Lines' views, the date page's three ways. Never for films or shows: that's in the
 * menu, as in the Watchlist. More than four choices slide sideways. 0.94.51–1.0.8 had plain words on a line.
 */
@Composable
internal fun SwitchBar(
    options: List<SwitchOption>,
    active: Int,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth().height(44.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val many = options.size > 4
                val cell = if (many) 84.dp else maxWidth / options.size
                val at by androidx.compose.animation.core.animateDpAsState(cell * active.coerceAtLeast(0), androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 500f), label = "switch")
                Box(if (many) Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier) {
                    Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(at.roundToPx(), 0) }.width(cell).fillMaxHeight().padding(4.dp).background(scheme.onSurface.copy(alpha = 0.12f), CircleShape))
                    Row(Modifier.fillMaxHeight()) {
                        options.forEachIndexed { i, o -> SwitchCell(o, i == active, Modifier.width(cell)) { onTap(i) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchCell(o: SwitchOption, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink by androidx.compose.animation.animateColorAsState(if (on) scheme.onSurface else scheme.onSurfaceVariant, label = "ink")
    Row(
        modifier.fillMaxHeight().padding(4.dp).clip(CircleShape).focusProperties { canFocus = false }
            .selectable(selected = on, role = Role.Tab, onClick = onTap),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (o.icon != null) Icon(o.icon, null, tint = ink, modifier = Modifier.padding(end = 6.dp).size(16.dp))
        Text(o.label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, softWrap = false)
        if (o.count != null) Text("${o.count}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

/** What's inside a full-width card starts here on every side (1.1.0), in line with the headings above it ([CONTENT_INSET]). */
internal val CARD_PAD = 20.dp

/**
 * A section's heading on Rewind and its pages (1.1.0: one height everywhere; a "See all" at its end used to push its
 * card 10 dp further down), in line with the Diary's rows. [aside] is a quiet fact at the end; with [onAside] it's a link with an arrow.
 */
@Composable
internal fun SectionHeading(label: String, aside: String = "", onAside: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp)
    // What's at the end is always a count or a date.
    val fact = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont, fontSize = 13.sp, letterSpacing = (-0.3).sp)
    Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, style = style, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp, bottom = 10.dp))
        if (aside.isEmpty()) return@Row
        if (onAside == null) Text(aside, style = fact, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(end = 8.dp, bottom = 10.dp))
        else Row(
            // The whole height of the heading is the target.
            Modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable(onClick = onAside).padding(start = 12.dp, end = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(aside, style = fact, color = scheme.onSurfaceVariant, maxLines = 1)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp).size(20.dp))
        }
    }
}
