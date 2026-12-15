@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Picking several entries at once (0.94.37, the owner's ask), in the Diary and the Watchlist, List and Gallery alike.
 * It starts from the tab's ⋮ → Select, never from a long-press: long-press keeps lifting the row or poster into its
 * window, unchanged, in or out of selecting. While selecting, a tap ticks or unticks; ×, Back, leaving the tab or
 * running an action ends it. Keys say what they are: `d:` a Diary watch, `t:` a watchlist title, `s:` a show you're
 * watching (its watch).
 */
object Select {
    /** "diary" or "watchlist" while selecting there; null otherwise. */
    var scope by mutableStateOf<String?>(null)
        private set
    val keys = mutableStateListOf<String>()

    fun on(s: String) = scope == s
    fun start(s: String) { keys.clear(); scope = s }
    fun end() { scope = null; keys.clear() }
    fun toggle(k: String) { if (k in keys) keys.remove(k) else keys.add(k) }
    /** Selects every key in [all], or clears them all if they're all selected already. */
    fun all(all: List<String>) {
        if (all.isNotEmpty() && keys.containsAll(all)) keys.removeAll(all.toSet())
        else all.forEach { if (it !in keys) keys.add(it) }
    }

    /** This element's state: null when its screen isn't selecting, else whether it's ticked. */
    fun state(s: String, k: String): Boolean? = if (scope == s) k in keys else null
}

/** One action in the selection bar: an icon over a short label. */
internal class SelectAction(val label: String, val icon: ImageVector, val destructive: Boolean = false, val run: () -> Unit)

/**
 * The tick on a poster while selecting: an empty ring, or a coral disc with a check (Accent, a small highlight), the
 * poster dimmed under it. In a row it sits on the small poster's centre; on a Gallery tile, in its top corner.
 */
@Composable
internal fun BoxScope.SelectMark(selected: Boolean, corner: Boolean, size: Dp = 22.dp) {
    val dim by animateFloatAsState(if (selected) 0.45f else if (corner) 0f else 0.25f, label = "dim")
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = dim)))
    val place = if (corner) Modifier.align(Alignment.TopEnd).padding(8.dp) else Modifier.align(Alignment.Center)
    if (selected) {
        Box(place.size(size).clip(CircleShape).background(Accent.fill), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, "Selected", Modifier.size(size - 6.dp), tint = Accent.onFill)
        }
    } else {
        Box(place.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.30f)).border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape))
    }
}

/**
 * The bar at the bottom while selecting, where the floating button was: × and the count, then the actions, each an
 * icon over its label. It rises over a message like the button does. Actions run on whatever is ticked.
 */
@Composable
internal fun BoxScope.SelectionBar(visible: Boolean, count: Int, actions: List<SelectAction>, onClose: () -> Unit) {
    val lift by androidx.compose.animation.core.animateDpAsState(LocalNav.current.lift, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "lift")
    AnimatedVisibility(
        visible,
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp).offset(y = -lift),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            modifier = Modifier.shadow(16.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(28.dp)),
        ) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Stop selecting") }
                Text(
                    if (count == 0) "Select" else "$count",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    actions.forEach { a -> SelectButton(a) }
                }
            }
        }
    }
}

@Composable
private fun SelectButton(a: SelectAction) {
    val ink = if (a.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Surface(onClick = a.run, shape = RoundedCornerShape(16.dp), color = Color.Transparent, contentColor = ink) {
        Column(Modifier.width(58.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(a.icon, null, Modifier.size(20.dp))
            Spacer(Modifier.height(3.dp))
            Text(a.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        }
    }
}
