@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchFor { LOG, WATCHLIST, PAST }

/** Marks a title as watched at an unknown date (a show: the whole thing). Returns the new watch's id. */
private fun addPast(t: Title): String {
    val w = Watch(titleId = t.id, day = 0, precision = Precision.UNKNOWN, whole = t.kind == Kind.TV)
    Store.saveWatch(w)
    return w.id
}

/**
 * Find a film or show (Wikipedia + Wikidata), or add one by hand. Picking fetches its details (director, runtime,
 * genres, poster) and saves the title, then hands it back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchPage(purpose: SearchFor, onDismiss: () -> Unit, onPicked: (Title) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Wiki.Hit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Titles being fetched right now: several at once, so quick taps down a list all land.
    val opening = remember { mutableStateListOf<String>() }
    // The query the current hits answer, so "Add by hand" only shows once a search has really come back.
    var answered by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val nav = LocalNav.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Past watches and the watchlist stay open to add several in a row: title id → what this sheet added (the
    // watch's id, or the title's for the watchlist); tap again to take it back.
    val added = remember { mutableStateMapOf<String, String>() }
    val past = purpose == SearchFor.PAST
    val many = purpose != SearchFor.LOG
    val haptics = LocalHapticFeedback.current
    fun close() {
        val n = added.size + opening.size // still loading counts: they finish after the sheet closes
        if (past && n > 0) nav.toast("Added $n past ${if (n == 1) "watch" else "watches"}")
        onDismiss()
    }

    // Enter on the keyboard searches now instead of after the pause.
    var now by remember { mutableIntStateOf(0) }
    var seen by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, now) {
        val q = query.trim()
        if (q.length < 2) { hits = emptyList(); error = null; answered = null; searching = false; return@LaunchedEffect }
        val instant = now != seen
        seen = now
        if (!instant) delay(350)
        searching = true
        val r = withContext(Dispatchers.IO) { runCatching { Wiki.search(q) } }
        searching = false
        r.onSuccess { hits = it; error = null }.onFailure { error = describeLookup(it) }
        answered = q
    }
    // Logging, what you watched is most often already on your watchlist (1.0.7): it's there before you type, a tap away
    // with no lookup, and narrows as you type, ahead of the search's answer. Pinned first; nothing that isn't out yet.
    val waiting = remember(purpose, Store.titles) {
        if (purpose != SearchFor.LOG) emptyList()
        else Store.watchlist().filter { it.isOut() }.sortedByDescending { it.pinnedAt != null }.map { it to haystack(listOf(it.name)) }
    }
    val mine = remember(waiting, query) {
        val q = Query(query)
        if (q.blank) waiting.map { it.first } else waiting.filter { q.hits(it.second) }.take(3).map { it.first }
    }
    val mineIds = remember(mine) { mine.map { it.id }.toSet() }
    val found = hits.filter { it.id !in mineIds }

    FocusWhenIn(focus)

    /** Adds in this sheet (past watches, watchlist); the log hands the title back instead. */
    fun take(t: Title) {
        when (purpose) {
            SearchFor.PAST -> added[t.id] = addPast(t)
            // Back on the Watchlist, the list it went to is the one that's open.
            SearchFor.WATCHLIST -> { Store.setWatchlist(t.id, true); if (t.kind != WatchlistPrefs.segment) nav.lists.forgetUnder(partsKey("watchlist") + t.kind.name); WatchlistPrefs.choose(ctx, t.kind); added[t.id] = t.id }
            SearchFor.LOG -> onPicked(t)
        }
        if (many) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    fun pick(h: Wiki.Hit) {
        if (h.id in opening || (!many && opening.isNotEmpty())) return
        added[h.id]?.let {
            if (past) Store.deleteWatch(it) else Store.setWatchlist(h.id, false)
            added.remove(h.id)
            return
        }
        if (past && Store.watchesOf(h.id).isNotEmpty()) return // already in the diary
        if (purpose == SearchFor.WATCHLIST && Store.title(h.id)?.onWatchlist == true) return // already there
        val known = Store.title(h.id)
        opening += h.id
        // Adding several (watchlist, past watches) runs outside the sheet, so tapping Done before a title has
        // finished loading still adds it. The log waits in the sheet: it opens the log screen next.
        (if (many) Bg.scope else scope).launch {
            val r = withContext(Dispatchers.IO) { runCatching { Wiki.details(h) } }
            // Offline or a hiccup: keep what the search gave us; "Refresh details" can fill the rest in later.
            val t = r.getOrNull() ?: known ?: Title(h.id, h.kind, h.name, h.year, qid = h.qid, wiki = h.wiki, poster = h.poster)
            Store.putTitle(t)
            opening -= h.id
            take(Store.title(t.id) ?: t)
        }
    }

    // A full page since 0.81 (the owner found sheets jittery): a small bar with Back, and Done when adding several.
    // Only when there's something to say on the way out; otherwise Back is the page's own, and follows the finger.
    androidx.activity.compose.BackHandler(enabled = past && added.size + opening.size > 0) { close() }
    Page(
        when (purpose) {
            SearchFor.LOG -> "What did you watch?"
            SearchFor.WATCHLIST -> "Add to watchlist"
            SearchFor.PAST -> "Add past watches"
        },
        onBack = { close() },
        serif = true,
        small = true,
        actions = {
            if (many) {
                androidx.compose.material3.Button(onClick = { close() }, modifier = Modifier.padding(end = 12.dp)) {
                    val n = added.size + opening.size
                    Text(if (n == 0) "Done" else "Done · $n")
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().padding(top = 4.dp)) {
            SearchField(
                query, { query = it }, "Films and shows", Modifier.padding(horizontal = 16.dp),
                focusRequester = focus, onSearch = { now++ },
            )
            // A thin bar in a fixed slot while searching: the results stay put instead of jumping under a spinner.
            Box(Modifier.fillMaxWidth().height(8.dp).padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            val nav0 = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + nav0)) {
                error?.let { e ->
                    item { Text(e, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = CONTENT_INSET, vertical = 8.dp)) }
                }
                if (mine.isNotEmpty()) {
                    item("mine") {
                        Text(
                            "On your watchlist",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = CONTENT_INSET, top = 8.dp, bottom = 8.dp),
                        )
                    }
                    itemsIndexed(mine, key = { _, t -> "m:" + t.id }) { i, t ->
                        Box(Modifier.padding(bottom = if (i == mine.lastIndex) 0.dp else ListGap)) {
                            PosterRow(
                                t, groupShape(i, mine.size), onClick = { onPicked(t) },
                                line = { YearLine(t, extra = t.credit.ifBlank { null }, mark = t.kind == Kind.TV, style = rowSub()) },
                            )
                        }
                    }
                    item("minegap") { Spacer(Modifier.height(16.dp)) }
                }
                itemsIndexed(found, key = { _, h -> h.id }) { i, h ->
                    val mark = when {
                        h.id in added -> Mark.ADDED
                        past && Store.watchesOf(h.id).isNotEmpty() -> Mark.WATCHED
                        purpose == SearchFor.WATCHLIST && Store.title(h.id)?.onWatchlist == true -> Mark.WATCHED
                        purpose == SearchFor.LOG && Store.title(h.id) != null -> Mark.WATCHED
                        else -> Mark.NONE
                    }
                    Box(Modifier.padding(bottom = if (i == found.lastIndex) 0.dp else ListGap)) {
                        HitRow(h, groupShape(i, found.size), busy = h.id in opening, mark = mark) { pick(h) }
                    }
                }
                // Only once a search has come back (or failed): "Not on Wikipedia" is wrong while it's still looking.
                if (query.trim().length >= 2 && !searching && answered == query.trim()) {
                    item("manual") {
                        Box(Modifier.padding(top = if (found.isEmpty()) 0.dp else 16.dp)) {
                            Pill(onClick = { manual = true }, padding = PaddingValues(start = CONTENT_INSET, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
                                Box(Modifier.width(ROW_POSTER), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Add “${query.trim()}” by hand", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Not on Wikipedia, or no connection", style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (manual) {
        ManualTitleDialog(query.trim(), onDismiss = { manual = false }) { t ->
            manual = false
            Store.putTitle(t)
            take(Store.title(t.id) ?: t)
        }
    }
}

internal fun describeLookup(e: Throwable): String = when {
    e is java.net.UnknownHostException -> "No connection"
    e is java.net.SocketTimeoutException -> "Wikipedia didn't answer in time"
    e is HttpStatusException && e.code == 429 -> "Too many searches: wait a moment"
    e is HttpStatusException -> "Wikipedia answered ${e.code}"
    else -> "Search failed: ${e.message}"
}

private enum class Mark { NONE, WATCHED, ADDED }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HitRow(h: Wiki.Hit, shape: androidx.compose.ui.graphics.Shape, busy: Boolean, mark: Mark, onClick: () -> Unit) {
    // The lists' row since 1.0.7: the same poster, paddings and type as the Diary's and the Watchlist's.
    Pill(onClick = { if (!busy) onClick() }, shape = shape, padding = PaddingValues(start = CONTENT_INSET, end = 12.dp, top = ROW_PAD, bottom = ROW_PAD)) {
        // Memory only (0.94.48): a search result never leaves its poster on disk; a title once added is stored as usual.
        Poster(Title(h.id, h.kind, h.name, h.year, poster = h.poster), ROW_POSTER, corner = 10.dp, showName = false, persist = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            // Wikipedia's own one-liner ("2014 film by Christopher Nolan") tells same-named titles apart.
            Text(
                h.description.replaceFirstChar { it.uppercase() },
                style = rowSub(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            when {
                busy -> LoadingIndicator(Modifier.size(32.dp))
                mark == Mark.ADDED -> Icon(Icons.Rounded.CheckCircle, "Added: tap to undo", tint = MaterialTheme.colorScheme.primary)
                mark == Mark.WATCHED -> Icon(Icons.Rounded.Check, "Already in Rivedi", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ManualTitleDialog(initial: String, onDismiss: () -> Unit, onSave: (Title) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var year by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(Kind.MOVIE) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add by hand") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Segmented(Kind.entries, kind, { it.label }) { kind = it }
                OutlinedTextField(name, { name = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    year, { v -> year = v.filter { it.isDigit() }.take(4) },
                    label = { Text("Year") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(Title(Title.customId(), kind, name.trim(), year.toIntOrNull())) },
            ) { Text("Add") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
