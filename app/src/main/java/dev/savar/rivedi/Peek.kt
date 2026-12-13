package dev.savar.rivedi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * A Gallery poster lifted out of the wall (0.93.2, the owner's ask: "animate fluidly"; 0.93.3–0.93.4: about the
 * details). Long-press a tile: a card grows out of it into the middle of the screen, the poster riding along and
 * growing a little ([PEEK_ZOOM], 0.93.4: "slightly"; the source posters are only a little larger than a tile), the
 * details beside it in two tiers ([top]: what the title is; [bottom]: your part in it). Tap outside or Back and it all
 * goes back into the tile. Tap the card and the poster flies from the card into the title page (0.93.4): the layer
 * lives inside the tabs' page ([LocalPageScope]), so its poster carries the tile's shared key while lifted.
 *
 * [from] is the tile's bounds in root coordinates; [tileWidth] the size the poster was decoded at.
 */
class PeekSpec(
    val key: String,
    /** The tile's poster-to-page key, carried by the lifted poster instead of the tile; null when it opens no page. */
    val shared: String?,
    val title: Title,
    val from: Rect,
    val tileWidth: Dp,
    val onOpen: () -> Unit,
    val top: @Composable ColumnScope.() -> Unit,
    val bottom: @Composable ColumnScope.(close: () -> Unit) -> Unit,
)

/** How much the poster grows once lifted (0.93.4, the owner: "slightly … you decide"). */
private const val PEEK_ZOOM = 1.2f
private val PEEK_PAD = 18.dp
private val PEEK_GAP = 18.dp
private val PEEK_CORNER = 28.dp
private val PEEK_MARGIN = 16.dp

/** How far the backdrop blurs at full lift (0.93.3: "slight"). */
private val PEEK_BLUR = 8.dp

/**
 * The screen behind a lifted poster (0.93.3): blurred by [Nav.peekAmount], read in the draw phase so nothing
 * recomposes while it animates. A live blur (Android 12+; older phones just dim), the owner's experiment against
 * DESIGN.md's "blur only from posters": ask before spreading it elsewhere.
 */
internal fun Modifier.peekBackdrop(nav: Nav): Modifier = graphicsLayer {
    val r = nav.peekAmount * PEEK_BLUR.toPx()
    renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
}

@Composable
internal fun PeekLayer(nav: Nav) {
    val spec = nav.peek ?: return
    val scope = rememberCoroutineScope()
    val p = remember(spec) { Animatable(0f) }
    var closing by remember(spec) { mutableStateOf(false) }
    // A soft spring with no bounce: grows quickly, settles gently, the same curve both ways.
    val motion = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    LaunchedEffect(spec) { p.animateTo(1f, motion) }
    LaunchedEffect(p) { snapshotFlow { p.value }.collect { nav.peekAmount = it.coerceIn(0f, 1f) } }
    DisposableEffect(spec) { onDispose { nav.peekAmount = 0f } }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            p.animateTo(0f, motion)
            if (nav.peek === spec) nav.peek = null
        }
    }
    fun open() {
        if (closing) return
        closing = true
        // The page opens over us; the poster flies from here (shared key). Let go once the page has arrived.
        spec.onOpen()
        Bg.scope.launch {
            kotlinx.coroutines.delay(600)
            if (nav.peek === spec) nav.peek = null
        }
    }
    BackHandler(enabled = !closing) { close() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var detailsHeight by remember(spec) { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .background(Color.Black.copy(alpha = 0.30f * p.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        val t = p.value
        // Where the tile was, in this layer's coordinates.
        val fromLeft = with(density) { (spec.from.left - origin.x).toDp() }
        val fromTop = with(density) { (spec.from.top - origin.y).toDp() }
        val tileW = with(density) { spec.from.width.toDp() }
        val tileH = with(density) { spec.from.height.toDp() }
        val zoom = 1f + (PEEK_ZOOM - 1f) * t
        val posterW = tileW * zoom
        val posterH = tileH * zoom
        // The card: the screen's width less margins, the poster on the left, the details beside it; as tall as the
        // taller of the two, centred on the screen.
        val cardW = maxWidth - PEEK_MARGIN * 2
        val cardH = PEEK_PAD * 2 + maxOf(tileH * PEEK_ZOOM, detailsHeight)
        val toTop = ((maxHeight - cardH) / 2).coerceAtLeast(24.dp)
        val cardLeft = lerp(fromLeft, PEEK_MARGIN, t)
        val cardTop = lerp(fromTop, toTop, t)
        val inset = lerp(0.dp, PEEK_PAD, t)
        val shape = RoundedCornerShape(lerp(4.dp, PEEK_CORNER, t))
        Box(
            Modifier
                .offset { IntOffset(cardLeft.roundToPx(), cardTop.roundToPx()) }
                .size(lerp(tileW, cardW, t), lerp(tileH, cardH, t))
                .shadow(lerp(0.dp, 20.dp, t), shape)
                .clip(shape)
                .background(scheme.surfaceContainerHigh.copy(alpha = t.coerceIn(0f, 1f)))
                .clickable(enabled = !closing) { open() },
        ) {
            // The poster's own colour, faintly, from behind it (the Diary card slot's glow), so the card belongs to it.
            Box(Modifier.matchParentSize().graphicsLayer { alpha = t.coerceIn(0f, 1f) }.heroGlow(spec.title, scheme.surfaceContainerHigh, scheme.surface))
            // The poster, decoded at the tile's size and scaled: it moves and grows a little, nothing reloads.
            Box(
                Modifier
                    .offset { IntOffset(inset.roundToPx(), inset.roundToPx()) }
                    .posterShared(spec.shared)
                    .size(posterW, posterH)
                    .shadow(lerp(0.dp, 6.dp, t), RoundedCornerShape(lerp(4.dp, 14.dp, t)))
                    .clip(RoundedCornerShape(lerp(4.dp, 14.dp, t))),
            ) {
                Poster(
                    spec.title,
                    spec.tileWidth,
                    Modifier.requiredSize(tileW, tileH).graphicsLayer { scaleX = zoom; scaleY = zoom; transformOrigin = TransformOrigin(0f, 0f) },
                    corner = 0.dp,
                    showName = true,
                )
            }
            // The details come in from behind the poster as the card opens, and leave first on the way back.
            val d = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val left = PEEK_PAD + tileW * PEEK_ZOOM + PEEK_GAP
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                Column(
                    Modifier
                        .offset { IntOffset(left.roundToPx(), PEEK_PAD.roundToPx()) }
                        .width(cardW - left - PEEK_PAD)
                        .wrapContentHeight(unbounded = true, align = Alignment.Top)
                        .onGloballyPositioned { c -> detailsHeight = with(density) { c.size.height.toDp() } }
                        .heightIn(min = tileH * PEEK_ZOOM)
                        .graphicsLayer { alpha = d; translationX = (1f - d) * -16.dp.toPx() },
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // What it is, at the top; your part in it, at the bottom, level with the poster's foot.
                    Column { spec.top(this) }
                    Column(Modifier.padding(top = 16.dp)) { spec.bottom(this) { close() } }
                }
            }
        }
    }
}

/** The lifted card's name: the serif of the title pages, roomy, up to three lines. */
@Composable
internal fun PeekTitle(name: String) {
    Text(
        name,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontSize = 23.sp, lineHeight = 28.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

/** One muted line under the name; nothing for a blank one. */
@Composable
internal fun PeekLine(text: String?, strong: Boolean = false) {
    if (text.isNullOrBlank()) return
    Text(
        text,
        style = if (strong) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
        color = if (strong) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f) else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = if (strong) 8.dp else 3.dp),
    )
}

/**
 * The top tier (0.93.4): the name, then year · length (the facts you check), then who made it, then two genres,
 * each a step quieter than the one above.
 */
@Composable
internal fun PeekAbout(t: Title, name: String = t.name) {
    PeekTitle(name)
    PeekLine(listOfNotNull(Fmt.years(t, short = true), Fmt.length(t)).joinToString(" · "), strong = true)
    PeekLine(t.credit)
    PeekLine(Genres.of(t).take(2).joinToString(" · "))
}

/** A bottom-tier pairing: something prominent on the left ([lead]), a two-line caption beside it. */
@Composable
internal fun PeekYours(lead: (@Composable () -> Unit)?, line: String, sub: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) {
            lead()
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
