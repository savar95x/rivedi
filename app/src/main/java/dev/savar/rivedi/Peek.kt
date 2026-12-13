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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.launch

/**
 * A Gallery poster lifted out of the wall (0.93.2, the owner's ask: "animate fluidly"). Long-press a tile and its
 * poster grows from where it sits into a floating card in the middle of the screen, the details fading in under it;
 * tap outside or Back and it shrinks back into its tile. The tile itself is hidden while it's lifted, so the poster
 * reads as one object moving, not a copy. Drawn by [PeekLayer] over every screen.
 *
 * [from] is the tile's bounds in root coordinates; [tileWidth] the size the poster was decoded at (scaled up while
 * lifted, so nothing reloads mid-animation; Wikipedia's posters are smaller than the tile's pixels anyway).
 */
class PeekSpec(
    val key: String,
    val title: Title,
    val from: Rect,
    val tileWidth: Dp,
    val onOpen: () -> Unit,
    val details: @Composable ColumnScope.(close: () -> Unit) -> Unit,
)

/** The poster's width once lifted, and the card around it. */
private val PEEK_POSTER = 188.dp
private val PEEK_PAD = 14.dp
private val PEEK_CORNER = 22.dp

@Composable
internal fun PeekLayer(nav: Nav) {
    val spec = nav.peek ?: return
    val scope = rememberCoroutineScope()
    val p = remember(spec) { Animatable(0f) }
    var closing by remember(spec) { mutableStateOf(false) }
    // A soft spring with no bounce: grows quickly, settles gently, the same curve both ways.
    val motion = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    LaunchedEffect(spec) { p.animateTo(1f, motion) }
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
    var detailsHeight by remember(spec) { mutableStateOf(96.dp) }
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .background(Color.Black.copy(alpha = 0.55f * p.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        val t = p.value
        // Where the tile was, in this layer's coordinates.
        val fromLeft = with(density) { (spec.from.left - origin.x).toDp() }
        val fromTop = with(density) { (spec.from.top - origin.y).toDp() }
        val fromW = with(density) { spec.from.width.toDp() }
        // The lifted card: centred, the poster on top, the details under it.
        val cardW = PEEK_POSTER + PEEK_PAD * 2
        val cardH = PEEK_PAD + PEEK_POSTER * 1.5f + detailsHeight
        val toLeft = (maxWidth - cardW) / 2
        val toTop = ((maxHeight - cardH) / 2).coerceAtLeast(24.dp)
        // The card grows out of the poster: at rest it's exactly the tile, at the end the whole card.
        val cardLeft = lerp(fromLeft, toLeft, t)
        val cardTop = lerp(fromTop, toTop, t)
        val cardWidth = lerp(fromW, cardW, t)
        val cardHeight = lerp(fromW * 1.5f, cardH, t)
        val posterW = lerp(fromW, PEEK_POSTER, t)
        val inset = lerp(0.dp, PEEK_PAD, t)
        Box(
            Modifier
                .offset { IntOffset(cardLeft.roundToPx(), cardTop.roundToPx()) }
                .size(cardWidth, cardHeight)
                .shadow(lerp(0.dp, 16.dp, t), RoundedCornerShape(lerp(4.dp, PEEK_CORNER, t)))
                .clip(RoundedCornerShape(lerp(4.dp, PEEK_CORNER, t)))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = t.coerceIn(0f, 1f)))
                .clickable { nav.peek = null; spec.onOpen() },
        ) {
            // The poster, decoded once at the tile's size and scaled, so it never reloads while it moves.
            Box(
                Modifier
                    .offset { IntOffset(inset.roundToPx(), inset.roundToPx()) }
                    .size(posterW, posterW * 1.5f)
                    .clip(RoundedCornerShape(lerp(4.dp, 14.dp, t))),
            ) {
                val s = posterW / spec.tileWidth
                Poster(
                    spec.title,
                    spec.tileWidth,
                    Modifier.requiredSize(spec.tileWidth, spec.tileWidth * 1.5f).graphicsLayer {
                        scaleX = s; scaleY = s; transformOrigin = TransformOrigin(0f, 0f)
                    },
                    corner = 0.dp,
                    showName = true,
                )
            }
            // The details fade and rise in over the last part of the growth, and leave first on the way back.
            val d = ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
            Column(
                Modifier
                    .offset { IntOffset(PEEK_PAD.roundToPx(), (PEEK_PAD + PEEK_POSTER * 1.5f).roundToPx()) }
                    .fillMaxWidth()
                    .wrapContentHeight(unbounded = true, align = androidx.compose.ui.Alignment.Top)
                    // The card's final height follows what the details need (a title on two lines, the buttons).
                    .onGloballyPositioned { c -> with(density) { c.size.height.toDp() }.let { if (it > 0.dp) detailsHeight = it } }
                    .padding(end = PEEK_PAD * 2, top = 12.dp, bottom = PEEK_PAD)
                    .graphicsLayer { alpha = d; translationY = (1f - d) * 12.dp.toPx() },
            ) { spec.details(this) { close() } }
        }
    }
}

