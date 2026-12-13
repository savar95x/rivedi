package dev.savar.rivedi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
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
 * A Gallery poster lifted out of the wall (0.93.2, the owner's ask: "animate fluidly"; 0.93.3: about the details).
 * Long-press a tile: the card grows out of it into the middle of the screen, the poster riding along at its own
 * size (0.93.3, the owner: never zoomed past its resolution) with the details beside it; tap outside or Back and it
 * all goes back into the tile. The tile is hidden while lifted, so it reads as one object moving. The screen behind
 * blurs a little and dims (0.93.3, the owner's experiment; [peekBackdrop]). Drawn by [PeekLayer] over every screen.
 *
 * [from] is the tile's bounds in root coordinates; [tileWidth] the size the poster was decoded at.
 */
class PeekSpec(
    val key: String,
    val title: Title,
    val from: Rect,
    val tileWidth: Dp,
    val onOpen: () -> Unit,
    val details: @Composable ColumnScope.(close: () -> Unit) -> Unit,
)

private val PEEK_PAD = 20.dp
private val PEEK_GAP = 18.dp
private val PEEK_CORNER = 26.dp
private val PEEK_MARGIN = 20.dp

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
    BackHandler { close() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var detailsHeight by remember(spec) { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .background(Color.Black.copy(alpha = 0.32f * p.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        val t = p.value
        // Where the tile was, in this layer's coordinates. The poster keeps exactly this size all the way.
        val fromLeft = with(density) { (spec.from.left - origin.x).toDp() }
        val fromTop = with(density) { (spec.from.top - origin.y).toDp() }
        val posterW = with(density) { spec.from.width.toDp() }
        val posterH = with(density) { spec.from.height.toDp() }
        // The card: the screen's width less margins, the poster on the left, the details beside it; as tall as the
        // taller of the two, centred on the screen.
        val cardW = maxWidth - PEEK_MARGIN * 2
        val cardH = PEEK_PAD * 2 + maxOf(posterH, detailsHeight)
        val toLeft = PEEK_MARGIN
        val toTop = ((maxHeight - cardH) / 2).coerceAtLeast(24.dp)
        // The card grows out of the tile: at rest it's exactly the tile, at the end the whole card.
        val cardLeft = lerp(fromLeft, toLeft, t)
        val cardTop = lerp(fromTop, toTop, t)
        val inset = lerp(0.dp, PEEK_PAD, t)
        Box(
            Modifier
                .offset { IntOffset(cardLeft.roundToPx(), cardTop.roundToPx()) }
                .size(lerp(posterW, cardW, t), lerp(posterH, cardH, t))
                .shadow(lerp(0.dp, 18.dp, t), RoundedCornerShape(lerp(4.dp, PEEK_CORNER, t)))
                .clip(RoundedCornerShape(lerp(4.dp, PEEK_CORNER, t)))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = t.coerceIn(0f, 1f)))
                .clickable { nav.peek = null; spec.onOpen() },
        ) {
            // The poster at the size it was decoded for: it only moves, never grows past its pixels.
            Box(
                Modifier
                    .offset { IntOffset(inset.roundToPx(), inset.roundToPx()) }
                    .size(posterW, posterH)
                    .clip(RoundedCornerShape(lerp(4.dp, 12.dp, t))),
            ) {
                Poster(spec.title, spec.tileWidth, Modifier.requiredSize(posterW, posterH), corner = 0.dp, showName = true)
            }
            // The details come in from behind the poster as the card opens, and leave first on the way back.
            val d = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(
                    Modifier
                        .offset { IntOffset((PEEK_PAD + posterW + PEEK_GAP).roundToPx(), PEEK_PAD.roundToPx()) }
                        .width(cardW - PEEK_PAD * 2 - posterW - PEEK_GAP)
                        .wrapContentHeight(unbounded = true, align = Alignment.Top)
                        .onGloballyPositioned { c -> detailsHeight = with(density) { c.size.height.toDp() } }
                        .graphicsLayer { alpha = d; translationX = (1f - d) * -16.dp.toPx() },
                ) { spec.details(this) { close() } }
            }
        }
    }
}

/** The lifted card's name: the serif of the title pages, roomy, up to three lines. */
@Composable
internal fun PeekTitle(name: String) {
    Text(
        name,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontSize = 22.sp, lineHeight = 27.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

/** One muted line of facts under the name; nothing for a blank one. */
@Composable
internal fun PeekLine(text: String?) {
    if (text.isNullOrBlank()) return
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** What a title is, for the lifted card: who made it, then its year (or run) and length. */
@Composable
internal fun PeekFacts(t: Title) {
    PeekLine(t.credit)
    PeekLine(listOfNotNull(Fmt.years(t, short = true), Fmt.length(t)).joinToString(" · "))
}
