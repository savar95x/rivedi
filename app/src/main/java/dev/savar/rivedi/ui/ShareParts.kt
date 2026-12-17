@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/*
 * The parts both share pages are built from (1.0.1, "One share page"): the cards side by side to swipe through, a
 * small caps label over each group of choices, and the round targets the card goes to.
 */

/**
 * The looks as cards you swipe through, the current one in the middle and its neighbours peeking in, dimmed. Tapping
 * a neighbour brings it in. Dots and the look's name sit under it.
 */
@Composable
internal fun CardPager(
    state: PagerState,
    height: Dp,
    ratio: Float,
    labels: List<String>,
    description: String,
    image: (Int) -> Bitmap?,
) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardW = height * ratio
        val side = ((maxWidth - cardW) / 2).coerceAtLeast(24.dp)
        HorizontalPager(
            state = state,
            contentPadding = PaddingValues(horizontal = side),
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxWidth().height(height),
        ) { page ->
            val off = ((state.currentPage - page) + state.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = 1f - 0.1f * off
                        scaleX = s; scaleY = s
                        alpha = 1f - 0.55f * off
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = page != state.currentPage,
                        role = Role.Button,
                        onClickLabel = labels[page],
                    ) { scope.launch { state.animateScrollToPage(page) } },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val b = image(page)
                    if (b == null) LoadingIndicator()
                    else Image(b.asImageBitmap(), contentDescription = "$description, ${labels[page]}", contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(20.dp)))
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        labels.indices.forEach { i ->
            val on = i == state.currentPage
            val w by animateDpAsState(if (on) 18.dp else 6.dp, label = "dot")
            val c by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dot")
            Box(Modifier.padding(horizontal = 3.dp).size(width = w, height = 6.dp).clip(CircleShape).background(c))
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        labels[state.currentPage],
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** Small spaced caps over a group of choices ("ON THE CARD"). */
@Composable
internal fun ShareLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.2.em, fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 10.dp),
    )
}

/** One place the card can go: a round button with its name under it. [primary] is the cream one, the likely pick. */
@Composable
internal fun ShareTarget(label: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit, icon: @Composable (Color) -> Unit) {
    val bg = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
        Surface(onClick = onClick, enabled = enabled, shape = CircleShape, color = bg, modifier = Modifier.size(60.dp)) {
            Box(contentAlignment = Alignment.Center) { icon(if (enabled) fg else fg.copy(alpha = 0.38f)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A Material icon for [ShareTarget]. */
@Composable
internal fun TargetIcon(v: ImageVector, tint: Color) = Icon(v, null, Modifier.size(24.dp), tint = tint)

/** Instagram's outline mark (a rounded square, a lens, a dot), drawn, so no brand asset ships with the app. */
@Composable
internal fun InstagramGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val sw = size.width * 0.09f
        val inset = sw / 2
        drawRoundRect(tint, Offset(inset, inset), Size(size.width - sw, size.height - sw), CornerRadius(size.width * 0.28f), style = Stroke(sw))
        drawCircle(tint, size.width * 0.21f, center, style = Stroke(sw))
        drawCircle(tint, size.width * 0.055f, Offset(size.width * 0.75f, size.height * 0.25f))
    }
}
