@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.ui.draw.drawWithContent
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
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.draggable
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.semantics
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

/** Leading icon in a tonal circle, as in Android 16 Settings. */
@Composable
internal fun RowIcon(
    icon: ImageVector,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    tint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** List row: icon, title, current value, chevron. Opens a sub-page. */
@Composable
internal fun NavRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { RowIcon(icon) },
        headlineContent = { Text(title) },
        supportingContent = if (value.isBlank()) null else ({ Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) }),
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    summary: String? = null,
    onChange: (Boolean) -> Unit,
) {
    val content = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = content)
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null, // the whole row toggles
            enabled = enabled,
            thumbContent = if (checked) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            },
        )
    }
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
    /** The bar keeps the page's colour when scrolled, so headers that stick under it read as part of it. */
    flat: Boolean = false,
    /** A big serif title, smaller serif once collapsed (0.50): the tabs, Tonight, Lines and the year page. */
    serif: Boolean = false,
    /** Drawn behind the whole page, under the bar (a film's glow); the bar goes clear over it. */
    backdrop: (@Composable () -> Unit)? = null,
    /** A small, fixed bar instead of the large collapsing title (0.64): task screens (Log, Edit) start right below it. */
    small: Boolean = false,
    /**
     * The small title once the large one has scrolled away (0.94.17: the Watchlist's "Films" / "Shows"), cross-faded when
     * it changes; the large title stays [title].
     */
    collapsedTitle: String? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = if (small) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scheme = MaterialTheme.colorScheme
    val black = ThemePrefs.pureBlack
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
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = if (backdrop != null) Color.Transparent else scheme.surface,
        // Said outright: a clear container has no content colour of its own, and text would fall back to black.
        contentColor = scheme.onSurface,
        topBar = { MaterialTheme(typography = barType) {
            val colors = if (backdrop != null) {
                // Clear over the glow at the top; the page's own colour once content scrolls under it (0.59), so nothing
                // runs under the title (the glow has scrolled away by then).
                TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = scheme.surface)
            } else if (black || flat) {
                TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface, scrolledContainerColor = scheme.surface)
            } else {
                TopAppBarDefaults.topAppBarColors()
            }
            val nav: @Composable () -> Unit = {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            }
            if (small) {
                androidx.compose.material3.TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = nav,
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
                    navigationIcon = nav,
                    actions = actions,
                    scrollBehavior = scroll,
                    windowInsets = TopAppBarDefaults.windowInsets,
                    colors = colors,
                )
            } else {
                LargeTopAppBar(
                    title = {
                        // The bar draws this twice: large (headlineMedium) and collapsed (titleLarge). Only the collapsed
                        // one takes [collapsedTitle].
                        val collapsed = collapsedTitle != null && androidx.compose.material3.LocalTextStyle.current.fontSize == MaterialTheme.typography.titleLarge.fontSize
                        if (collapsed) {
                            androidx.compose.animation.Crossfade(collapsedTitle, animationSpec = tween(180), label = "collapsedTitle") {
                                Text(it ?: title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = nav,
                    actions = actions,
                    scrollBehavior = scroll,
                    // The bar reaches up behind the status bar, so its colour (black, or the scrolled tint) fills it too.
                    windowInsets = TopAppBarDefaults.windowInsets,
                    colors = colors,
                )
            }
        } },
        content = content,
    )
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
        shape = androidx.compose.material3.FloatingActionButtonDefaults.shape,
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
    // the owner): the shadow fades out as the lift comes in, and back after. In front of a flying poster, like the
    // tab bar (0.95.21, the owner: a Gallery poster under the button "morphs in front of it" as it opens).
    // 1.0.3 (the owner: the button "starts to get blurry or change its form even before the poster is out of its
    // view"): while a lifted poster is still under it, the button keeps its shadow and a sharp copy of it is drawn in
    // front of the lift ([PeekClear.fabHeld], [PeekLayer]); it blurs only once the poster has come out from under it.
    val nav = LocalNav.current
    val held = if (nav.peek != null) PeekClear.fabHeld else 0f
    val flat = 1f - nav.peekAmount * (1f - held)
    val face = FabFace(icon, text, expanded)
    androidx.compose.runtime.SideEffect { PeekClear.fabFace = face }
    val elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
        defaultElevation = 6.dp * flat, pressedElevation = 6.dp * flat, focusedElevation = 6.dp * flat, hoveredElevation = 8.dp * flat,
    )
    androidx.compose.material3.FloatingActionButton(onClick = onClick, elevation = elevation, modifier = modifier.offset { androidx.compose.ui.unit.IntOffset(0, -lift.roundToPx()) }.onGloballyPositioned { PeekClear.fab = it }.aboveFlyingPoster()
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
 * Diary month headings, the year line, Watchlist groups, Tonight's "Mood", Rewind's titles, Lines, the year page,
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

/**
 * The search bar over a list and the Log / Add button, moving the way Gmail's do (0.73, the owner's ask): the bar
 * follows the list pixel for pixel (scroll 20 dp, it moves 20 dp; no fade), and when you let go halfway it settles
 * to fully shown or fully hidden, whichever is nearer. The button goes by speed, not distance (0.75, as the owner
 * found Gmail's Compose does): it folds once you've scrolled down a few dp, and opens again only when you scroll up
 * faster than [openSpeed] px/s (a fling or a quick swipe), however far; a slow scroll up brings the bar back but
 * leaves the button folded. At the top of the list it's always open. Put [connection] on a container around the
 * list: it only watches what the list actually scrolled (so the large title collapsing doesn't move it), never
 * consumes.
 */
@Stable
internal class QuickBarState(private val foldPx: Float, private val openSpeed: Float) {
    /** 0 = fully shown, −[height] = fully hidden. */
    var offset by mutableFloatStateOf(0f)
        private set
    var height by mutableFloatStateOf(0f)
    /** At the top of the list or searching: the bar stays fully shown. Set by [QuickReturnBar]. */
    var pinned by mutableStateOf(false)
    private var open by mutableStateOf(true)
    /** The Log / Add button's label. */
    val fabExpanded: Boolean get() = pinned || open

    fun moveTo(v: Float) {
        offset = v.coerceIn(-height, 0f)
    }

    // Scroll speed upward (px/s, smoothed over the last few frames) and downward travel since the last upward move.
    private var speed = 0f
    private var down = 0f
    private var last = 0L

    private fun track(dy: Float) {
        val now = System.nanoTime()
        val dt = (now - last) / 1e9f
        last = now
        if (dy > 0f) {
            down = 0f
            val inst = if (dt in 0.001f..0.1f) dy / dt else 0f
            speed = if (speed > 0f && dt < 0.1f) speed * 0.5f + inst * 0.5f else inst
            if (speed >= openSpeed) open = true
        } else if (dy < 0f) {
            speed = 0f
            down -= dy
            if (down > foldPx) open = false
        }
    }

    suspend fun settle(target: Float) {
        if (offset == target) return
        androidx.compose.animation.core.animate(offset, target, animationSpec = androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) { v, _ -> moveTo(v) }
    }

    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPostScroll(
            consumed: androidx.compose.ui.geometry.Offset,
            available: androidx.compose.ui.geometry.Offset,
            source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
        ): androidx.compose.ui.geometry.Offset {
            // A tile being scrolled into view before it opens ([Reveal], 1.0.3) doesn't fold or open the button.
            if (consumed.y != 0f && !Reveal.moving) track(consumed.y)
            if (!pinned && consumed.y != 0f) moveTo(offset + consumed.y)
            return androidx.compose.ui.geometry.Offset.Zero
        }

        override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            // A fling up opens the button straight away, at its release speed.
            if (available.y >= openSpeed) open = true
            return androidx.compose.ui.unit.Velocity.Zero
        }

        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            // Let go halfway: settle to the nearer end, never left hanging.
            if (!pinned && offset < 0f && offset > -height) settle(if (offset > -height / 2) 0f else -height)
            return androidx.compose.ui.unit.Velocity.Zero
        }
    }
}

@Composable
internal fun rememberQuickBarState(): QuickBarState {
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The button folds after 8 dp of scrolling down (a jitter doesn't flicker it) and opens when scrolling up faster
    // than QUICK_OPEN_SPEED; Gmail publishes no numbers, so these are tuned by feel.
    return remember(density) { with(density) { QuickBarState(8.dp.toPx(), QUICK_OPEN_SPEED.dp.toPx()) } }
}

/** How fast (dp per second) a scroll up has to be to open the Log / Add button again (0.75). */
internal const val QUICK_OPEN_SPEED = 1000

/**
 * A bar (the search field) over the top of a list, following [state] (see [QuickBarState]): it moves 1:1 with the
 * list, fully shown while [pinned] (at the top of the list, or searching). The list pads its top by [QuickBarSpace].
 * Even margins above and below (0.43.1: the top one used to be half the bottom); [bottom] is 0 where tabs end the bar.
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.QuickReturnBar(state: QuickBarState, pinned: Boolean, bottom: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable () -> Unit) {
    androidx.compose.runtime.SideEffect { state.pinned = pinned }
    LaunchedEffect(pinned) { if (pinned) state.settle(0f) }
    androidx.compose.foundation.layout.Box(
        Modifier
            .align(Alignment.TopCenter)
            .onSizeChanged { state.height = it.height.toFloat() }
            .graphicsLayer { translationY = state.offset }
            // A lifted poster stays behind it (0.94.24, [PeekClear]); after the layer, so it sees the slide.
            .onGloballyPositioned { PeekClear.header = it }
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom),
    ) { content() }
}

/**
 * Fade-through (0.81, the owner's bug: two screens drawn over each other mid-transition): the old screen is fully
 * gone (90 ms) before the new one comes in (120 ms, from 97 % scale). Used for pages, tabs and the log's subpages, so
 * two screens' content is never visible at once.
 */
internal object Through {
    const val OUT = 90
    const val IN = 120

    /** When to raise the keyboard on a page that opens with it: once it has finished coming in. */
    const val SETTLE = 220L

    // No size animation (0.81.1): AnimatedContent's default one grew a layer out of nothing from the top left,
    // clipped, so "What did you watch?" opened as a sliver widening across the screen.
    val transform: androidx.compose.animation.ContentTransform
        get() = androidx.compose.animation.ContentTransform(
            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(IN, delayMillis = OUT, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(IN, delayMillis = OUT, easing = androidx.compose.animation.core.LinearOutSlowInEasing), initialScale = 0.97f),
            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(OUT, easing = androidx.compose.animation.core.FastOutLinearInEasing)),
            sizeTransform = null,
        )
}

/** Fades this content out (90 ms) while something covers it, and back in (120 ms, after 90) when it's gone: [Through]. */
@Composable
internal fun Modifier.hiddenWhile(hidden: Boolean): Modifier {
    val a by androidx.compose.animation.core.animateFloatAsState(
        if (hidden) 0f else 1f,
        if (hidden) androidx.compose.animation.core.tween(Through.OUT) else androidx.compose.animation.core.tween(Through.IN, delayMillis = Through.OUT),
        label = "hidden",
    )
    return this.graphicsLayer { alpha = a }
}

/**
 * What a score pill sits on (0.93.13), which decides its style, so no screen picks its own: [NEUTRAL] surfaces (List
 * rows, plain cards) get the tonal pill; [TINTED] ones (the long-press window, hero and memory cards with the poster's
 * glow, Rewind's glowing rows) and [POSTER]s get the solid one, because the tonal coral turns muddy and its number dim
 * over a tint. Containers declare it with [PillOn]; the default is neutral.
 */
enum class PillSurface { NEUTRAL, TINTED, POSTER }

internal val LocalPillSurface = androidx.compose.runtime.staticCompositionLocalOf { PillSurface.NEUTRAL }

/**
 * How far a neutral pill has turned solid (0.94.31): 0 in place, 1 on a lifted row ([LiftedRow]). The lifted row is
 * washed in the poster's colour, and the tonal pill (18 % coral) mixed with it: a blue or green poster turned it a
 * muddy mauve. It now becomes the solid coral pill with the lift, at the same size, so nothing jumps.
 */
internal val LocalPillLift = androidx.compose.runtime.compositionLocalOf { 0f }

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
internal fun ScorePill(text: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val shape = CircleShape
    val type = MaterialTheme.typography
    val on = LocalPillSurface.current
    val solid = if (on == PillSurface.NEUTRAL) LocalPillLift.current else 0f
    val medium = androidx.compose.ui.text.font.FontWeight.Medium
    val style = when (on) {
        PillSurface.TINTED -> type.bodyMedium
        else -> if (large) type.labelLarge else type.labelMedium
    }.copy(fontFeatureSettings = "tnum", fontWeight = medium)
    val box = when (on) {
        PillSurface.POSTER -> modifier.shadow(2.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .background(Brand.Coral, shape)
            .heightIn(min = 21.dp).widthIn(min = 34.dp).padding(horizontal = 7.dp)
        PillSurface.TINTED -> modifier.background(Brand.Coral, shape)
            .widthIn(min = 38.dp).padding(horizontal = 8.dp, vertical = 4.dp)
        PillSurface.NEUTRAL -> modifier.background(androidx.compose.ui.graphics.lerp(Brand.Coral.copy(alpha = 0.18f), Brand.Coral, solid), shape)
            .heightIn(min = if (large) 30.dp else 24.dp).widthIn(min = if (large) 48.dp else 40.dp)
            .padding(horizontal = if (large) 10.dp else 8.dp)
    }
    Box(box, contentAlignment = Alignment.Center) {
        Text(text, style = style, color = if (on == PillSurface.NEUTRAL) androidx.compose.ui.graphics.lerp(Accent.text, Brand.Ink, solid) else Brand.Ink, maxLines = 1, softWrap = false)
    }
}

/**
 * Two words as a quiet line of text (0.94.51: Rewind's "2026   All time"; the Watchlist's Films / Shows look without
 * its swipe): left-aligned with the headings ([CONTENT_INSET]) when the list pads its sides by 16 dp, the active word
 * cream, the other muted. No underline, pill, ripple or background, never focusable. Tap a word to switch.
 */
@Composable
internal fun QuietSwitch(words: List<String>, active: Int, modifier: Modifier = Modifier, onTap: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.padding(start = CONTENT_INSET - 8.dp).height(SWITCH_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        words.forEachIndexed { i, w ->
            Box(
                Modifier.fillMaxHeight().focusProperties { canFocus = false }
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClickLabel = w,
                    ) { onTap(i) }
                    // Read out as a choice, with the open one marked (1.0.7): cream against muted says it only to the eye.
                    .semantics { selected = i == active; role = androidx.compose.ui.semantics.Role.Tab }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(w, style = SubtextStyle, color = if (i == active) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1)
            }
            if (i < words.lastIndex) Spacer(Modifier.width(4.dp))
        }
    }
}
