@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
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
import androidx.compose.material.icons.rounded.Mic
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withStyle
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
 * A film or show's page (0.94, the owner's design: "the poster is on stage"). One order for every title, watched or not.
 * First the film: a large poster with its glow, the name in the serif, one line of facts. Then what you'd do next, then
 * yours: your watches as Diary rows (each opening its own page) and the lines you kept. What the world says comes last,
 * further down: the critics, then genre, director and cast, and a Google search. Nothing about the story, and nothing
 * shown that isn't known: a missing piece hides its row.
 */
@Composable
fun TitleScreen(id: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val t = Store.title(id)
    if (t == null) {
        BackWhenGone()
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

    // Every title page opens at its top (0.94.7, the owner: don't remember where you were on it).
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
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
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            item(key = "hero") { StageHero(t, top = statusTop + TitleBarHeight + 12.dp) { nameBottom = it } }

            item(key = "act") { PrimaryAction(t, watches, Modifier.padding(top = 26.dp)) }

            // Your watches, as Diary rows (1.1.0): what you said lives on the entry's own page. Three, then "Show all n" in place.
            if (watches.isNotEmpty()) {
                item(key = "entries") { SectionName("Your watches", Modifier.padding(top = 36.dp), bottom = 2.dp) }
                val shown = if (allEntries) watches else watches.take(3)
                shown.forEachIndexed { i, w ->
                    item(key = "w:" + w.id) {
                        EntryRow(t, w, up = i > 0, down = i < shown.lastIndex, onStory = { nav.open(Route.Story(w.id)) }) { nav.open(Route.Entry(w.id)) }
                    }
                }
                if (watches.size > 3 && !allEntries) item(key = "all") { ShowAllRow(watches.size) { allEntries = true } }
            }

            // Lines you kept from it (0.38), then "Keep a line" (0.94.47). With none yet there's no heading over nothing.
            if (t.lines.isNotEmpty() || watches.isNotEmpty()) {
                if (t.lines.isNotEmpty()) item(key = "lines") {
                    SectionName(if (t.lines.size == 1) "A line you kept" else "Lines", Modifier.padding(top = 30.dp), bottom = 0.dp)
                }
                val lines = t.lines.asReversed()
                lines.forEachIndexed { i, l ->
                    item(key = "line:" + l.id) {
                        Column(Modifier.fillMaxWidth().clickable { nav.open(Route.FilmLines(t.id)) }.padding(horizontal = 24.dp, vertical = 12.dp)) { KeptWords(l, 20) }
                    }
                }
                item(key = "line:add") { KeepLineRow(divider = false) { nav.open(Route.KeepLine(t.id)) } }
            }

            // What the world says, once you've scrolled past what's yours.
            val critics = TitlePage.ratings(t, Imdb.rating(t.imdb))
            if (critics.isNotEmpty()) item(key = "critics") {
                SectionName("Ratings", Modifier.padding(top = 38.dp), bottom = 6.dp)
                CriticsRow(critics) { openUrl(ctx, TitlePage.google(listOfNotNull(t.name, t.year?.toString(), it).joinToString(" "))) }
            }
            item(key = "about") { AboutRows(t, Modifier.padding(top = 38.dp)) { openUrl(ctx, TitlePage.google(it)) } }

            item(key = "google") {
                SearchOnGoogle(Modifier.padding(horizontal = 16.dp).padding(top = 18.dp, bottom = 56.dp)) { openUrl(ctx, TitlePage.google(TitlePage.searchQuery(t))) }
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

    /** The one line under the name: a film's date and runtime, a show's run and seasons. All numbers, so it's mono. */
    fun under(t: Title): String = (if (t.kind == Kind.TV) listOfNotNull(run(t), seasons(t)) else dateLine(t)).joinToString(" · ")

    /** The film itself, as names and answers: genre, a show's episode length, who made it, who's in it. */
    fun about(t: Title): List<Pair<String, List<String>>> = listOf(
        "Genre" to Genres.of(t).take(3),
        "Episodes" to listOfNotNull(Fmt.runtime(t.runtime)?.takeIf { t.kind == Kind.TV }?.let { "$it each" }),
        (if (t.kind == Kind.TV) "Created by" else "Directed by") to t.credit.split(",").map { it.trim() }.filter { it.isNotBlank() },
        "Starring" to t.cast.take(3),
    ).filter { it.second.isNotEmpty() }

    /** "Source Code 2011", "Dark 2017 TV series": the page's own search. */
    fun searchQuery(t: Title): String = listOfNotNull(t.name, t.year?.toString(), "TV series".takeIf { t.kind == Kind.TV }).joinToString(" ")

    fun google(q: String): String = "https://www.google.com/search?q=" + Uri.encode(q)

    /** The first line of what you said about a watch, for a slim row: why this score, else Thoughts, else a transcript. */
    fun firstLine(w: Watch): String? =
        (w.why.ifBlank { null } ?: w.thoughts.ifBlank { null } ?: w.memos.firstNotNullOfOrNull { it.transcript.ifBlank { null } })
            ?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotBlank() }
}

/** A section's name: plain and small, 24 dp in, as every list group's in the app. */
@Composable
private fun SectionName(text: String, modifier: Modifier = Modifier, bottom: androidx.compose.ui.unit.Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 24.dp, end = 24.dp, bottom = bottom).semantics { heading() },
    )
}

/** The line under the name (0.94.1): quieter than before, still clearly readable; its dot quieter still. */
private val Caption = Color(0xFF8F8A83)
private val Dot = Color(0xFF6A665F)

/**
 * The poster on stage: centred and large, with its colour as a soft wash behind it that's gone by the button; then the
 * name (balanced lines, never cut short) and one line of facts. [onName] gets where the name ends, in the window.
 */
@Composable
private fun StageHero(t: Title, top: androidx.compose.ui.unit.Dp, onName: (Float) -> Unit) {
    var viewer by remember { mutableStateOf(false) }
    if (viewer) PosterViewer(t) { viewer = false }
    val glow = rememberGlow(t)
    val shown by animateFloatAsState(if (glow.isEmpty()) 0f else 1f, androidx.compose.animation.core.tween(450), label = "glow")
    val posterW = 212.dp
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
        Poster(
            t, posterW, corner = 14.dp,
            edge = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
            modifier = Modifier
                .shadow(28.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .clickable(onClickLabel = "View poster") { viewer = true },
        )
        Spacer(Modifier.height(28.dp))
        // The film's name in the serif (DESIGN.md: serif means "this is the film"): balanced lines, never cut short.
        Text(
            t.name,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontFamily = QuoteFont,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                textAlign = TextAlign.Center,
            ),
            modifier = Modifier.padding(horizontal = 24.dp).onGloballyPositioned { onName(it.positionInWindow().y + it.size.height) },
        )
        val under = TitlePage.under(t)
        if (under.isNotEmpty()) Text(
            under,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont, fontSize = 14.sp, lineHeight = 22.sp, letterSpacing = (-0.3).sp, textAlign = TextAlign.Center),
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 10.dp),
        )
    }
}

/**
 * `23 May 1980 · 2h 24m` (0.94.1's quiet style): a small round dot between the parts, nothing either side. If it won't
 * fit on one line (a show's "… · 1h 28m episodes"), the last part moves to a second centred line: never shrunk or cut.
 */
@Composable
internal fun DateLine(parts: List<String>) {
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

/**
 * What you'd do next. A film: Log it, or Log again. A show: the next episode (or Start) beside Log it, with how
 * far you are over them; that line opens the progress page. Once it's finished, Log again alone. Logging again is
 * the quieter button: on a film you've seen, what you said is the point. Under it, how long it has waited.
 */
@Composable
private fun PrimaryAction(t: Title, watches: List<Watch>, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val on = if (t.kind == Kind.TV) watches.firstOrNull { Shows.onShelf(it) } else null
    val starting = t.kind == Kind.TV && on == null && watches.none { !it.watching }
    if (on != null) LaunchedEffect(t.id) { Shows.ensureEpisodes(t) }
    Column(modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (on != null) {
            val p = Shows.progress(on)
            Progress(p, Shows.episodesIn(t, p.season)) { nav.open(Route.Progress(on.id)) }
            Spacer(Modifier.height(12.dp))
        }
        if (on != null || starting) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val done = on != null && Shows.done(t, Shows.progress(on))
            val next = on?.let { Shows.bump(t, Shows.progress(it)) }
            val log = { nav.open(if (on != null) Route.Log(t.id, on.id, finish = true) else Route.Log(t.id)) }
            Button(
                onClick = { if (on == null) Shows.start(t) else if (done) log() else Shows.plusOne(t, on) },
                shape = CircleShape, contentPadding = ButtonPad, modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(if (on == null) Icons.Rounded.PlayArrow else if (done) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (on == null) "Start" else if (done) "Finished it" else if (next!!.season != Shows.progress(on).season) next.short else "Episode ${next.episode}",
                    maxLines = 1, softWrap = false,
                )
            }
            if (!done) FilledTonalButton(onClick = log, shape = CircleShape, contentPadding = ButtonPad, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Log it", maxLines = 1)
            }
        } else if (watches.isEmpty()) Button(onClick = { nav.open(Route.Log(t.id)) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Log it", maxLines = 1)
        } else FilledTonalButton(onClick = { nav.open(Route.Log(t.id)) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Log again", maxLines = 1)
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

private val ButtonPad = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)

/** "S2 · E6 ——— of 12": where you are in the season, drawn when its length is known. Tap it to set it by hand, or to stop. */
@Composable
private fun Progress(p: Shows.Progress, count: Int?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont, fontSize = 13.sp, letterSpacing = (-0.3).sp)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Change where you are", onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.label, style = mono, color = scheme.onSurface, maxLines = 1)
        if (count != null) {
            val at = ((p.episode ?: 0) / count.toFloat()).coerceIn(0f, 1f)
            val track = scheme.onSurface.copy(alpha = 0.14f)
            val fill = scheme.onSurface.copy(alpha = 0.85f)
            Box(Modifier.padding(horizontal = 12.dp).weight(1f).height(3.dp).drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = r)
                drawRoundRect(fill, size = androidx.compose.ui.geometry.Size(size.width * at, size.height), cornerRadius = r)
            })
            Text("of $count", style = mono, color = scheme.onSurfaceVariant, maxLines = 1)
        } else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp).size(18.dp))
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

/** One of your watches, as the Diary's row: its day, which watch it was, what you said, your score. Long-press to share. */
@Composable
private fun EntryRow(t: Title, w: Watch, up: Boolean, down: Boolean, onStory: () -> Unit, onOpen: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    ListRowContent(
        t, w, fullRail(w, up, down), RoundedCornerShape(16.dp), best = false, onOpen, Modifier.padding(horizontal = 16.dp),
        onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onStory() },
        color = Color.Transparent, own = true,
    )
}

/** "Show all 5" under a cut list, in line with the rows' names. */
@Composable
internal fun ShowAllRow(n: Int, modifier: Modifier = Modifier.padding(start = 56.dp), onClick: () -> Unit) = Text(
    "Show all $n", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
)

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

/** A line you kept, on its film's page and its entry: the words in the serif's italic, then who said it and your note. */
@Composable
private fun KeptWords(l: Line, size: Int) {
    val scheme = MaterialTheme.colorScheme
    Text(
        "\u201C" + l.text.trim() + "\u201D", color = scheme.onSurface,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = size.sp, lineHeight = (size * 1.35f).sp, letterSpacing = 0.sp),
    )
    val sub = listOf(l.who, l.note).filter { it.isNotBlank() }.joinToString(" · ")
    if (sub.isNotEmpty()) Text(sub, style = rowSub(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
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

/** Up to three critics side by side, each figure over its source. One opens a search for its page. */
@Composable
private fun CriticsRow(critics: List<Triple<String, String, String>>, onCritic: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        critics.forEach { (label, value, source) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Search for it") { onCritic(source) }.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFont, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.8).sp), color = scheme.onSurface, maxLines = 1)
                Text(label, style = rowSub(), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat(3 - critics.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** The film itself: a quiet word, then the answer. People open a search. */
@Composable
private fun AboutRows(t: Title, modifier: Modifier, onName: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp, letterSpacing = 0.sp)
    val width = with(LocalDensity.current) { 104.sp.toDp() }
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TitlePage.about(t).forEach { (label, names) ->
            Row {
                Text(label, style = style, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(width).alignByBaseline())
                val people = label != "Genre" && label != "Episodes"
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        names.forEachIndexed { i, n ->
                            if (i > 0) append(", ")
                            if (people) withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("$label:$i", androidx.compose.ui.text.TextLinkStyles()) { onName(n) }) { append(n.replace(' ', '\u00A0')) } else append(n)
                        }
                    },
                    style = style, color = scheme.onSurface, modifier = Modifier.weight(1f).alignByBaseline(),
                )
            }
        }
    }
}

/** The page's last word: a quiet row that searches Google for the title. */
@Composable
private fun SearchOnGoogle(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text("Search on Google", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
    }
}

/**
 * One entry on its own page, a page in a diary (1.1.0, the second of three simpler mockups, with the first's poster): the
 * day is its title, then the film with its poster and your score, your words, your voice. Nothing is drawn round any of it.
 * All the rest, your state of mind, how you watched, Memorable and your other watches, is a few quiet lines at the end.
 * Edit and Share are icons in the bar. The film's own page is behind its row.
 */
@Composable
fun EntryPage(watchId: String) {
    val nav = LocalNav.current
    val w = Store.watch(watchId)
    val t = w?.let { Store.title(it.titleId) }
    if (w == null || t == null) {
        BackWhenGone()
        return
    }
    // The Diary opens entries (1.1.0), so this is also the title you opened last, for Keep a line.
    val ctx = LocalContext.current
    LaunchedEffect(t.id) { LinePrefs.opened(ctx, t.id) }
    val film = { nav.toOrBack(Route.TitlePage(t.id)) }
    val others = Store.watchesOf(t.id).filter { it.id != w.id }.sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })
    var allOthers by remember(watchId) { mutableStateOf(false) }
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
    val head = st.headline?.let { w.scores[it.id] }
    val memorable = w.scores[memorableId]?.takeIf { st.headline?.id != memorableId }
    val days = if (w.dated) java.time.temporal.ChronoUnit.DAYS.between(w.date, java.time.LocalDate.now()) else -1
    val nudge = !w.watching && memorableId !in w.scores && days in 2..60
    val quiet = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp, lineHeight = 22.sp)

    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.height(statusTop + TitleBarHeight + 14.dp))
            // A date, so it's in the monospace like every other date, and smaller than a serif title would be. The weekday is
            // the page's one accent (the owner's pick): every entry has a day, so it's never missing.
            val day = EntryWords.day(w) ?: watchWhen(w)
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = Accent.fill)) { append(day.substringBefore('\n')) }
                    if ('\n' in day) append("\n" + day.substringAfter('\n'))
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFont, fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.8).sp),
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
            )

            // The film, and the way to its page.
            Row(
                Modifier.padding(top = 14.dp).padding(horizontal = 16.dp).fillMaxWidth().onGloballyPositioned { nameBottom = it.positionInWindow().y + it.size.height }
                    .clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = if (t.kind == Kind.TV) "See the show" else "See the film", onClick = film).padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Poster(t, 40.dp, corner = 4.dp, showName = false)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name + if (Store.isRewatch(w)) " ↺" else "", style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.5.sp, lineHeight = 22.sp, letterSpacing = 0.sp), color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (t.kind == Kind.TV) Icons.Outlined.Tv else Icons.Outlined.Movie, t.kind.label, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Text(
                            listOfNotNull(t.year?.toString(), Shows.partWithEpisodes(w, t).takeIf { t.kind == Kind.TV && it.isNotBlank() }).joinToString(" · "),
                            style = rowSub().copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp),
                        )
                    }
                }
                if (head != null) ScorePill(Scores.text(head), Modifier.padding(start = 12.dp), quiet = true, plain = true)
            }

            if (w.watching) {
                Button(onClick = { nav.open(Route.Log(t.id, w.id, finish = true)) }, shape = CircleShape, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 22.dp).fillMaxWidth().height(54.dp)) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Finished it", maxLines = 1)
                }
            }

            // What you said, in the body font (1.1.0, the owner: "so much serif"): why the score first,
            // a touch bolder, then your thoughts. Then your voice. Both are cut short, so the page fits about one screen.
            val large = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp, letterSpacing = 0.sp, color = scheme.onSurface)
            val small = large.copy(fontSize = 16.sp, lineHeight = 25.sp, color = scheme.onSurface.copy(alpha = 0.87f))
            if (w.why.isNotBlank()) Box(Modifier.padding(horizontal = 24.dp).padding(top = 26.dp)) { ExpandableText(w.why, lines = 3, style = large.copy(fontWeight = FontWeight.Medium)) }
            if (w.thoughts.isNotBlank()) {
                Box(Modifier.padding(horizontal = 24.dp).padding(top = if (w.why.isBlank()) 26.dp else 18.dp)) { ExpandableText(w.thoughts, lines = 5, style = if (w.why.isBlank()) large else small) }
            }
            if (w.memos.isNotEmpty()) Box(Modifier.padding(horizontal = if (w.memos.size > 3) 20.dp else 24.dp).padding(top = 26.dp)) {
                // A few show their waveforms; more fold into one row that opens to each of them.
                if (w.memos.size in 2..3) MemoPlayers(w.memos, w.thoughts) else MemoStack(w.memos, w.thoughts)
            }
            if (w.why.isBlank() && w.thoughts.isBlank() && w.memos.isEmpty() && !w.watching) {
                Text("What do you remember of it?", style = large, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 26.dp))
                Row(Modifier.padding(horizontal = 14.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WordAction("Talk", Icons.Rounded.Mic, scheme.onSurface) { nav.open(Route.Log(t.id, w.id, start = LogStart.TALK)) }
                    WordAction("Write", Icons.Rounded.Edit, scheme.onSurface) { nav.open(Route.Log(t.id, w.id, start = LogStart.WRITE)) }
                }
            }

            // The lines you kept that day, beside what you said yourself.
            KeepLine.of(w, t).forEach { l ->
                Column(Modifier.padding(top = 20.dp).padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Edit this line") { nav.open(Route.KeepLine(t.id, lineId = l.id)) }.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    KeptWords(l, 21)
                }
            }

            // The rest, quietly: how you were and how you watched, an old entry's story line, then the scores beside this one.
            val mood = w.mood.isNotBlank()
            if (mood) Box(Modifier.padding(horizontal = 24.dp).padding(top = 28.dp)) { ExpandableText(w.mood, lines = 2, style = quiet.copy(color = scheme.onSurfaceVariant)) }
            EntryWords.how(w)?.let { Text(it, style = quiet, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp).padding(top = if (mood) 10.dp else 28.dp)) }
            if (w.line.isNotBlank()) Text("“" + w.line.trim() + "”", style = quiet, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 10.dp))
            if (memorable != null || nudge || others.isNotEmpty() || !w.watching) FlowRow(Modifier.padding(horizontal = 14.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Memorable is its own question, days later: never beside Overall as if it were a rescore.
                if (memorable != null) QuietScore("Memorable", memorable, quiet, null)
                else if (nudge) QuietScore("How memorable was it?", null, quiet) { nav.open(Route.Log(t.id, w.id)) }
                val labels = EntryWords.others(t, others) { Store.isRewatch(it) }
                (if (allOthers || others.size <= 4) others else others.take(3)).forEachIndexed { i, o ->
                    QuietScore(labels[i], Store.settings.headlineOf(o), quiet) { nav.toOrBack(Route.Entry(o.id)) }
                }
                if (others.size > 4 && !allOthers) QuietScore("All ${others.size}", null, quiet) { allOthers = true }
                QuietScore("Keep a line", null, quiet) { nav.open(Route.KeepLine(t.id, watchId = w.id)) }
            }
            Spacer(Modifier.height(40.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }

        // The title page's top bar: its buttons stay put, the page fills in behind them, the film's name settles in.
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
            EntryBar(t, name, onEdit = { nav.open(Route.Log(t.id, w.id)) }, onStory = { nav.open(Route.Story(w.id)) }, onDelete = { delete = true })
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

/** "Memorable 10", "First watch 8.9 ›": a word and its score in one quiet line, an arrow when it leads somewhere. */
@Composable
private fun QuietScore(label: String, score: Int?, style: androidx.compose.ui.text.TextStyle, onClick: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(label)
            if (score != null) withStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurface, fontFamily = MonoFont)) { append(" " + Scores.text(score)) }
            if (onClick != null) append("  ›")
        },
        style = style, color = scheme.onSurfaceVariant, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 10.dp, vertical = 11.dp),
    )
}

/** An action as a mark and a word, no button round it. */
@Composable
private fun WordAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit) {
    Row(Modifier.height(48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 7.dp))
    }
}

/** What an entry's page says in words. */
internal object EntryWords {
    /** The page's title for a finished watch on a known day: the weekday over the date, with the year once it's past. */
    fun day(w: Watch, today: java.time.LocalDate = java.time.LocalDate.now()): String? {
        if (w.watching) return null
        if (!w.dated) return Fmt.watched(w)
        val pattern = if (w.date.year == today.year) "EEEE\nd MMMM" else "EEEE\nd MMMM yyyy"
        return java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()).format(w.date)
    }

    /** What to call each of the title's other watches: which one it was, or their days when that wouldn't tell them apart. */
    fun others(t: Title, ws: List<Watch>, rewatch: (Watch) -> Boolean): List<String> {
        val names = ws.map { watchName(t, it, rewatch(it)) }
        return if (names.distinct().size == names.size) names else ws.map { heroDate(it) ?: Fmt.watched(it, long = false) }
    }

    /** How you watched, in one line: "On the TV or laptop, locked in, alone". Null when nothing is known. */
    fun how(w: Watch): String? = listOfNotNull(
        when (HowWatched.place(w)) {
            WatchPlace.CINEMA -> "at the cinema"
            WatchPlace.HOME_THEATRE -> "in a home theatre"
            WatchPlace.TV_LAPTOP -> "on the TV or laptop"
            WatchPlace.PHONE -> "on the phone"
            null -> null
        },
        when (HowWatched.attention(w)) {
            WatchAttention.LOCKED_IN -> "locked in"
            WatchAttention.MOSTLY -> "mostly paying attention"
            WatchAttention.HALF -> "half-watching"
            null -> null
        },
        HowWatched.company(w)?.phrase?.lowercase(),
        w.energy.takeIf { it.isNotBlank() }?.let { "going in " + Opts.label(it).lowercase() },
        w.wanted.trim().takeIf { it.isNotBlank() && it !in Watching.WANTED }?.let { "wanted $it" },
    ).joinToString(", ").ifBlank { null }?.replaceFirstChar { it.uppercase() }
}

/** The title page's bar for an entry: back; the film's name fading in; Edit, Share to story, and ⋮ with Delete. */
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
        FilledIconButton(onClick = onEdit, colors = colors) { Icon(Icons.Rounded.Edit, "Edit") }
        FilledIconButton(onClick = onStory, colors = colors) { Icon(Icons.Rounded.Share, "Share to story") }
        Box {
            FilledIconButton(onClick = { menu = true }, colors = colors) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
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
                    onClick = { menu = false; nav.open(Route.Invite(t.id)) },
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
    val full = androidx.compose.material3.LocalTextStyle.current.merge(style)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints {
        // Known before the first frame: added after it, More slid everything under it down as the page opened.
        val width = constraints.maxWidth
        val cut = remember(text, full, width, lines) { measurer.measure(text, full, maxLines = lines, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width)).hasVisualOverflow }
        val toggle = Modifier.clickable(interactionSource = null, indication = null, enabled = cut) { open = !open }
        Column(Modifier.animateContentSize()) {
            Text(text, style = style, maxLines = if (open) Int.MAX_VALUE else lines, overflow = TextOverflow.Ellipsis, modifier = toggle)
            if (cut) {
                Text(
                    if (open) "Less" else "More",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = toggle.padding(top = 6.dp, end = 24.dp, bottom = 6.dp),
                )
            }
        }
    }
}
