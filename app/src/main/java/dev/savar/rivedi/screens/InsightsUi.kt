package dev.savar.rivedi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Which period Rewind covers (this year or all time); kept while the app is open. */
object InsightPrefs {
    var span by mutableStateOf(Span.YEAR)
}

/** Everything Rewind's numbers need, from the live store. */
fun insightInput(span: Span): InsightInput = InsightInput(
    diary = Store.diary(),
    titles = Store.titles,
    headline = Store.settings.headline?.id,
    imdb = { t -> Critics.imdb(t) },
    watchlist = Store.watchlist(),
    rewatchIds = Store.rewatchIds(),
    today = LocalDate.now(),
    span = span,
)

/** Rewind's sections for [span], worked out off the main thread whenever the journal changes. Null while working. */
@Composable
fun rememberRewind(span: Span): RewindData? {
    // The last result is kept (0.51): coming back to Rewind it's there at once, so the page is as long as when you
    // left and the scroll position comes back with it. Worked out again (off the main thread) only when data changes.
    val key = RewindCache.Key(Store.watches, Store.titles, Store.settings, span)
    val state by produceState(RewindCache.get(key), Store.watches, Store.titles, Store.settings, span) {
        RewindCache.get(key)?.let { value = it; return@produceState }
        val input = insightInput(span)
        value = withContext(Dispatchers.Default) { RewindData.of(input) }.also { RewindCache.put(key, it) }
    }
    return state
}

private object RewindCache {
    data class Key(val watches: Any, val titles: Any, val settings: Any, val span: Span)
    // One per span, so switching back and forth doesn't work it out again.
    private val values = HashMap<Span, Pair<Key, RewindData>>()
    // Identity, not equality: the store replaces its lists and maps on every change, and comparing thousands of
    // watches field by field would cost more than it saves.
    fun get(k: Key): RewindData? = values[k.span]?.takeIf { (key, _) -> key.watches === k.watches && key.titles === k.titles && key.settings === k.settings }?.second
    fun put(k: Key, v: RewindData) { values[k.span] = k to v }
}
