@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/*
 * The share page (1.0.3, rebuilt from scratch; the owner wanted it "completely revamped"): the card is the screen.
 * The page takes the card's colours as its backdrop, the card sits large in the middle (swipe it for the next look),
 * the looks sit under it as small thumbnails, what's on the card is one line of toggles, and a dock at the bottom
 * has the one likely action as a wide button and the others as round ones. Used by Share to your story, Share with
 * friends, and the year and line cards.
 */

/** A choice on the dock. */
internal class ShareAction(val label: String, val enabled: Boolean, val onClick: () -> Unit, val icon: @Composable (Color) -> Unit)

/** A toggle for what goes on the card. */
internal class ShareToggle(val label: String, val on: Boolean, val onClick: () -> Unit)

@Composable
internal fun SharePage(
    title: String,
    onBack: () -> Unit,
    ratio: Float,
    looks: List<String>,
    look: Int,
    onLook: (Int) -> Unit,
    description: String,
    image: (Int) -> Bitmap?,
    toggles: List<ShareToggle>,
    main: ShareAction,
    others: List<ShareAction>,
) {
    val current = image(look)
    Page(title, onBack = onBack, serif = true, small = true, backdrop = { ShareBackdrop(current) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).navigationBarsPadding().padding(bottom = 12.dp)) {
            // The card, as large as the screen allows. Swipe sideways for the next look.
            val threshold = with(LocalDensity.current) { 56.dp.toPx() }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 8.dp)
                    .pointerInput(look, looks.size) {
                        var dx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dx = 0f },
                            onDragEnd = {
                                if (dx < -threshold && look < looks.lastIndex) onLook(look + 1)
                                else if (dx > threshold && look > 0) onLook(look - 1)
                            },
                        ) { _, d -> dx += d }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shadowElevation = 12.dp,
                    modifier = Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = true),
                ) {
                    Crossfade(look, label = "look") { i ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val b = image(i)
                            if (b == null) LoadingIndicator()
                            else Image(b.asImageBitmap(), contentDescription = description + if (looks.size > 1) ", ${looks[i]}" else "", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }

            // The looks, as thumbnails of the card itself.
            if (looks.size > 1) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                    looks.forEachIndexed { i, name -> LookThumb(name, image(i), ratio, i == look) { onLook(i) } }
                }
            }

            if (toggles.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { toggles.forEach { TogglePill(it) } }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = main.onClick,
                    enabled = main.enabled,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    main.icon(MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(10.dp))
                    Text(main.label, style = MaterialTheme.typography.titleSmall)
                }
                others.forEach { a ->
                    FilledTonalIconButton(
                        onClick = a.onClick,
                        enabled = a.enabled,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.size(56.dp).semantics { contentDescription = a.label },
                    ) { Box(contentAlignment = Alignment.Center) { a.icon(MaterialTheme.colorScheme.onSurface) } }
                }
            }
        }
    }
}

/** The page's backdrop: the card itself, shrunk to a few pixels and stretched (a blur that costs nothing), under ink. */
@Composable
private fun ShareBackdrop(card: Bitmap?) {
    val tiny = remember(card) { card?.let { Bitmap.createScaledBitmap(it, (it.width / 36).coerceAtLeast(2), (it.height / 36).coerceAtLeast(2), true) } }
    val a by animateFloatAsState(if (tiny != null) 1f else 0f, label = "backdrop")
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (tiny != null) Image(tiny.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(0.7f * a))
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xA60F0F11), Color(0xCC0F0F11), Color(0xF20F0F11))),
            ),
        )
    }
}

@Composable
private fun LookThumb(name: String, b: Bitmap?, ratio: Float, selected: Boolean, onClick: () -> Unit) {
    val h = 64.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Tab, onClickLabel = name, onClick = onClick).padding(4.dp),
    ) {
        Box(
            Modifier
                .height(h)
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(8.dp))
                .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .alpha(if (selected) 1f else 0.55f),
        ) {
            if (b != null) Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** On: cream with ink text. Off: a faint fill and muted text. No check marks, no outlines. */
@Composable
private fun TogglePill(t: ShareToggle) {
    val on = t.on
    Box(
        Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(if (on) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f))
            .clickable(role = Role.Switch, onClick = t.onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            t.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** A Material icon for a share action. */
@Composable
internal fun TargetIcon(v: ImageVector, tint: Color) = Icon(v, null, Modifier.size(22.dp), tint = tint)

/** Instagram's outline mark (a rounded square, a lens, a dot), drawn, so no brand asset ships with the app. */
@Composable
internal fun InstagramGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val sw = size.width * 0.09f
        val inset = sw / 2
        drawRoundRect(tint, Offset(inset, inset), Size(size.width - sw, size.height - sw), CornerRadius(size.width * 0.28f), style = Stroke(sw))
        drawCircle(tint, size.width * 0.21f, center, style = Stroke(sw))
        drawCircle(tint, size.width * 0.055f, Offset(size.width * 0.75f, size.height * 0.25f))
    }
}
