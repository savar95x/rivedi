@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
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
    // The keyboard comes up once the page is in (0.81.1), not ahead of it over the screen fading out.
    LaunchedEffect(Unit) { delay(Through.SETTLE); runCatching { focus.requestFocus() } }

    /** Adds in this sheet (past watches, watchlist); the log hands the title back instead. */
    fun take(t: Title) {
        when (purpose) {
            SearchFor.PAST -> added[t.id] = addPast(t)
            SearchFor.WATCHLIST -> { Store.setWatchlist(t.id, true); added[t.id] = t.id }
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
    androidx.activity.compose.BackHandler { close() }
    Page(
        when (purpose) {
            SearchFor.LOG -> "What did you watch?"
            SearchFor.WATCHLIST -> "Add to watchlist"
            SearchFor.PAST -> "Add past watches"
        },
        onBack = { close() },
        small = true,
        actions = {
            if (many) {
                androidx.compose.material3.Button(onClick = { close() }, modifier = Modifier.padding(end = 8.dp)) {
                    val n = added.size + opening.size
                    Text(if (n == 0) "Done" else "Done · $n")
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().padding(top = 4.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Films and shows") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { now++ }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            )
            // A thin bar in a fixed slot while searching: the results stay put instead of jumping under a spinner.
            Box(Modifier.fillMaxWidth().height(8.dp).padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                error?.let { e ->
                    item { Text(e, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
                }
                items(hits, key = { it.id }) { h ->
                    val mark = when {
                        h.id in added -> Mark.ADDED
                        past && Store.watchesOf(h.id).isNotEmpty() -> Mark.WATCHED
                        purpose == SearchFor.WATCHLIST && Store.title(h.id)?.onWatchlist == true -> Mark.WATCHED
                        purpose == SearchFor.LOG && Store.title(h.id) != null -> Mark.WATCHED
                        else -> Mark.NONE
                    }
                    HitRow(h, busy = h.id in opening, mark = mark) { pick(h) }
                }
                // Only once a search has come back (or failed): "Not on Wikipedia" is wrong while it's still looking.
                if (query.trim().length >= 2 && !searching && answered == query.trim()) {
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        ListItem(
                            modifier = Modifier.clickable { manual = true },
                            leadingContent = { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text("Add “${query.trim()}” by hand") },
                            supportingContent = { Text("Not on Wikipedia, or no connection") },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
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
private fun HitRow(h: Wiki.Hit, busy: Boolean, mark: Mark, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).clickable(enabled = !busy, onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Memory only (0.94.48): a search result never leaves its poster on disk; a title once added is stored as usual.
        Poster(Title(h.id, h.kind, h.name, h.year, poster = h.poster), 48.dp, corner = 8.dp, showName = false, persist = false)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Wikipedia's own one-liner ("2014 film by Christopher Nolan") tells same-named titles apart.
            Text(
                h.description.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
