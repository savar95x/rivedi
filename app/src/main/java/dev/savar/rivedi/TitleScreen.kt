@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.IntrinsicSize
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.AutoAwesome
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TitleScreen(id: String, from: String? = null) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val t = Store.title(id)
    if (t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val watches = Store.watchesOf(id)
    var deleteWatch by remember { mutableStateOf<Watch?>(null) }
    var deleteTitle by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    val linkScope = rememberCoroutineScope()

    // The story card is one app-wide page (0.78; a page, not a sheet, since 0.81): `Nav.storyFor` opens it.

    // Scores and trailer are saved with the title, so the page is complete the moment it opens. Titles
    // fetched by an older version (detailsV) are refreshed once, and any title once its details are a month old.
    LaunchedEffect(t.id) {
        val old = System.currentTimeMillis() - t.detailsAt > 30L * 24 * 3600 * 1000 || t.detailsV < Wiki.DETAILS_V
        if (t.qid.isBlank() || !old || !refreshedThisRun.add(t.id)) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { Wiki.refresh(t) }.getOrNull() }?.let { Store.putTitle(it) }
    }

    // Scroll only when there's something to scroll to. The page often ends just past the screen (bottom padding),
    // and a few pixels of travel plus Android's stretch effect makes it feel loose for nothing.
    val list = rememberKeptListState("title")
    val slack = with(LocalDensity.current) { 72.dp.roundToPx() }
    val scrollable by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
            list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 ||
                last.index < info.totalItemsCount - 1 || last.offset + last.size - info.viewportEndOffset > slack
        }
    }
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // How far the header has gone: 0 at the top, 1 once the film's name has scrolled under the top bar.
    val gone by remember {
        derivedStateOf {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf 0f
            if (first.index > 0) return@derivedStateOf 1f
            // The big name sits in the header's last ~110 dp; once that has risen under the bar, the bar shows it.
            val bar = with(density) { (statusTop + TitleBarHeight).toPx() }
            val nameTop = first.offset + first.size - with(density) { 110.dp.toPx() }
            ((bar - nameTop) / with(density) { 80.dp.toPx() }).coerceIn(0f, 1f)
        }
    }
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    if (watches.isEmpty()) {
        Unwatched(t, from, onDelete = { deleteTitle = true }, onLink = { link = true })
    } else Box(Modifier.fillMaxSize()) {
    // The film's glow rides with the header (0.51): it scrolls with the page instead of sitting behind it.
    LazyColumn(Modifier.fillMaxSize().scrollingGlow(rememberGlow(t), list), state = list, userScrollEnabled = scrollable) {
        item { Hero(t, from, onDelete = { deleteTitle = true }, onLink = { link = true }) }

        // Log (and Story, once you've watched it) as one pair; the quieter extras as three round buttons below.
        item { TitleActions(t, watches) { nav.storyFor = it.id } }

        // Your watches. Shows: grouped by what they cover ("Season 2", "Whole show"), anything in progress first.
        if (watches.isNotEmpty()) {
            item { SectionTitle(if (watches.size == 1) "Your watch" else "Your watches · ${watches.size}") }
            val first = watches.firstOrNull { it.watching }?.id ?: watches.first().id
            val groups: List<Pair<String?, List<Watch>>> = if (t.kind == Kind.TV) {
                (watches.filter { it.watching } + watches.filter { !it.watching })
                    .groupBy { Shows.part(it, t).ifBlank { "Whole show" } }.toList()
            } else {
                listOf(null to watches)
            }
            groups.forEach { (label, list) ->
                if (label != null && groups.size > 1) {
                    item(key = "h:$label") {
                        Text(
                            label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                }
                items(list, key = { it.id }) { w ->
                    WatchCard(
                        t, w,
                        open = w.id == first,
                        onEdit = { nav.open(Route.Log(t.id, w.id)) },
                        onFinish = { nav.open(Route.Log(t.id, w.id, finish = true)) },
                        onStory = { nav.storyFor = w.id },
                        onDelete = { deleteWatch = w },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Lines you kept from it (0.38), in a serif like the Lines tab, where they're edited.
        if (t.lines.isNotEmpty()) {
            item { SectionTitle(if (t.lines.size == 1) "A line you kept" else "Lines you kept · ${t.lines.size}") }
            items(t.lines.asReversed(), key = { "line:" + it.id }) { l ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text("“" + l.text + "”", style = MaterialTheme.typography.bodyLarge, fontFamily = QuoteFont)
                        val by = listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, l.note.ifBlank { null }).joinToString(" · ")
                        if (by.isNotBlank()) Text(by, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(32.dp)) }
        item { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }
    // The top bar (0.51): back and ⋮ stay put; behind them the page's colour fills in as the header scrolls away, so
    // nothing runs under the clock, and the film's name settles in once the big one has gone.
    val surface = MaterialTheme.colorScheme.surface
    val fill = if (scrolled) gone else 0f
    Column(
        Modifier.fillMaxWidth()
            .drawBehind {
                // A soft band under the clock as soon as anything scrolls, then the solid bar.
                val band = if (scrolled) 0.85f else 0f
                drawRect(Brush.verticalGradient(0f to surface.copy(alpha = maxOf(band, fill)), 1f to surface.copy(alpha = fill)))
            }
            .statusBarsPadding(),
    ) {
        TitleBar(t, onDelete = { deleteTitle = true }, onLink = { link = true }, name = gone)
    }
    }

    deleteWatch?.let { w ->
        AlertDialog(
            onDismissRequest = { deleteWatch = null },
            title = { Text("Delete this watch?") },
            text = { Text("Your thoughts from " + (if (w.dated) Fmt.longDay(w.date) else "this watch") + if (w.memos.isNotEmpty()) " and its voice memos will be gone." else " will be gone.") },
            confirmButton = { TextButton(onClick = { Store.deleteWatch(w.id); deleteWatch = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteWatch = null }) { Text("Cancel") } },
        )
    }
    if (deleteTitle) {
        AlertDialog(
            onDismissRequest = { deleteTitle = false },
            title = { Text("Remove ${t.name}?") },
            text = { Text(if (watches.isEmpty()) "It comes off your watchlist." else "Every watch of it, with its thoughts and voice memos, will be deleted.") },
            confirmButton = { TextButton(onClick = { deleteTitle = false; Store.deleteTitle(t.id); nav.back() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deleteTitle = false }) { Text("Cancel") } },
        )
    }
    if (link) {
        TextDialog("Link to Wikidata", "Wikidata or IMDb link or id", "Q13417189 or tt0816692", onDismiss = { link = false }) { input ->
            link = false
            linkScope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val q = Wiki.resolveId(input)
                        if (q != null) Wiki.refresh(t.copy(qid = q)) else null
                    }
                }
                r.onSuccess { n ->
                    val tt = Regex("""\btt\d{5,}\b""").find(input)?.value
                    when {
                        n != null -> { Store.putTitle(n); nav.toast("Linked") }
                        tt != null -> { Store.putTitle(t.copy(imdb = tt)); nav.toast("Saved the IMDb id") }
                        else -> nav.toast("Not found on Wikidata")
                    }
                }.onFailure { nav.toast(describeLookup(it)) }
            }
        }
    }
}

private val refreshedThisRun = mutableSetOf<String>()

/** Log (and Story once watched), then Watchlist · Trailer · Streaming, then how long it has waited. */
@Composable
private fun TitleActions(t: Title, watches: List<Watch>, modifier: Modifier = Modifier.padding(horizontal = 20.dp).padding(top = 12.dp), gap: androidx.compose.ui.unit.Dp = 24.dp, onStory: (Watch) -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val latest = watches.maxWithOrNull(compareBy<Watch>({ it.day }, { it.createdAt }))
    // Log again is the one big button; everything else is one row of small icon-and-label buttons under it (0.81: no
    // more stacked full-width buttons).
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        Button(onClick = { nav.open(Route.Log(t.id)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (watches.isEmpty()) "Log a watch" else "Log again", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().offset(y = -(gap / 3))) {
            if (latest != null) Action(Icons.Rounded.AutoAwesome, "Story") { onStory(latest) }
            // Shows (0.76): start watching (it goes to Watchlist → Shows); while watching, where you are, opening the
            // progress page. Hidden once you've finished it, unless you're watching it again.
            if (t.kind == Kind.TV) {
                val on = watches.firstOrNull { Shows.onShelf(it) }
                val finished = watches.any { !it.watching }
                if (on != null || !finished) {
                    Action(Icons.Rounded.Tv, if (on != null) Shows.progress(on).label else "Start", selected = on != null) {
                        nav.open(Route.Progress((on ?: Shows.start(t)).id))
                    }
                }
            }
            Action(
                if (t.onWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                "Watchlist",
                selected = t.onWatchlist,
            ) {
                // With Undo (0.93.1): the button is the only sign it happened.
                if (t.onWatchlist) removeFromWatchlist(nav, t) else {
                    Store.setWatchlist(t.id, true)
                    nav.undo("Added to your watchlist") { Store.restoreWatchlist(t) }
                }
            }
            Action(Icons.Rounded.PlayArrow, "Trailer", enabled = t.trailer.isNotBlank()) {
                openUrl(ctx, "https://www.youtube.com/watch?v=${t.trailer}")
            }
            Action(Icons.Rounded.LiveTv, "Streaming") {
                openUrl(ctx, "https://www.justwatch.com/in/search?q=" + Uri.encode(t.name))
            }
        }
        // How long it has waited: the one thing that helps you prune a list that only grows.
        if (t.onWatchlist) t.watchlistAt?.let { at ->
            Text(
                Fmt.waiting(at),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().offset(y = -(gap / 3)),
            )
        }
    }
}

/** The top bar's height under the status bar: back and ⋮ (40 dp buttons with 4 dp around). */
internal val TitleBarHeight = 56.dp

/** Back, and the ⋮ menu (share, refresh, pin, link, Wikipedia, remove), floating over the poster. */
@Composable
private fun TitleBar(t: Title, onDelete: () -> Unit, onLink: () -> Unit, name: Float = 0f) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var addLine by remember { mutableStateOf(false) }
    if (addLine) LineDialog(t, null, onDismiss = { addLine = false }) { Store.saveLine(t.id, it); addLine = false }
    var menu by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    Row(Modifier.fillMaxWidth().height(TitleBarHeight).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(
            onClick = { nav.back() },
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        // The film's name, in the serif, once the header has scrolled away ([name] is how far it's faded in).
        Text(
            t.name,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).graphicsLayer { alpha = name },
        )
        Box {
            FilledIconButton(
                onClick = { menu = true },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface),
            ) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Share with friends") },
                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    onClick = { menu = false; nav.inviteFor = t.id },
                )
                if (t.qid.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Refresh details") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { runCatching { Wiki.refresh(t) } }
                                r.onSuccess { n -> if (n != null) { Store.putTitle(n); nav.toast("Details updated") } }
                                    .onFailure { nav.toast(describeLookup(it)) }
                            }
                        },
                    )
                }
                if (t.onWatchlist) {
                    DropdownMenuItem(
                        text = { Text(if (t.pinnedAt != null) "Unpin from watchlist" else "Pin to top of watchlist") },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                        onClick = { menu = false; togglePin(nav, t) },
                    )
                }
                if (t.qid.isBlank()) {
                    // Added by hand: link it, so it gets details and the ids later analysis groups by.
                    DropdownMenuItem(
                        text = { Text("Link to Wikidata") },
                        leadingIcon = { Icon(Icons.Rounded.Link, null) },
                        onClick = { menu = false; onLink() },
                    )
                }
                if (t.wiki.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Open on Wikipedia") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        onClick = { menu = false; openUrl(ctx, "https://en.wikipedia.org/wiki/" + Uri.encode(t.wiki.replace(' ', '_'))) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Add a line") },
                    leadingIcon = { Icon(Icons.Rounded.FormatQuote, null) },
                    onClick = { menu = false; addLine = true },
                )
                DropdownMenuItem(
                    text = { Text("Remove from Rivedi") },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

/**
 * A title you haven't watched yet (0.27, the owner's ask): one fixed screen, nothing to scroll and nothing to bounce.
 * Centred on purpose: 0.28–0.29 tried the poster on the left with the words beside it and the owner disliked both;
 * he chose this one back (0.30).
 * The blurred poster fills the back; the poster itself, sharp, takes whatever height is left after the title, the
 * scores and the buttons, so it's as big as the screen allows. Tap it for the full poster.
 */
@Composable
private fun Unwatched(t: Title, from: String?, onDelete: () -> Unit, onLink: () -> Unit) {
    var viewer by remember { mutableStateOf(false) }
    if (viewer) PosterViewer(t) { viewer = false }
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().background(surface)) {
        if (t.poster.isNotBlank()) {
            PosterBackdrop(t, Modifier.fillMaxSize(), blur = 32.dp)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = 0.55f),
                        0.45f to surface.copy(alpha = 0.7f),
                        0.7f to surface.copy(alpha = 0.95f),
                        1f to surface,
                    ),
                ),
            )
        }
        // The film's glow over the veil, so the lower half is lit faintly too (0.50).
        Box(Modifier.fillMaxSize().filmGlow(rememberGlow(t), reach = 0.6f, floor = 0.35f))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TitleBar(t, onDelete, onLink)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                val w = minOf(maxWidth, maxHeight / 1.5f)
                if (w >= 48.dp) {
                    Poster(
                        t, w, corner = 16.dp, shared = from,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "View poster") { viewer = true },
                    )
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (Genres.of(t).isNotEmpty()) {
                    Text(
                        Genres.of(t).take(2).joinToString("  ·  ").uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(t.name, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = QuoteFont), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = Fmt.meta(t)
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            val scores = listOfNotNull(Imdb.rating(t.imdb)?.let { Score("IMDb", it) }) + t.scores
            if (scores.isNotEmpty()) Scores(scores, Modifier.padding(horizontal = 40.dp).padding(top = 20.dp))
            TitleActions(t, emptyList(), Modifier.padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp), gap = 18.dp) {}
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        // The cards sit 16 dp in; the heading starts CONTENT_INSET into them (0.77).
        modifier = modifier.padding(start = 16.dp + CONTENT_INSET, end = 24.dp, top = 28.dp, bottom = 8.dp),
    )
}

/**
 * The film the way a streaming app opens it: its poster across the whole width, fading into the page, with the
 * title set on the fade at the bottom. Then the critics' scores in one even strip. Nothing about the story: no
 * plot, no premise, no tagline. Without a poster (added by hand), just the bar and the title.
 */
@Composable
private fun Hero(t: Title, from: String?, onDelete: () -> Unit, onLink: () -> Unit) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    var viewer by remember { mutableStateOf(false) }
    if (viewer) PosterViewer(t) { viewer = false }
    val surface = MaterialTheme.colorScheme.surface
    // The back and ⋮ buttons live in the page's own top bar since 0.51 (it stays put and fills in as you scroll), so
    // the header only keeps room for them.
    val title: @Composable () -> Unit = {
        // Genres as a small overline, the title, one line of facts. Then air, then the critics, quietly.
        Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.Start) {
            if (Genres.of(t).isNotEmpty()) {
                Text(
                    Genres.of(t).take(2).joinToString("  ·  ").uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
            }
            // The film's name in the serif (0.49, DESIGN.md: serif means "this is the film").
            Text(t.name, style = MaterialTheme.typography.headlineLarge.copy(fontFamily = QuoteFont), textAlign = TextAlign.Start, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = Fmt.meta(t)
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start)
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        if (t.poster.isNotBlank()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Most of a 2:3 poster: tall enough to fill the screen's top, cropped from the bottom.
                // Softly blurred (0.26): Wikipedia's posters are small, and stretched this wide they looked low-res.
                // Tap the header for the poster itself, sharp, at a size it can hold.
                // The poster you tapped grows into this header (0.50, Shared.kt).
                Box(Modifier.posterShared(from).fillMaxWidth().height(maxWidth * 1.3f).clickable(onClickLabel = "View poster") { viewer = true }) {
                    // The poster melts into the page by fading out (0.50), not by painting the page's colour over it,
                    // so the film's glow behind the page shows through without a seam.
                    PosterBackdrop(
                        t,
                        Modifier.matchParentSize()
                            .graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    Brush.verticalGradient(0.42f to Color.Black, 0.78f to Color.Black.copy(alpha = 0.25f), 1f to Color.Transparent),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                                )
                            },
                        blur = 10.dp,
                        placeholder = false,
                    )
                    // A touch of shade under the status bar and the buttons.
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(
                                0f to surface.copy(alpha = 0.45f),
                                0.16f to surface.copy(alpha = 0f),
                            ),
                        ),
                    )
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()) { title() }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                Spacer(Modifier.height(TitleBarHeight + 24.dp))
                title()
            }
        }
        val scores = listOfNotNull(Imdb.rating(t.imdb)?.let { Score("IMDb", it) }) + t.scores
        if (scores.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Scores(scores, Modifier.padding(horizontal = 40.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** IMDb, Rotten Tomatoes, Metacritic side by side: equal cells, full names, no lines or box. */
@Composable
private fun Scores(scores: List<Score>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        scores.take(3).forEach { s ->
            Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(s.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** An icon in a tonal circle with a short label under it. */
@Composable
private fun RowScope.Action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp)
            .alpha(if (enabled) 1f else 0.38f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(if (selected) Accent.selected else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (selected) Accent.onSelected else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One watch (0.51, reordered in 0.74): up top the score, large in coral, with "· 3 more" as a quiet expander, and the
 * date under it as a small muted label. Right under it, why this score: the verdict, in the upright serif a step
 * larger than the reading text, no label. Then Thoughts in the upright serif, four lines and More, opening in place at
 * full width; the memos (one row, "7 memos · 6:23", Play all, tap for the list), their transcripts folded and never
 * offered when they're already in Thoughts; and last the small details (going in, how you watched, what it asks, the
 * story line) under grey caps. Older watches start folded to their top line; tap it to open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchCard(
    t: Title,
    w: Watch,
    onEdit: () -> Unit,
    onFinish: () -> Unit,
    onStory: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    open: Boolean = true,
) {
    var shown by remember(w.id) { mutableStateOf(open) }
    val scheme = MaterialTheme.colorScheme
    val st = Store.settings
    val empty = !w.watching && w.scores.isEmpty() && w.mood.isBlank() && w.thoughts.isBlank() && w.why.isBlank() &&
        w.context.isEmpty() && w.memos.isEmpty() && w.wanted.isBlank() && w.energy.isBlank() && w.effort.isBlank() && w.bestWith.isBlank() && w.line.isBlank()
    // The scores: the headline leads (any other first score keeps its name), the rest behind "· n more".
    val ids = st.axes.map { it.id }.filter { it in w.scores } + w.scores.keys.filter { k -> st.axes.none { it.id == k } }
    val head = st.axes.firstOrNull { it.id in w.scores } ?: ids.firstOrNull()?.let { id -> AxisDef(id, st.axisLabel(id)) }
    val rest = ids.filter { it != head?.id }
    var all by remember(w.id) { mutableStateOf(false) }
    Surface(color = scheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize()) {
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !empty) { shown = !shown }.padding(start = 20.dp, end = 4.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (head != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (head.id != st.headline?.id) {
                                Text(head.label + " ", style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
                            }
                            // The watch card's score: the coral pill, a size up (0.85).
                            w.scores[head.id]?.let { ScorePill(Scores.text(it), large = true) }
                            if (rest.isNotEmpty()) {
                                val turn by animateFloatAsState(if (all) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "chevron")
                                Row(
                                    Modifier.padding(start = 6.dp, bottom = 3.dp).clip(RoundedCornerShape(50))
                                        .clickable(onClickLabel = if (all) "Hide scores" else "Show scores") { all = !all; shown = true }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("·  ${rest.size} more", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp).graphicsLayer { rotationZ = turn }, tint = scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    // When, small and muted ("Tue 24 Nov 2026"), with what part of a show and whether it was a rewatch.
                    val date = when {
                        w.watching && w.stoppedAt != null -> "Stopped at " + Shows.progress(w).label
                        w.watching -> "Watching since " + (if (w.dated) Fmt.day(w.date) else Fmt.watched(w, long = false))
                        w.dated -> CARD_DAY.format(w.date)
                        else -> Fmt.watched(w, long = false)
                    }
                    Text(
                        listOfNotNull(date, Shows.partWithEpisodes(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() }, "Rewatch".takeIf { Store.isRewatch(w) }).joinToString(" · "),
                        style = if (head == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                        color = if (head == null) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Share to story") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; onStory() })
                        DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            // The other scores, unfolding from the top line: three to a row in a tonal block.
            AnimatedVisibility(
                visible = all && rest.isNotEmpty(),
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(scheme.surfaceContainerHigh).padding(vertical = 14.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    rest.chunked(3).forEach { row ->
                        Row {
                            row.forEach { id ->
                                Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    w.scores[id]?.let { ScorePill(Scores.text(it)) }
                                    Spacer(Modifier.height(4.dp))
                                    Text(st.axisLabel(id), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (empty) {
                TextButton(onClick = onEdit, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)) { Text("Add your thoughts") }
            } else if (shown) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    // What you said: why this score (the verdict, a step larger), Thoughts (the main reading), the memos.
                    // Long reading text is upright serif; italic is only for short quotes (0.74).
                    if (w.why.isNotBlank() || w.thoughts.isNotBlank() || w.memos.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (w.why.isNotBlank()) {
                                ExpandableText(
                                    w.why, lines = 3,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont, fontSize = 20.sp, lineHeight = 28.sp),
                                )
                            }
                            if (w.thoughts.isNotBlank()) {
                                ExpandableText(
                                    w.thoughts, lines = 4,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont, fontSize = 17.sp, lineHeight = 26.sp),
                                )
                            }
                            if (w.memos.isNotEmpty()) MemoStack(w.memos, w.thoughts)
                        }
                    }
                    // Memorable is asked a few days after: a quiet text action, not a row (0.51).
                    val days = if (w.dated) java.time.temporal.ChronoUnit.DAYS.between(w.date, java.time.LocalDate.now()) else -1
                    val nudge = st.advanced && !w.watching && "memorable" !in w.scores && st.activeAxes.any { it.id == "memorable" } && days in 2..60
                    if (w.watching || nudge) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (w.watching) {
                                FilledTonalButton(onClick = onFinish) {
                                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Finished it")
                                }
                            }
                            if (nudge) {
                                Text(
                                    "Rate how it's stayed  ›",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onEdit).padding(vertical = 6.dp),
                                )
                            }
                        }
                    }
                    // The rest, smaller and muted, close together.
                    val goingIn = listOfNotNull(
                        w.mood.takeIf { it.isNotBlank() },
                        w.wanted.takeIf { it.isNotBlank() }?.let { "Wanted ${Opts.label(it).replaceFirstChar { c -> c.lowercase() }}" },
                        w.energy.takeIf { it.isNotBlank() }?.let(Opts::label),
                    )
                    val how = st.dimensions.mapNotNull { w.context[it.id]?.let(Opts::label) }
                    val asks = listOfNotNull(
                        w.effort.takeIf { it.isNotBlank() }?.let(Opts::label),
                        w.bestWith.takeIf { it.isNotBlank() }?.let {
                            when (it) {
                                "alone" -> "Best alone"
                                "a_cinema" -> "Best in a cinema"
                                else -> "Best with " + Opts.label(it).replaceFirstChar { c -> c.lowercase() }
                            }
                        },
                    )
                    if (goingIn.isNotEmpty() || how.isNotEmpty() || asks.isNotEmpty() || w.line.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (goingIn.isNotEmpty()) Detail("Going in") { ExpandableText(goingIn.joinToString(" · "), lines = 2, style = detailStyle()) }
                            if (how.isNotEmpty()) Detail("How you watched") { Text(how.joinToString(" · "), style = detailStyle()) }
                            if (asks.isNotEmpty()) Detail("What it asks") { Text(asks.joinToString(" · "), style = detailStyle()) }
                            if (w.line.isNotBlank()) Detail("On your story") { Text("“${w.line}”", style = detailStyle(), fontStyle = FontStyle.Italic) }
                        }
                    }
                }
            }
        }
    }
}

private val CARD_DAY = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.getDefault())

@Composable
private fun detailStyle() = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A secondary detail: its label in small grey caps, its text muted under it. */
@Composable
private fun Detail(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
        content()
    }
}

@Composable
fun Pill(text: String, strong: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.clip(CircleShape).background(if (strong) scheme.primaryContainer else scheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (strong) scheme.onPrimaryContainer else scheme.onSurface)
    }
}

/** Plays a memo, downloading it from Drive first if it was recorded on another phone. */
internal fun play(ctx: android.content.Context, nav: Nav, scope: kotlinx.coroutines.CoroutineScope, m: Memo, here: Boolean, onHere: () -> Unit) {
    if (here) {
        Player.toggle(ctx, m)
    } else {
        scope.launch {
            if (Drive.fetch(ctx, m)) { onHere(); Player.toggle(ctx, m) } else nav.toast(Drive.error ?: "Couldn't get it from Drive")
        }
    }
}

/** A memo row for the log screen: play / pause, its length, and a scrubber while it's loaded. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MemoRow(m: Memo, number: Int? = null, onDelete: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val loaded = Player.playing == m.file
    val playing = loaded && !Player.paused
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).animateContentSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Drive.downloading == m.file) {
                LoadingIndicator(Modifier.size(48.dp))
            } else {
                IconButton(onClick = { play(ctx, nav, scope, m, here) { here = true } }, enabled = here || Drive.on) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
                }
            }
            Text(
                (if (number != null) "Memo $number" else "Voice memo") + " · " + when {
                    here -> Fmt.duration(m.durationMs)
                    Drive.on -> Fmt.duration(m.durationMs) + " · in Drive"
                    else -> "on another phone"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (here || Drive.on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
            if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Delete memo") }
        }
        if (loaded) MemoScrubber(Modifier.padding(bottom = 4.dp))
    }
}

/**
 * The memos of a watch, compact: one pill each ("▶ 1 · 3:49"), and one scrubber under them for whichever is
 * loaded, with 10-second jumps either side.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun Memos(memos: List<Memo>) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            memos.forEachIndexed { i, m ->
                var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
                val loaded = Player.playing == m.file
                val playing = loaded && !Player.paused
                val enabled = here || Drive.on
                Surface(
                    onClick = { play(ctx, nav, scope, m, here) { here = true } },
                    enabled = enabled,
                    shape = RoundedCornerShape(50),
                    color = if (loaded) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                    contentColor = if (loaded) scheme.onSecondaryContainer else scheme.onSurface,
                ) {
                    Row(Modifier.heightIn(min = 40.dp).padding(start = 10.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (Drive.downloading == m.file) {
                            LoadingIndicator(Modifier.size(20.dp))
                        } else {
                            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            listOfNotNull((i + 1).toString().takeIf { memos.size > 1 }, if (enabled) Fmt.duration(m.durationMs) else "on another phone").joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (enabled) LocalContentColor.current else scheme.onSurfaceVariant,
                        )
                        if (!here && Drive.on && Drive.downloading != m.file) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.CloudDownload, "In Drive", Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (memos.any { it.file == Player.playing }) MemoScrubber()
    }
}

/** Drag anywhere in the loaded memo, or jump 10 seconds back or forward. */
@Composable
fun MemoScrubber(modifier: Modifier = Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { Player.skip(-10_000) }) { Icon(Icons.Rounded.Replay10, "Back 10 seconds") }
            Slider(
                value = drag ?: Player.progress,
                onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let(Player::seek); drag = null },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { Player.skip(10_000) }) { Icon(Icons.Rounded.Forward10, "Forward 10 seconds") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 52.dp)) {
            val at = drag?.let { (it * Player.durationMs).toLong() } ?: Player.positionMs.toLong()
            Text(Fmt.duration(at), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(Fmt.duration(Player.durationMs.toLong()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

/**
 * Long text, cut to [lines] with a quiet "More" under it; tapping either opens it in place (no ripple: it's
 * text, not a button).
 */
@Composable
fun ExpandableText(raw: String, lines: Int, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    // Blank lines at the ends drew as an empty gap under Thoughts (0.81, seen on Source Code: a transcript appended
    // with line breaks); runs of blank lines inside fold to one. Display only: the note itself is untouched.
    val text = remember(raw) { raw.trim().replace(Regex("\\n\\s*\\n(\\s*\\n)+"), "\n\n") }
    var open by remember(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    val toggle = Modifier.clickable(interactionSource = null, indication = null, enabled = cut || open) { open = !open }
    Column(Modifier.animateContentSize()) {
        Text(
            text,
            style = style,
            maxLines = if (open) Int.MAX_VALUE else lines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
            modifier = toggle,
        )
        if (cut || open) {
            Text(
                if (open) "Less" else "More",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = toggle.padding(top = 4.dp),
            )
        }
    }
}
