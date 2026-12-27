package dev.savar.rivedi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Which period Rewind covers; kept while the app is open. */
object InsightPrefs {
    /** The year Rewind shows, null for all time. */
    var year by mutableStateOf<Int?>(LocalDate.now().year)
    var span: Span
        get() = if (year == null) Span.ALL else Span.YEAR
        set(v) { year = if (v == Span.YEAR) LocalDate.now().year else null }
}

/**
 * Rewind's period, for the tab and every page behind it: an arrow back through your years, and one forward, past this year,
 * to All time. Always one tap, nothing to open, and nothing that looks as if it could be swiped.
 */
@Composable
internal fun RewindPeriod(modifier: Modifier = Modifier) {
    val now = LocalDate.now().year
    val stops: List<Int?> = remember(Store.watches, now) { (Store.diary().filter { !it.watching }.mapNotNull { it.year } + now).filter { it <= now }.distinct().sorted() + null }
    val at = stops.indexOf(InsightPrefs.year).let { if (it < 0) stops.lastIndex - 1 else it }
    val style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFont, fontSize = 15.sp, letterSpacing = (-0.4).sp)
    fun name(y: Int?) = y?.toString() ?: "All time"
    @Composable
    fun Step(to: Int, icon: androidx.compose.ui.graphics.vector.ImageVector) {
        val there = to in stops.indices
        IconButton(onClick = { InsightPrefs.year = stops[to] }, enabled = there, modifier = Modifier.size(width = 40.dp, height = 48.dp)) {
            Icon(icon, if (there) "Show " + name(stops[to]) else null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (there) 0.8f else 0.2f), modifier = Modifier.size(24.dp))
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Step(at - 1, Icons.AutoMirrored.Rounded.KeyboardArrowLeft)
        // As wide as its longest label, so the arrows never move under your finger.
        Box(contentAlignment = Alignment.Center) {
            Text("All time", style = style, maxLines = 1, modifier = Modifier.alpha(0f).clearAndSetSemantics {})
            Text(name(stops[at]), style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
        Step(at + 1, Icons.AutoMirrored.Rounded.KeyboardArrowRight)
    }
}

/** Everything Rewind's numbers need, from the live store, for [year] or (null) all time. */
fun insightInput(year: Int?, now: LocalDate = LocalDate.now()): InsightInput = InsightInput(
    diary = Store.diary(),
    titles = Store.titles,
    headline = Store.settings.headline?.id,
    imdb = { t -> Critics.imdb(t) },
    watchlist = Store.watchlist(),
    rewatchIds = Store.rewatchIds(),
    today = if (year != null && year < now.year) LocalDate.of(year, 12, 31) else now,
    span = if (year == null) Span.ALL else Span.YEAR,
    past = year != null && year < now.year,
)

/** Rewind's sections for [year], worked out off the main thread whenever the journal changes. Null while working. */
@Composable
fun rememberRewind(year: Int?): RewindData? {
    // The last result is kept (0.51): coming back to Rewind it's there at once, so the page is as long as when you
    // left and the scroll position comes back with it. Worked out again (off the main thread) only when data changes.
    val key = RewindCache.Key(Store.watches, Store.titles, Store.settings, year)
    val state by produceState(RewindCache.get(key), Store.watches, Store.titles, Store.settings, year) {
        RewindCache.get(key)?.let { value = it; return@produceState }
        val input = insightInput(year)
        value = withContext(Dispatchers.Default) { RewindData.of(input) }.also { RewindCache.put(key, it) }
    }
    return state
}

private object RewindCache {
    data class Key(val watches: Any, val titles: Any, val settings: Any, val year: Int?)
    // One per period, so switching back and forth doesn't work it out again.
    private val values = HashMap<Int?, Pair<Key, RewindData>>()
    // Identity, not equality: the store replaces its lists and maps on every change, and comparing thousands of
    // watches field by field would cost more than it saves.
    fun get(k: Key): RewindData? = values[k.year]?.takeIf { (key, _) -> key.watches === k.watches && key.titles === k.titles && key.settings === k.settings }?.second
    fun put(k: Key, v: RewindData) { values[k.year] = k to v }
}
