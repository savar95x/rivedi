package dev.savar.rivedi

import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * A Rewind card grows into its page (0.95.2, the owner: "smoother transitions… expanding, good transitions everywhere
 * that you can"). The card and the page (or, for You and the crowd, the page's head card) carry "rewind:<id>"; the
 * bounds morph on the shared spring while the card's content fades out and the page's fades in, the same specs as an
 * entry card growing into its page ([entryShared]). Pages cross-fade in place meanwhile (MainActivity).
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.rewindShared(id: String, corner: androidx.compose.ui.unit.Dp = 28.dp, isPage: Boolean = false): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    // Fade animations v1 (FadeV1): the page is drawn inside the growing card at its full size, top first, and both
    // stay solid but for a 90 ms hand-over, so the page rises out of the card instead of fading in over it.
    if (FadeV1.reveals(id)) return with(shared) {
        this@rewindShared.sharedBounds(
            rememberSharedContentState("rewind:$id"),
            page,
            enter = if (isPage) FadeV1.pageEnter() else FadeV1.cardEnter(),
            exit = if (isPage) FadeV1.pageExit() else FadeV1.cardExit(),
            boundsTransform = { initial, target -> FadeV1.bounds(initial, target) },
            resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode.scaleToBounds(
                androidx.compose.ui.layout.ContentScale.None,
                androidx.compose.ui.Alignment.TopCenter,
            ),
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(corner)),
            zIndexInOverlay = FadeV1.REVEAL_Z,
        )
    }
    return with(shared) {
        this@rewindShared.sharedBounds(
            rememberSharedContentState("rewind:$id"),
            page,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 60)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(corner)),
        )
    }
}

/**
 * The crowd graph itself moves between the card and its page (0.95.2, the owner: "why can't we just transition into
 * the next graph? That's literally the same graph"): it's drawn the same size in both, so it slides into place whole.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.graphShared(part: String = "graph"): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) { this@graphShared.sharedElement(rememberSharedContentState("rewind:crowd:$part"), page) }
}

/** A detail page worked out off the main thread for [span]; `first` is false while it's still working. */
@Composable
internal fun rememberDetail(id: String, span: Span): Pair<Boolean, RewindDetails.Detail?> {
    // Kept like Rewind's own result (0.95.5): coming back to a page, or opening one whose card already worked it out,
    // its rows are there on the first frame, so a poster or card flying back has somewhere to land.
    val key = DetailCache.Key(id, Store.watches, Store.titles, Store.settings, span)
    val state by produceState(DetailCache.get(key), id, span, Store.watches, Store.titles, Store.settings) {
        DetailCache.get(key)?.let { value = it; return@produceState }
        val input = insightInput(span)
        value = (true to withContext(Dispatchers.Default) { RewindDetails.of(input, id) }).also { DetailCache.put(key, it) }
    }
    return state ?: (false to null)
}

private object DetailCache {
    data class Key(val id: String, val watches: Any, val titles: Any, val settings: Any, val span: Span)
    private val values = HashMap<Pair<String, Span>, Pair<Key, Pair<Boolean, RewindDetails.Detail?>>>()
    // Identity, as in RewindCache: the store replaces its lists and maps on every change.
    fun get(k: Key): Pair<Boolean, RewindDetails.Detail?>? = values[k.id to k.span]
        ?.takeIf { (key, _) -> key.watches === k.watches && key.titles === k.titles && key.settings === k.settings }?.second
    fun put(k: Key, v: Pair<Boolean, RewindDetails.Detail?>) { values[k.id to k.span] = k to v }
}

/**
 * A Rewind section opened (0.94.60, the owner's mockup 4): the period line under the serif title, the section's
 * sentence (with the scatter for You and the crowd), then its groups as list groups: titles as poster rows with
 * their score pill, counts as plain rows. Share makes a story card of it, never with review text.
 */
@Composable
fun RewindDetailPage(id: String) {
    val nav = LocalNav.current
    val today = remember { LocalDate.now() }
    val span = InsightPrefs.span
    val (ready, d) = rememberDetail(id, span)
    val open = remember(id, span) { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }
    // Every page but the crowd's grows out of its card; the crowd's head card does instead, its graph moving whole.
    Box(if (id == "crowd") Modifier.fillMaxSize() else Modifier.rewindShared(id, isPage = true).fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
    Page(RewindDetails.title(id), onBack = { nav.back() }, serif = true, actions = {
        if (d != null) IconButton(onClick = { nav.open(Route.DetailCard(id)) }) { Icon(Icons.Rounded.Share, "Share as a story card") }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = rememberKeptListState("rewind:$id"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item("period") {
                QuietSwitch(listOf(today.year.toString(), "All time"), if (span == Span.YEAR) 0 else 1, Modifier.padding(bottom = 12.dp)) { k ->
                    InsightPrefs.span = if (k == 0) Span.YEAR else Span.ALL
                }
            }
            if (d == null) {
                if (ready) item("none") {
                    Text(
                        if (span == Span.YEAR) "Not enough from ${today.year} yet. All time has more." else "Nothing here yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = CONTENT_INSET, top = 8.dp),
                    )
                }
                return@LazyColumn
            }
            val chart = RewindDetails.chart(d)
            if (d.phrase != null || d.points.isNotEmpty() || chart.isNotEmpty()) item("head") { DetailHead(d, chart) }
            d.groups.forEachIndexed { gi, g ->
                item("g$gi:head") { GroupHeading(g.heading, g.aside) }
                // Five rows, then "Show all" (0.94.70): the page reads as a summary first, the full list one tap on.
                val rows = RewindDetails.shown(g, open[gi] == true)
                val more = rows.size < g.rows.size
                val n = rows.size + if (more) 1 else 0
                rows.forEachIndexed { k, r ->
                    item("g$gi:$k") {
                        Box(Modifier.padding(top = if (k == 0) 0.dp else ListGap)) { DetailRow(r, groupShape(k, n), "rd$gi:$k:") }
                    }
                }
                if (more) item("g$gi:more") {
                    Box(Modifier.padding(top = ListGap)) { ShowAll(g.rows.size, groupShape(n - 1, n)) { open[gi] = true } }
                }
            }
        }
    }
}
}

/** The sentence in the serif; one word set apart: coral, or (beside the scatter's coral dot) italic. */
@Composable
private fun DetailHead(d: RewindDetails.Detail, chart: List<Pair<String, Int>>) {
    val scheme = MaterialTheme.colorScheme
    val coral = Accent.text
    val scatter = d.points.size >= 2
    Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainer, modifier = (if (d.id == "crowd") Modifier.rewindShared("crowd") else Modifier).fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 22.dp)) {
            d.phrase?.let { p ->
                val text = remember(p, coral, scatter) {
                    buildAnnotatedString {
                        append(p.before)
                        if (p.word.isNotEmpty()) withStyle(if (scatter) SpanStyle(fontStyle = FontStyle.Italic) else SpanStyle(color = coral)) { append(p.word) }
                        append(p.after)
                    }
                }
                Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont), modifier = if (d.id == "crowd") Modifier.graphShared("phrase") else Modifier)
            }
            if (scatter) {
                Spacer(Modifier.height(20.dp))
                Scatter(d.points, d.hot, interactive = true)
            } else if (chart.isNotEmpty()) {
                if (d.phrase != null) Spacer(Modifier.height(18.dp))
                Bars(chart)
            }
        }
    }
}

/**
 * The page's groups as bars (0.94.70): the name, a bar as long as its count against the biggest, the count. Neutral,
 * the biggest a step brighter: the sentence above already holds the card's coral.
 */
@Composable
private fun Bars(bars: List<Pair<String, Int>>) {
    val scheme = MaterialTheme.colorScheme
    val max = (bars.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val top = bars.maxOfOrNull { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bars.forEach { (label, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.9f))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1.4f).height(10.dp)) {
                    Box(
                        Modifier.fillMaxWidth(n.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(5.dp))
                            .background(scheme.onSurface.copy(alpha = if (n == top) 0.8f else 0.32f)),
                    )
                }
                Text(n.toString(), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(32.dp))
            }
        }
    }
}

/** The last row of a cut group: "Show all 12", opening the rest in place. */
@Composable
private fun ShowAll(n: Int, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 52.dp).padding(start = CONTENT_INSET, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Show all $n", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ExpandMore, null, tint = scheme.onSurfaceVariant)
        }
    }
}

/**
 * Your score up, IMDb's across, one scale for both so the dashed diagonal is "the same"; the hottest take coral.
 * 0.94.75 added guides at 7, 8 and 9 and a wash above the diagonal. 0.94.77 (the owner: "very functional, make it look
 * more aesthetic"; the hot take's name sat on top of other dots): no words inside the plot at all. A soft rounded plot,
 * dotted guides with their numbers outside it, dots ringed in the card's colour so a cluster stays readable, the hot
 * take coral with a faint halo. [interactive] (the page): the film under the chart (the hot take, or the dot you
 * tapped, ringed in cream) with both scores, tap to open it; a one-line key says what above and below the line mean.
 */
@Composable
internal fun Scatter(points: List<RewindDetails.Point>, hot: String?, interactive: Boolean = false) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val dot = scheme.onSurface.copy(alpha = 0.55f)
    val ringColor = scheme.surfaceContainer
    val plotFill = scheme.onSurface.copy(alpha = 0.035f)
    val wash = scheme.onSurface.copy(alpha = 0.03f)
    val guide = scheme.onSurface.copy(alpha = 0.12f)
    val diagonal = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val coral = Accent.fill
    val cream = Brand.Cream
    val measurer = rememberTextMeasurer()
    val tick = TextStyle(fontSize = 11.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.8f))
    val axis = TextStyle(fontSize = 11.sp, letterSpacing = 1.2.sp, color = scheme.onSurfaceVariant)
    val lo = remember(points) { kotlin.math.floor((points.minOf { minOf(it.you, it.imdb) } - 0.3).coerceAtLeast(0.0) * 2) / 2 }
    val hi = remember(points) { kotlin.math.ceil((points.maxOf { maxOf(it.you, it.imdb) } + 0.3).coerceAtMost(10.0) * 2) / 2 }
    // A guide at every whole score inside the range, the same on both axes.
    val guides = remember(lo, hi) { (kotlin.math.ceil(lo).toInt()..kotlin.math.floor(hi).toInt()).map { it.toDouble() }.filter { it > lo && it < hi } }
    var picked by remember(points) { mutableStateOf<String?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val left = with(density) { 22.dp.toPx() }
    val bottom = with(density) { 20.dp.toPx() }
    // The plot's frame inside the canvas: room on the left and below for the guide numbers.
    fun frame(w: Float, h: Float): Pair<(Double) -> Float, (Double) -> Float> {
        val span = (hi - lo).coerceAtLeast(0.5)
        val pw = w - left
        val ph = h - bottom
        return { v: Double -> left + ((v - lo) / span).toFloat() * pw } to { v: Double -> ph - ((v - lo) / span).toFloat() * ph }
    }
    val tap = if (!interactive) Modifier else Modifier.pointerInput(points, lo, hi) {
        detectTapGestures { o ->
            val (x, y) = frame(size.width.toFloat(), size.height.toFloat())
            val near = points.minByOrNull { (Offset(x(it.imdb), y(it.you)) - o).getDistance() }
            picked = near?.takeIf { (Offset(x(it.imdb), y(it.you)) - o).getDistance() <= 28.dp.toPx() }?.titleId
        }
    }
    Column {
        // The axis names and the plot move as one (0.95.7, the owner: the words faded out and back in while the graph
        // moved; "this line does not need to respawn, same for the You and IMDb axes").
        Column(Modifier.graphShared()) {
        Text("YOU", style = axis, modifier = Modifier.padding(start = 22.dp, bottom = 6.dp))
        // A square plot (0.94.82, the owner: "why is the size of the graph not the same in both pages, why is the scale
        // changing, why is the scale not symmetric"): a point on IMDb's axis is as long as one on yours, the diagonal
        // runs at 45 degrees, and the card and the page draw the very same chart at the same size.
        Canvas(
            Modifier.fillMaxWidth().layout { m, c ->
                val w = c.maxWidth
                val h = (w - left + bottom).roundToInt().coerceAtLeast(0)
                val placeable = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }.then(tap),
        ) {
            val (x, y) = frame(size.width, size.height)
            val pw = size.width - left
            val ph = size.height - bottom
            val corner = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx())
            drawRoundRect(plotFill, Offset(left, 0f), androidx.compose.ui.geometry.Size(pw, ph), corner)
            // Above the diagonal, where you rated higher than the crowd, a touch lighter.
            val clip = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(left, 0f, size.width, ph, corner))
            }
            clipPath(clip) {
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(x(lo), y(lo)); lineTo(x(lo), y(hi)); lineTo(x(hi), y(hi)); close()
                }, wash)
                val dots = PathEffect.dashPathEffect(floatArrayOf(2f, 8f))
                guides.forEach { v ->
                    drawLine(guide, Offset(x(v), 0f), Offset(x(v), ph), strokeWidth = 1.5f, pathEffect = dots, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(guide, Offset(left, y(v)), Offset(size.width, y(v)), strokeWidth = 1.5f, pathEffect = dots, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                drawLine(diagonal, Offset(x(lo), y(lo)), Offset(x(hi), y(hi)), strokeWidth = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            }
            guides.forEach { v ->
                val m = measurer.measure(v.toInt().toString(), tick)
                drawText(m, topLeft = Offset(x(v) - m.size.width / 2f, ph + 4.dp.toPx()))
                drawText(m, topLeft = Offset(left - m.size.width - 8.dp.toPx(), y(v) - m.size.height / 2f))
            }
            val r = 4.5.dp.toPx()
            val ring = 1.5.dp.toPx()
            points.filter { it.titleId != hot }.forEach {
                val c = Offset(x(it.imdb), y(it.you))
                drawCircle(ringColor, r + ring, c)
                drawCircle(dot, r, c)
            }
            points.firstOrNull { it.titleId == hot }?.let { p ->
                val c = Offset(x(p.imdb), y(p.you))
                drawCircle(coral.copy(alpha = 0.18f), r * 3.2f, c)
                drawCircle(ringColor, r * 1.5f + ring, c)
                drawCircle(coral, r * 1.5f, c)
            }
            points.firstOrNull { it.titleId == picked && it.titleId != hot }?.let { p ->
                drawCircle(cream, r * 2.3f, Offset(x(p.imdb), y(p.you)), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
        }
        Text("IMDB", style = axis, modifier = Modifier.fillMaxWidth().padding(top = 2.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        if (interactive) {
            Text(
                "Above the line you liked it more; below it, the crowd did.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp),
            )
            val p = points.firstOrNull { it.titleId == (picked ?: hot) }
            if (p == null) {
                Text("Tap a dot to see the film.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp))
            } else {
                // 0.94.79 (the owner: the film under the graph felt congested): a Diary row, its poster, the name and
                // both scores, with room above it.
                // Its poster grows into the title page (0.95.2).
                val key = "rc:" + p.titleId
                Surface(
                    onClick = { nav.open(Route.TitlePage(p.titleId, from = key)) }, shape = RoundedCornerShape(20.dp),
                    color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                ) {
                    Row(Modifier.padding(start = 14.dp, end = 8.dp, top = ROW_PAD, bottom = ROW_PAD), verticalAlignment = Alignment.CenterVertically) {
                        Store.title(p.titleId)?.let { Poster(it, 44.dp, corner = 6.dp, showName = false, shared = key); Spacer(Modifier.width(14.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "You " + Scores.text(Scores.fromDecimal(p.you)) + " \u00b7 IMDb " + Scores.text(Scores.fromDecimal(p.imdb)),
                                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Rewind's card for You and the crowd (0.94.75, the owner's ask: out of the quiet row): the sentence and a small scatter. */
@Composable
internal fun CrowdCard(d: RewindDetails.Detail, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainer, modifier = Modifier.rewindShared("crowd").fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 22.dp)) {
            d.phrase?.let { p ->
                Text(
                    buildAnnotatedString {
                        append(p.before)
                        if (p.word.isNotEmpty()) withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(p.word) }
                        append(p.after)
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont),
                    modifier = Modifier.graphShared("phrase"),
                )
                Spacer(Modifier.height(20.dp))
            }
            Scatter(d.points, d.hot)
        }
    }
}

@Composable
private fun GroupHeading(label: String, aside: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(start = CONTENT_INSET))
        if (aside.isNotEmpty()) Text(aside, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = CONTENT_INSET))
    }
}

@Composable
private fun DetailRow(r: RewindDetails.Row, shape: androidx.compose.ui.graphics.Shape, keyPrefix: String) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val t = r.titleId?.let { Store.titles[it] }
    if (t != null) {
        PosterRow(
            // The poster grows into the title page (0.95.2). A title can sit in two groups, and twice in one (your voice
            // lists memos, a film can have several), so the group and the row are in its key: two posters on a page
            // with one key never settled (0.95.3).
            t, shape, onClick = { nav.open(Route.TitlePage(t.id, from = keyPrefix + t.id)) }, shared = keyPrefix + t.id, title = r.label,
            line = if (r.sub.isEmpty()) null else ({ Text(r.sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }),
            trailing = if (r.score == null && r.delta == null) null else ({
                Row(verticalAlignment = Alignment.CenterVertically) {
                    r.delta?.let { Text(it, style = MaterialTheme.typography.bodyLarge); Spacer(Modifier.width(14.dp)) }
                    r.score?.let { ScorePill(Scores.text(it)) }
                }
            }),
        )
    } else {
        Surface(shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = CONTENT_INSET, end = 20.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.sub.isNotEmpty()) Text(r.sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                r.value?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp)) }
            }
        }
    }
}

/** A detail page as a story card (0.94.60): the sentence and the first rows, never review text. */
@Composable
fun DetailCardPage(id: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val span = InsightPrefs.span
    val (_, d) = rememberDetail(id, span)
    val period = if (span == Span.YEAR) LocalDate.now().year.toString() else "All time"
    CardPage("Share", RewindDetails.title(id), "${RewindDetails.title(id)} $period", d) {
        d?.let { Story.detailCard(ctx, it, period) }
    }
}
