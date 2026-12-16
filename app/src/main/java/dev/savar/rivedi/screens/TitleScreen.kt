@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.em
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.withLink
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.IntrinsicSize
import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * A film or show's page (0.94, the owner's design: "the poster is on stage"). One centred column for every title,
 * watched or not: the poster with its glow, genres, the name in the serif, release date and length, the critics in
 * one strip, Log, your entries (the latest as a card, older ones as slim rows, each opening its own page), the
 * top-billed cast and who made it, and a Google search to end on. Nothing about the story, and nothing shown that
 * isn't known: a missing piece hides its row.
 */
@Composable
fun TitleScreen(id: String, from: String? = null) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val t = Store.title(id)
    if (t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val watches = Store.watchesOf(id).sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })
    // The title you opened last is the film Keep a line guesses from the app shortcut (0.94.47).
    LaunchedEffect(id) { LinePrefs.opened(ctx, id) }
    var deleteTitle by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    val linkScope = rememberCoroutineScope()
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current

    // Scores and trailer are saved with the title, so the page is complete the moment it opens. Titles
    // fetched by an older version (detailsV) are refreshed once, and any title once its details are a month old.
    LaunchedEffect(t.id) {
        val old = System.currentTimeMillis() - t.detailsAt > 30L * 24 * 3600 * 1000 || t.detailsV < Wiki.DETAILS_V
        if (preview || t.qid.isBlank() || !old || !refreshedThisRun.add(t.id)) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { Wiki.refresh(t) }.getOrNull() }?.let { Store.putTitle(it) }
    }
    // A show only TVmaze knows never refreshes from Wikidata: its cast comes straight from TVmaze, once (0.94).
    LaunchedEffect(t.id) {
        if (preview || t.kind != Kind.TV || t.qid.isNotBlank() || t.cast.isNotEmpty() || !castTried.add(t.id)) return@LaunchedEffect
        val cast = withContext(Dispatchers.IO) { runCatching { Maze.castFor(t) }.getOrDefault(emptyList()) }
        if (cast.isNotEmpty()) Store.setCast(t.id, cast)
    }

    // Scroll only when there's something to scroll to: a few pixels of travel plus Android's stretch feels loose.
    // Every title page opens at its top (0.94.7, the owner: don't remember where you were on it).
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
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
    // Where the big name ends, in the window; once it has risen under the top bar, the bar shows the name.
    var nameBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val gone by remember {
        derivedStateOf {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf 0f
            if (first.index > 0) return@derivedStateOf 1f
            val bar = with(density) { (statusTop + TitleBarHeight).toPx() }
            ((bar - nameBottom) / with(density) { 48.dp.toPx() } + 1f).coerceIn(0f, 1f)
        }
    }
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    var allEntries by remember(t.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = scrollable) {
            item(key = "hero") { StageHero(t, from, top = statusTop + TitleBarHeight + 12.dp) { nameBottom = it } }

            val ratings = TitlePage.ratings(t, Imdb.rating(t.imdb))
            if (ratings.isNotEmpty()) item(key = "ratings") {
                RatingsStrip(ratings, Modifier.padding(top = 26.dp)) { source ->
                    openUrl(ctx, TitlePage.google(listOfNotNull(t.name, t.year?.toString(), source).joinToString(" ")))
                }
            }

            item(key = "act") { PrimaryAction(t, watches, Modifier.padding(top = if (ratings.isEmpty()) 30.dp else 24.dp)) }

            // Your entries (0.94): the latest as a card, older ones as slim rows; three, then "Show all n" in place.
            if (watches.isNotEmpty()) {
                item(key = "entries") { SpacedCaps("Your entries · ${watches.size}", Modifier.padding(top = 34.dp)) }
                val shown = if (allEntries) watches else watches.take(3)
                shown.forEachIndexed { i, w ->
                    item(key = "w:" + w.id) {
                        if (i == 0) {
                            LatestEntry(t, w, Modifier.padding(horizontal = 20.dp), onStory = { nav.storyFor = w.id }) { nav.open(Route.Entry(w.id)) }
                        } else {
                            EntryRow(t, w, Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), onStory = { nav.storyFor = w.id }) { nav.open(Route.Entry(w.id)) }
                        }
                    }
                }
                if (watches.size > 3 && !allEntries) item(key = "all") {
                    TextButton(onClick = { allEntries = true }, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) { Text("Show all ${watches.size}") }
                }
            }

            // Lines you kept from it (0.38), as plain rows like the cast, then "Keep a line" (0.94.47). A title you've
            // watched always has the section; one you haven't only once it holds a line.
            if (t.lines.isNotEmpty() || watches.isNotEmpty()) {
                item(key = "lines") {
                    SpacedCaps(
                        when (t.lines.size) { 0 -> "Lines"; 1 -> "A line you kept"; else -> "Lines you kept · ${t.lines.size}" },
                        Modifier.padding(top = 34.dp),
                    )
                }
                val lines = t.lines.asReversed()
                lines.forEachIndexed { i, l ->
                    item(key = "line:" + l.id) {
                        PlainRow(
                            "“" + l.text + "”",
                            sub = listOfNotNull(l.who.ifBlank { null }?.let { "— $it" }, l.note.ifBlank { null }).joinToString(" · ").ifBlank { null },
                            divider = i > 0,
                            onClick = { nav.open(Route.FilmLines(t.id)) },
                        )
                    }
                }
                item(key = "line:add") { KeepLineRow(divider = lines.isNotEmpty()) { nav.open(Route.KeepLine(t.id)) } }
            }

            // Starring: the top-billed cast, then who made it. Names open a Google search.
            val cast = t.cast.take(3)
            if (cast.isNotEmpty() || t.credit.isNotBlank()) {
                if (cast.isNotEmpty()) {
                    item(key = "cast") { SpacedCaps("Starring", Modifier.padding(top = 34.dp)) }
                    cast.forEachIndexed { i, name ->
                        item(key = "cast:$i") { PlainRow(name, divider = i > 0, onClick = { openUrl(ctx, TitlePage.google(name)) }) }
                    }
                }
                if (t.credit.isNotBlank()) item(key = "credit") {
                    CreditLine(t, Modifier.padding(horizontal = 24.dp).padding(top = if (cast.isEmpty()) 34.dp else 14.dp)) { openUrl(ctx, TitlePage.google(it)) }
                }
            }

            item(key = "google") {
                SearchOnGoogle(Modifier.padding(horizontal = 20.dp).padding(top = 34.dp, bottom = 36.dp)) { openUrl(ctx, TitlePage.google(TitlePage.searchQuery(t))) }
            }
            item(key = "end") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
        }
        // The top bar (0.51): back, the bookmark and ⋮ stay put; behind them the page's colour fills in as the poster
        // scrolls away, and the name settles in once the big one has gone.
        val surface = MaterialTheme.colorScheme.surface
        val fill = if (scrolled) gone else 0f
        Column(
            Modifier.fillMaxWidth()
                .drawBehind {
                    val band = if (scrolled) 0.85f else 0f
                    drawRect(Brush.verticalGradient(0f to surface.copy(alpha = maxOf(band, fill)), 1f to surface.copy(alpha = fill)))
                }
                .statusBarsPadding(),
        ) {
            TitleBar(t, onDelete = { deleteTitle = true }, onLink = { link = true }, name = fill)
        }
    }

    if (deleteTitle) {
        AlertDialog(
            onDismissRequest = { deleteTitle = false },
            title = { Text("Remove ${t.name}?") },
            text = { Text((if (watches.isEmpty()) "It goes to the bin." else "It goes to the bin with every watch of it, thoughts and voice memos included.") + " You can restore it from Settings → Bin for ${Bin.DAYS} days.") },
            confirmButton = { TextButton(onClick = {
                deleteTitle = false
                // Into the bin (0.94.39), not gone for good.
                Store.binTitle(t.id)
                nav.back()
                nav.undo("Moved ${t.name} to the bin") { Store.restoreTitle(t.id) }
            }) { Text("Remove") } },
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
private val castTried = mutableSetOf<String>()

/** The title page's pure parts (0.94), tested. */
object TitlePage {
    private val DAY = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
    private val MONTH = java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.ENGLISH)

    /** "1 Apr 2011", "Apr 2011" or "2011" from [Title.released]; else the year; else null. */
    fun date(t: Title): String? {
        val r = t.released
        return when (r.length) {
            10 -> runCatching { DAY.format(java.time.LocalDate.parse(r)) }.getOrNull()
            7 -> runCatching { MONTH.format(java.time.YearMonth.parse(r)) }.getOrNull()
            4 -> r.toIntOrNull()?.toString()
            else -> null
        } ?: t.year?.toString()
    }

    /** A show's seasons, "4 seasons" / "1 season", or null. */
    fun seasons(t: Title): String? =
        (t.seasons ?: t.seasonEpisodes.size.takeIf { it > 0 })?.let { if (it == 1) "1 season" else "$it seasons" }

    /** A show's run by [Fmt.years] ("2010 – 2017", "2022 – Present", "2019"), its start from [Title.released] if known. */
    fun run(t: Title): String? {
        val y = t.released.take(4).toIntOrNull() ?: t.year ?: return null
        return Fmt.years(t.copy(year = y))
    }

    /**
     * The line under the name (0.94.2), only what's known, a dot between: a film's full date and runtime, "23 May 1980 ·
     * 2h 24m"; a show's run, seasons and episode length, "2010 – 2017 · 4 seasons · 1h 28m episodes".
     */
    fun dateLine(t: Title): List<String> = if (t.kind == Kind.TV) {
        listOfNotNull(run(t), seasons(t), Fmt.runtime(t.runtime)?.let { "$it episodes" })
    } else {
        listOfNotNull(date(t), Fmt.runtime(t.runtime))
    }

    /**
     * Tomatoes, IMDb, Metacritic: IMDb in the middle (0.94.8, the owner's ask), only the ones there are: (label, value,
     * the source's full name).
     */
    fun ratings(t: Title, imdb: String?): List<Triple<String, String, String>> = listOfNotNull(
        t.scores.firstOrNull { it.source == "Rotten Tomatoes" && it.value.isNotBlank() }?.let { Triple("Tomatoes", it.value, "Rotten Tomatoes") },
        imdb?.takeIf { it.isNotBlank() }?.let { Triple("IMDb", it, "IMDb") },
        t.scores.firstOrNull { it.source == "Metacritic" && it.value.isNotBlank() }?.let { Triple("Metacritic", it.value, "Metacritic") },
    )

    /** "Source Code 2011", "Dark 2017 TV series": the page's own search. */
    fun searchQuery(t: Title): String = listOfNotNull(t.name, t.year?.toString(), "TV series".takeIf { t.kind == Kind.TV }).joinToString(" ")

    fun google(q: String): String = "https://www.google.com/search?q=" + Uri.encode(q)

    /** The first line of what you said about a watch, for a slim row: why this score, else Thoughts, else a transcript. */
    fun firstLine(w: Watch): String? =
        (w.why.ifBlank { null } ?: w.thoughts.ifBlank { null } ?: w.memos.firstNotNullOfOrNull { it.transcript.ifBlank { null } })
            ?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotBlank() }
}

/** The muted label above a section: small spaced caps, 24 dp in, 14 dp above its content. */
@Composable
private fun SpacedCaps(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.2.em, fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 24.dp, end = 24.dp, bottom = 14.dp),
    )
}

/** The line under the name (0.94.1): quieter than before, still clearly readable; its dot quieter still. */
private val Caption = Color(0xFF8F8A83)
private val Dot = Color(0xFF6A665F)

/**
 * The poster on stage: centred, with the poster's colour as a soft wash behind it that's gone by the ratings; then the
 * genres, the name (balanced lines, never cut short) and the date line. [onName] gets where the name ends, in the window.
 */
@Composable
private fun StageHero(t: Title, from: String?, top: androidx.compose.ui.unit.Dp, onName: (Float) -> Unit) {
    var viewer by remember { mutableStateOf(false) }
    if (viewer) PosterViewer(t) { viewer = false }
    val glow = rememberGlow(t)
    val shown by animateFloatAsState(if (glow.isEmpty()) 0f else 1f, androidx.compose.animation.core.tween(450), label = "glow")
    val posterW = 146.dp
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().drawBehind {
            if (shown <= 0f) return@drawBehind
            val main = glow.first()
            val second = glow.getOrNull(1) ?: main
            val c = Offset(size.width / 2, top.toPx() + posterW.toPx() * 0.75f)
            // Out to just past the bottom of the hero, where the ratings begin.
            val r = (size.height - c.y + 40.dp.toPx()).coerceAtLeast(posterW.toPx())
            // Drawn past the hero's own bottom (0.94.1): clipped to it, the wash ended in a hard dark band under the
            // date line. Now it reaches nothing well before its circle's edge, wherever that falls.
            val reach = androidx.compose.ui.geometry.Size(size.width, c.y + r * 1.1f)
            drawRect(Brush.radialGradient(0f to main.copy(alpha = GLOW_DARK * 1.3f * shown), 0.55f to main.copy(alpha = GLOW_DARK * 0.5f * shown), 1f to Color.Transparent, center = c, radius = r * 1.1f), size = reach)
            drawRect(Brush.radialGradient(0f to second.copy(alpha = GLOW_DARK * 0.5f * shown), 1f to Color.Transparent, center = c + Offset(size.width * 0.18f, -r * 0.2f), radius = r * 0.8f), size = reach)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(top))
        // The poster's shadow waits for it to land (0.94.81, the owner: "a shadowed outline of the poster" ran ahead
        // of it). It belongs to the page, not to the flying poster, so it stood at the landing spot before the poster
        // got there; now it's off while it flies and comes up once it's in place.
        val sharedScope = LocalShared.current
        val flying = sharedScope?.isTransitionActive == true && PosterFlight.flying
        val landed by animateFloatAsState(if (flying) 0f else 1f, androidx.compose.animation.core.tween(if (flying) 0 else 220), label = "posterLanded")
        Poster(
            t, posterW, corner = 14.dp, shared = from,
            // The thin highlight is on the poster itself (0.95.13, the owner: it came up abruptly after the poster
            // landed). It flies in with this copy, fading in as the open starts, and over a lifted Gallery poster it
            // takes over from the cream edge as that copy fades: one edge turning into the other.
            edge = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
            modifier = Modifier
                .shadow(28.dp * landed, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .clickable(onClickLabel = "View poster") { viewer = true },
        )
        val genres = Genres.of(t).take(3)
        if (genres.isNotEmpty()) {
            Spacer(Modifier.height(30.dp))
            Text(
                genres.joinToString(" · ").uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.2.em, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(10.dp))
        } else {
            Spacer(Modifier.height(26.dp))
        }
        // The film's name in the serif (DESIGN.md: serif means "this is the film"): balanced lines, never cut short.
        Text(
            t.name,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontFamily = QuoteFont,
                fontSize = 34.sp,
                lineHeight = 37.sp,
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                textAlign = TextAlign.Center,
            ),
            modifier = Modifier.padding(horizontal = 24.dp).onGloballyPositioned { onName(it.positionInWindow().y + it.size.height) },
        )
        val line = TitlePage.dateLine(t)
        if (line.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            DateLine(line)
        }
    }
}

/**
 * `23 May 1980 · 2h 24m` (0.94.1's quiet style): a small round dot between the parts, nothing either side. If it won't
 * fit on one line (a show's "… · 1h 28m episodes"), the last part moves to a second centred line: never shrunk or cut.
 */
@Composable
private fun DateLine(parts: List<String>) {
    @Composable
    fun Line(ps: List<String>) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ps.forEachIndexed { i, p ->
                if (i > 0) Box(Modifier.padding(horizontal = 10.dp).size(3.dp).background(Dot, CircleShape))
                Text(p, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontFeatureSettings = "tnum"), color = Caption, maxLines = 1, softWrap = false)
            }
        }
    }
    androidx.compose.ui.layout.Layout(
        content = {
            Line(parts)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Line(parts.dropLast(1))
                Line(parts.takeLast(1))
            }
        },
        modifier = Modifier.padding(horizontal = 24.dp),
    ) { m, c ->
        val one = m[0].measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
        val p = if (one.width <= c.maxWidth || parts.size < 2) one else m[1].measure(c.copy(minWidth = 0))
        layout(p.width.coerceAtMost(c.maxWidth), p.height) { p.place(0, 0) }
    }
}

/** The critics, one equal column each, hairlines between and around; tap one to search for it. */
@Composable
private fun RatingsStrip(ratings: List<Triple<String, String, String>>, modifier: Modifier = Modifier, onTap: (String) -> Unit) {
    val hair = Color.White.copy(alpha = 0.07f)
    Row(
        modifier.padding(horizontal = 20.dp).fillMaxWidth()
            .drawBehind {
                drawRect(hair, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
                drawRect(hair, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
            }
            .height(IntrinsicSize.Min),
    ) {
        ratings.forEachIndexed { i, (label, value, source) ->
            if (i > 0) Box(Modifier.padding(vertical = 16.dp).width(1.dp).fillMaxHeight().background(hair))
            Column(
                Modifier.weight(1f).clickable(onClickLabel = "Search $source") { onTap(source) }.padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(value, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** Log it / Log again, full width; a show's Start / where you are under it; how long it has waited. */
@Composable
private fun PrimaryAction(t: Title, watches: List<Watch>, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    Column(modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onClick = { nav.open(Route.Log(t.id)) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Icon(if (watches.isEmpty()) Icons.Rounded.Edit else Icons.Rounded.Replay, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (watches.isEmpty()) "Log it" else "Log again", maxLines = 1)
        }
        // Shows (0.76): start watching; while watching, where you are, opening the progress page. Hidden once you've
        // finished it, unless you're watching it again.
        if (t.kind == Kind.TV) {
            val on = watches.firstOrNull { Shows.onShelf(it) }
            val finished = watches.any { !it.watching }
            if (on != null || !finished) {
                FilledTonalButton(
                    onClick = { nav.open(Route.Progress((on ?: Shows.start(t)).id)) },
                    shape = CircleShape,
                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Rounded.Tv, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (on != null) "Watching · " + Shows.progress(on).label else "Start watching", maxLines = 1)
                }
            }
        }
        // How long it has waited: the one thing that helps you prune a list that only grows.
        if (t.onWatchlist) t.watchlistAt?.let { at ->
            Text(
                Fmt.waiting(at),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** "Fri 11 Dec 2026", "Watching since …" or "Stopped at …": when a watch was, alone. */
private fun watchWhen(w: Watch): String = when {
    w.watching && w.stoppedAt != null -> "Stopped at " + Shows.progress(w).label
    w.watching -> "Watching since " + (if (w.dated) Fmt.day(w.date) else Fmt.watched(w, long = false))
    w.dated -> CARD_DAY.format(w.date)
    else -> Fmt.watched(w, long = false)
}

/** When a watch was, for its card or row: "Fri 11 Dec 2026", "Watching since …", with the part of a show and Rewatch. */
internal fun entryDate(t: Title, w: Watch): String {
    return listOfNotNull(watchWhen(w), Shows.part(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() }, "Rewatch".takeIf { Store.isRewatch(w) }).joinToString(" · ")
}

/** The latest entry: score and date, a share button, what you said, the memos. Tap for the whole entry. */
@Composable
private fun LatestEntry(t: Title, w: Watch, modifier: Modifier = Modifier, onStory: () -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val head = Store.settings.headlineOf(w)
    Surface(onClick = onOpen, color = scheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = modifier.entryShared(w.id).fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (head != null) {
                    ScorePill(Scores.text(head))
                    Spacer(Modifier.width(10.dp))
                }
                Text(entryDate(t, w), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(scheme.surfaceContainerHighest).clickable(onClickLabel = "Share to story", onClick = onStory),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Share, "Share to story", Modifier.size(18.dp)) }
            }
            val said = w.why.ifBlank { null } ?: w.thoughts.ifBlank { null }
            if (said != null) {
                Text(
                    said.trim(),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.5.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (w.memos.isNotEmpty()) MemoStack(w.memos, w.thoughts)
        }
    }
}

/** An older entry: score, date over the first line of what you said, ›. Tap to open; long-press to share. */
@Composable
private fun EntryRow(t: Title, w: Watch, modifier: Modifier = Modifier, onStory: () -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val head = Store.settings.headlineOf(w)
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.entryShared(w.id).fillMaxWidth().clip(shape).background(scheme.surfaceContainer)
            .combinedClickable(
                onClickLabel = "Open entry",
                onLongClickLabel = "Share to story",
                onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onStory() },
                onClick = onOpen,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (head != null) {
            ScorePill(Scores.text(head))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(entryDate(t, w), style = rowSub(), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TitlePage.firstLine(w)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
    }
}

/** A plain row of the page's lists (cast, lines): cream text, 13 dp above and below, a hairline above all but the first. */
@Composable
private fun PlainRow(text: String, sub: String? = null, divider: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp), color = MaterialTheme.colorScheme.onSurface)
            if (sub != null) Text(sub, style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** The lines section's last row (0.94.47): "+ Keep a line", muted, in the plain rows' rhythm. */
@Composable
private fun KeepLineRow(divider: Boolean, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Add, null, tint = muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Keep a line", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp), color = muted)
        }
    }
}

/** "Directed by **Duncan Jones**" (shows: "Created by"), each name brighter and tappable. */
@Composable
private fun CreditLine(t: Title, modifier: Modifier = Modifier, onName: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val names = t.credit.split(",").map { it.trim() }.filter { it.isNotBlank() }
    val text = androidx.compose.ui.text.buildAnnotatedString {
        append(if (t.kind == Kind.TV) "Created by " else "Directed by ")
        names.forEachIndexed { i, n ->
            if (i > 0) append(if (i == names.lastIndex) " and " else ", ")
            withLink(
                androidx.compose.ui.text.LinkAnnotation.Clickable(
                    "person:$i",
                    androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.Medium)),
                ) { onName(n) },
            ) { append(n) }
        }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = modifier)
}

/** The page's last word: an outlined pill that searches Google for the title. */
@Composable
private fun SearchOnGoogle(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text("Search on Google", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
    }
}

/**
 * One entry on its own page (0.94.35, redesigned to speak the title page's language): no card inside a page and no
 * serif bar. A small centred stage (the poster, the name in the serif, the day as the title page's date line), the
 * scores in the ratings strip's shape, Edit and Share as two round buttons, then the title page's sections: what you
 * said in DM Sans (as on the entry card), the memos, and how you watched as plain hairline rows. Delete lives in ⋮.
 */
@Composable
fun EntryPage(watchId: String) {
    val nav = LocalNav.current
    val w = Store.watch(watchId)
    val t = w?.let { Store.title(it.titleId) }
    if (w == null || t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    var delete by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var nameBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val bar = with(density) { (statusTop + TitleBarHeight).toPx() }
    val fade = with(density) { 48.dp.toPx() }
    val name = if (scroll.value == 0) 0f else ((bar - nameBottom) / fade + 1f).coerceIn(0f, 1f)

    val st = Store.settings
    val memorableId = "memorable"
    val head = st.headline?.let { a -> w.scores[a.id]?.let { a.label to it } }
    val memorable = w.scores[memorableId]?.takeIf { st.headline?.id != memorableId }
        ?.let { (st.axes.firstOrNull { it.id == memorableId }?.label ?: "Memorable") to it }
    val days = if (w.dated) java.time.temporal.ChronoUnit.DAYS.between(w.date, java.time.LocalDate.now()) else -1
    val nudge = !w.watching && memorableId !in w.scores && days in 2..60
    val how = listOfNotNull(
        HowWatched.place(w)?.let { "Setup" to it.label },
        HowWatched.attention(w)?.let { "Attention" to it.label },
        HowWatched.company(w)?.let { "With" to it.label },
        w.energy.takeIf { it.isNotBlank() }?.let { "Going in" to Opts.label(it) },
        w.wanted.trim().takeIf { it.isNotBlank() && it !in Watching.WANTED }?.let { "Wanted" to it },
    )
    val said = w.why.isNotBlank() || w.thoughts.isNotBlank() || w.memos.isNotEmpty()

    // The page is the entry card grown to fill the screen (0.94.40): opaque, so it reads as one surface while it grows.
    Box(Modifier.entryShared(w.id).fillMaxSize().background(scheme.surface)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            // The stage, smaller than the title page's: this page is about one evening, not the film.
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(statusTop + TitleBarHeight + 12.dp))
                val shape = RoundedCornerShape(12.dp)
                Poster(
                    t, 96.dp, corner = 12.dp,
                    modifier = Modifier
                        .shadow(22.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .border(1.dp, Color.White.copy(alpha = 0.06f), shape)
                        .clip(shape),
                )
                Spacer(Modifier.height(22.dp))
                Text(
                    t.name,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = QuoteFont,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.padding(horizontal = 24.dp).onGloballyPositioned { nameBottom = it.positionInWindow().y + it.size.height },
                )
                Spacer(Modifier.height(12.dp))
                DateLine(entryParts(t, w))
            }

            // The scores in the ratings strip's shape: the coral pill over its label, hairlines around and between.
            val scores = listOfNotNull(head, memorable)
            if (scores.isNotEmpty()) ScoreStrip(scores, Modifier.padding(top = 26.dp))

            // Edit and Share, side by side; a show in progress gets Finished it above them.
            Column(
                Modifier.padding(horizontal = 20.dp).padding(top = if (scores.isEmpty()) 28.dp else 24.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (w.watching) {
                    Button(onClick = { nav.open(Route.Log(t.id, w.id, finish = true)) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Finished it", maxLines = 1)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { nav.open(Route.Log(t.id, w.id)) }, shape = CircleShape, modifier = Modifier.weight(1f).height(50.dp)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Edit", maxLines = 1)
                    }
                    FilledTonalButton(onClick = { nav.storyFor = w.id }, shape = CircleShape, modifier = Modifier.weight(1f).height(50.dp)) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Story", maxLines = 1)
                    }
                }
                // Memorable is asked a few days after: a quiet line, not a button.
                if (nudge) {
                    Text(
                        "How memorable was it?  ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).clip(CircleShape)
                            .clickable { nav.open(Route.Log(t.id, w.id)) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            // What you said: the verdict as on the entry card (17.5 sp Medium), Thoughts as reading text, the memos.
            if (w.why.isNotBlank()) {
                SpacedCaps("Why this score", Modifier.padding(top = 34.dp))
                Box(Modifier.padding(horizontal = 24.dp)) {
                    ExpandableText(
                        w.why, lines = 8,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.5.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface),
                    )
                }
            }
            if (w.thoughts.isNotBlank()) {
                SpacedCaps("Thoughts", Modifier.padding(top = 34.dp))
                Box(Modifier.padding(horizontal = 24.dp)) {
                    ExpandableText(
                        w.thoughts, lines = 14,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.sp, color = scheme.onSurface),
                    )
                }
            }
            if (w.memos.isNotEmpty()) {
                SpacedCaps(if (w.memos.size == 1) "Voice memo" else "Voice memos · ${w.memos.size}", Modifier.padding(top = 34.dp))
                Box(Modifier.padding(horizontal = 20.dp)) { MemoStack(w.memos, w.thoughts) }
            }

            // How you watched, as the title page's plain rows: label muted on the left, the choice in cream.
            if (how.isNotEmpty()) {
                SpacedCaps("How you watched", Modifier.padding(top = 34.dp))
                how.forEachIndexed { i, (label, value) -> FactRow(label, value, divider = i > 0) }
            }
            // Older entries' free-text state of mind (read-only since 0.93.16), and the story line.
            if (w.mood.isNotBlank()) {
                SpacedCaps("State of mind", Modifier.padding(top = 34.dp))
                Text(w.mood.trim(), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp), color = scheme.onSurface, modifier = Modifier.padding(horizontal = 24.dp))
            }
            if (w.line.isNotBlank()) {
                SpacedCaps("On your story", Modifier.padding(top = 34.dp))
                Text("“" + w.line.trim() + "”", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp), color = scheme.onSurface, modifier = Modifier.padding(horizontal = 24.dp))
            }
            if (!said && head == null && how.isEmpty() && w.line.isBlank() && w.mood.isBlank()) {
                Text(
                    "Nothing kept from this watch yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 30.dp),
                )
            }
            Spacer(Modifier.height(40.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }

        // The title page's top bar: back and ⋮ stay put, the page fills in behind them, the name settles in.
        val surface = scheme.surface
        val scrolled = scroll.value > 0
        Column(
            Modifier.fillMaxWidth()
                .drawBehind {
                    val band = if (scrolled) 0.85f else 0f
                    drawRect(Brush.verticalGradient(0f to surface.copy(alpha = maxOf(band, name)), 1f to surface.copy(alpha = name)))
                }
                .statusBarsPadding(),
        ) {
            EntryBar(t, name, onEdit = { nav.open(Route.Log(t.id, w.id)) }, onStory = { nav.storyFor = w.id }, onDelete = { delete = true })
        }
    }
    if (delete) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("Delete this watch?") },
            text = { Text("Your thoughts from " + (if (w.dated) Fmt.longDay(w.date) else "this watch") + (if (w.memos.isNotEmpty()) " and its voice memos go" else " go") + " to the bin. You can restore them from Settings → Bin for ${Bin.DAYS} days.") },
            confirmButton = { TextButton(onClick = {
                delete = false
                // Into the bin (0.94.39), not gone for good.
                Store.binWatches(listOf(w.id))
                nav.back()
                nav.undo("Moved to the bin") { Store.restoreWatch(w.id) }
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel") } },
        )
    }
}

/** The entry's date line: "Tue 15 Dec 2026 · Rewatch", a show's part with its episodes. */
private fun entryParts(t: Title, w: Watch): List<String> = listOfNotNull(
    watchWhen(w),
    Shows.partWithEpisodes(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() },
    "Rewatch".takeIf { Store.isRewatch(w) },
)

/** The ratings strip's shape for your own scores: one equal column each, the tonal coral pill over its label. */
@Composable
private fun ScoreStrip(scores: List<Pair<String, Int>>, modifier: Modifier = Modifier) {
    val hair = Color.White.copy(alpha = 0.07f)
    Row(
        modifier.padding(horizontal = 20.dp).fillMaxWidth()
            .drawBehind {
                drawRect(hair, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
                drawRect(hair, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
            }
            .height(IntrinsicSize.Min),
    ) {
        scores.forEachIndexed { i, (label, value) ->
            if (i > 0) Box(Modifier.padding(vertical = 16.dp).width(1.dp).fillMaxHeight().background(hair))
            Column(Modifier.weight(1f).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ScorePill(Scores.text(value), large = true)
                Spacer(Modifier.height(6.dp))
                Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** A row of facts, as the cast rows: the label muted on the left, the value in cream on the right, hairlines between. */
@Composable
private fun FactRow(label: String, value: String, divider: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
        }
    }
}

/** The title page's bar for an entry: back; the film's name fading in; ⋮ with Edit, Share to story and Delete. */
@Composable
private fun EntryBar(t: Title, name: Float, onEdit: () -> Unit, onStory: () -> Unit, onDelete: () -> Unit) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    val colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface)
    Row(Modifier.fillMaxWidth().height(TitleBarHeight).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(onClick = { nav.back() }, colors = colors) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(
            t.name,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).graphicsLayer { alpha = name },
        )
        Box {
            FilledIconButton(onClick = { menu = true }, colors = colors) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text("Share to story") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; onStory() })
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

/** The top bar's height under the status bar: back and ⋮ (40 dp buttons with 4 dp around). */
internal val TitleBarHeight = 56.dp

/** Back; then the watchlist bookmark and the ⋮ menu (share, refresh, pin, link, remove; 0.94.25 dropped Trailer, Wikipedia and Add a line). */
@Composable
private fun TitleBar(t: Title, onDelete: () -> Unit, onLink: () -> Unit, name: Float = 0f) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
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
        // On your watchlist or not (0.94: the bookmark lives up here), with Undo: the icon is the only sign it happened.
        FilledIconButton(
            onClick = {
                if (t.onWatchlist) removeFromWatchlist(nav, t) else {
                    Store.setWatchlist(t.id, true)
                    nav.undo("Added to your watchlist") { Store.restoreWatchlist(t) }
                }
            },
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = surface.copy(alpha = 0.7f), contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Icon(if (t.onWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (t.onWatchlist) "Remove from watchlist" else "Add to watchlist")
        }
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
 * Notes an older entry holds that nothing asks for since 0.93.16: its free-text state of mind, and a "wanted" typed by
 * hand (not one of the old chips). Shown read-only, so personal notes aren't lost; null when there are none.
 */
internal fun oldNotes(w: Watch): String? = listOfNotNull(
    w.energy.takeIf { it.isNotBlank() }?.let { "Going in " + Opts.label(it).lowercase() },
    w.mood.trim().ifBlank { null },
    w.wanted.trim().takeIf { it.isNotBlank() && it !in Watching.WANTED }?.let { "Wanted $it" },
).joinToString(" · ").ifBlank { null }

private val CARD_DAY = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.getDefault())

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
