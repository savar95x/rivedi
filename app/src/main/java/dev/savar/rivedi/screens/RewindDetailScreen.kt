package dev.savar.rivedi

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** A detail page worked out off the main thread for [year]; `first` is false while it's still working. */
@Composable
internal fun rememberDetail(id: String, year: Int?): Pair<Boolean, RewindDetails.Detail?> {
    // Kept like Rewind's own result (0.95.5): coming back to a page, or opening one whose card already worked it out,
    // its rows are there on the first frame, so nothing pops in while the page slides.
    val key = DetailCache.Key(id, Store.watches, Store.titles, Store.settings, year)
    val state by produceState(DetailCache.get(key), id, year, Store.watches, Store.titles, Store.settings) {
        DetailCache.get(key)?.let { value = it; return@produceState }
        val input = insightInput(year)
        value = (true to withContext(Dispatchers.Default) { RewindDetails.of(input, id) }).also { DetailCache.put(key, it) }
    }
    return state ?: (false to null)
}

private object DetailCache {
    data class Key(val id: String, val watches: Any, val titles: Any, val settings: Any, val year: Int?)
    private val values = HashMap<Pair<String, Int?>, Pair<Key, Pair<Boolean, RewindDetails.Detail?>>>()
    // Identity, as in RewindCache: the store replaces its lists and maps on every change.
    fun get(k: Key): Pair<Boolean, RewindDetails.Detail?>? = values[k.id to k.year]
        ?.takeIf { (key, _) -> key.watches === k.watches && key.titles === k.titles && key.settings === k.settings }?.second
    fun put(k: Key, v: Pair<Boolean, RewindDetails.Detail?>) { values[k.id to k.year] = k to v }
}

/**
 * A Rewind section opened (0.94.60, the owner's mockup 4): the period line under the serif title, the section's
 * sentence (with the scatter for You and the crowd), then its groups as list groups: titles as poster rows with
 * their score pill, counts as plain rows. Share makes a story card of it, never with review text.
 */
@Composable
fun RewindDetailPage(id: String) {
    val nav = LocalNav.current
    // Directors are counted over all time (see RewindStats), so that page has no year to pick.
    val always = id == "director"
    val year = if (always) null else InsightPrefs.year
    val (ready, d) = rememberDetail(id, year)
    // Its head draws the same chart as Rewind, from the same numbers; the page waits for both, so nothing pops in.
    val data = rememberRewind(year)
    val list = rememberKeptListState("rewind:$id")
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val open = remember(id, year) { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }
    Page(RewindDetails.title(id), onBack = { nav.back() }, serif = true, actions = {
        if (!always) RewindPeriod()
        // A year has a story card of its own.
        if (d != null) IconButton(onClick = { nav.open(if (id == "year" && year != null) Route.YearCard(year) else Route.DetailCard(id)) }) { Icon(Icons.Rounded.Share, "Share as a story card") }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        ) {
            if (d == null) {
                if (ready) item("none") {
                    Text(
                        if (year != null) "Not enough from $year. All time has more." else "Nothing here yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                    )
                }
                return@LazyColumn
            }
            if (data == null) return@LazyColumn
            val chart = RewindDetails.chart(d)
            val headed = d.phrase != null || d.points.isNotEmpty() || chart.isNotEmpty() || id == "year"
            // Where each group's heading is in the list, so a bar in the chart can take you to it.
            val at = HashMap<String, Int>()
            var next = if (headed) 1 else 0
            if (headed) item("head") { DetailHead(d, chart, data) { name -> at[name]?.let { scope.launch { list.animateScrollToItem(it) } } } }
            d.groups.forEachIndexed { gi, g ->
                // The circles above already say each weekday's count.
                if (id == "rhythm" && g.heading == "Weekdays" && data.rhythm?.weekdays?.isNotEmpty() == true) return@forEachIndexed
                at[g.heading] = next
                item("g$gi:head") { SectionHeading(g.heading, g.aside) }
                if (g.heading == RewindDetails.WAITING) {
                    item("g$gi:posters") {
                        Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp)) { WaitingPosters(data.watchlist?.longest.orEmpty()) { t -> nav.open(Route.TitlePage(t)) } }
                    }
                    next += 2
                    return@forEachIndexed
                }
                // Five rows, then "Show all" (0.94.70): the page reads as a summary first, the full list one tap on.
                val rows = RewindDetails.shown(g, open[gi] == true)
                val more = rows.size < g.rows.size
                next += 1 + rows.size + if (more) 1 else 0
                rows.forEachIndexed { k, r ->
                    item("g$gi:$k") { DetailRow(r, g) }
                }
                if (more) item("g$gi:more") {
                    ShowAllRow(g.rows.size, Modifier.padding(start = if (rows.any { it.watchId != null }) 40.dp else 0.dp).offset(x = (-4).dp)) { open[gi] = true }
                }
            }
        }
    }
}

/** The sentence; one word set apart: coral, or (beside the scatter's coral dot) italic. */
@Composable
private fun DetailHead(d: RewindDetails.Detail, chart: List<Pair<String, Int>>, data: RewindData, onGroup: (String) -> Unit) {
    val coral = Accent.text
    val nav = LocalNav.current
    val scatter = d.points.size >= 2
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            d.phrase?.let { p ->
                val text = remember(p, coral, scatter) {
                    buildAnnotatedString {
                        append(p.before)
                        if (p.word.isNotEmpty()) withStyle(if (scatter) SpanStyle(fontStyle = FontStyle.Italic) else SpanStyle(color = coral)) { append(if (scatter) p.word else p.unbroken) }
                        append(p.after)
                    }
                }
                Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = 23.sp, lineHeight = 29.sp, letterSpacing = (-0.4).sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading))
            }
            // The chart you came from on Rewind, first; what only this page has under it.
            val taste = data.taste?.takeIf { d.id == "bands" }
            val voice = data.voice?.takeIf { d.id == "voice" }
            val rhythm = data.rhythm?.takeIf { d.id == "rhythm" }
            if (d.phrase != null && (scatter || chart.isNotEmpty() || voice != null || rhythm != null || d.id == "setups" || d.id == "year")) Spacer(Modifier.height(24.dp))
            when {
                d.id == "year" -> data.glance?.let { CountBars(it, height = 112.dp) }
                scatter -> {
                    val takes = RewindDetails.takes(d)
                    if (takes.isNotEmpty()) { Takes(takes); Spacer(Modifier.height(32.dp)) }
                    Scatter(d.points, d.hot, interactive = true)
                }
                taste != null -> {
                    BandWords(taste, onGroup)
                    data.glance?.takeIf { it.sticks.isNotEmpty() }?.let { g ->
                        Spacer(Modifier.height(36.dp))
                        Sticks(g)
                        // Said in words, so nobody has to work the chart out.
                        Text(
                            "Every line is something you watched, as tall as your score." + if (g.goated > 0) " Coral is Goated, 9 or more." else "",
                            style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                }
                rhythm != null -> RhythmCharts(rhythm)
                d.id == "setups" -> DotsKey()
                voice != null -> {
                    if (voice.talked.isNotEmpty()) TalkedRows(voice.talked)
                    voice.longest?.let { (w, m) ->
                        Store.titles[w.titleId]?.let { t ->
                            Text("Your longest, on ${t.name}", style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 28.dp))
                            LongestMemo(t, m)
                        }
                    }
                }
                chart.isNotEmpty() -> Bars(chart, onGroup)
            }
        }
    }
}

/**
 * The page's groups as bars (0.94.70): the name, a bar as long as its count against the biggest, the count. Neutral,
 * the biggest a step brighter: the sentence above already holds the card's coral. A bar takes you to its group.
 */
@Composable
private fun Bars(bars: List<Pair<String, Int>>, onGroup: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val max = (bars.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val top = bars.maxOfOrNull { it.second }
    Column {
        bars.forEach { (label, n) ->
            Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Go to them") { onGroup(label) }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.9f))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1.4f).height(10.dp)) {
                    Box(
                        Modifier.fillMaxWidth(n.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(5.dp))
                            .background(scheme.onSurface.copy(alpha = if (n == top) 0.8f else 0.32f)),
                    )
                }
                Text(n.toString(), style = countStyle(), color = scheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(32.dp))
            }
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
    val ringColor = scheme.surface
    val plotFill = scheme.onSurface.copy(alpha = 0.035f)
    val wash = scheme.onSurface.copy(alpha = 0.03f)
    val guide = scheme.onSurface.copy(alpha = 0.12f)
    val diagonal = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val coral = Accent.fill
    val cream = Brand.Cream
    val measurer = rememberTextMeasurer()
    val tick = TextStyle(fontFamily = MonoFont, fontSize = 11.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.8f))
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
        Column {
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
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).clickable { nav.open(Route.TitlePage(p.titleId)) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "You " + Scores.text(Scores.fromDecimal(p.you)) + " \u00b7 IMDb " + Scores.text(Scores.fromDecimal(p.imdb)),
                            style = countStyle(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** A watch is the Diary's own row, its day beside it; anything else a plain row, a title with its score or a count. */
@Composable
private fun DetailRow(r: RewindDetails.Row, g: RewindDetails.Group) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    val t = r.titleId?.let { Store.titles[it] }
    val w = r.watchId?.let { id -> Store.watches.firstOrNull { it.id == id } }
    if (t != null && w != null) {
        // Sorted by score, the place says more than the day, and a film whose day you don't know looks like any other.
        val rail = r.rank?.let { Rail(it.takeIf { n -> n > 0 }?.toString(), false, up = false, down = false) } ?: fullRail(w)
        ListRowContent(t, w, rail, DIARY_SHAPE, best = false, onClick = { nav.open(Route.Entry(w.id)) }, modifier = Modifier, onLongClick = null)
        return
    }
    if (r.dots != null) {
        // Coral on each group's best share, when it isn't the only one.
        val best = g.rows.filter { it.dots != null }.maxByOrNull { it.dots!!.first.toFloat() / it.dots.second }
        Box(Modifier.padding(horizontal = 8.dp, vertical = 9.dp)) {
            DotRow(r.label, r.dots.first, r.dots.second, g.rows.maxOf { it.dots?.second ?: 0 }, hot = g.rows.size > 1 && r === best)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(DIARY_SHAPE).then(if (t != null) Modifier.clickable { nav.open(Route.TitlePage(t.id)) } else Modifier).padding(horizontal = 8.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.label, style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (r.sub.isNotEmpty()) Text(r.sub, style = countStyle(), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        (r.delta ?: r.value)?.let { Text(it, style = countStyle(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp)) }
        r.score?.let { ScorePill(Scores.text(it), Modifier.padding(start = 12.dp), tenths = it, quiet = true) }
    }
}

/** A detail page as a story card (0.94.60): the sentence and the first rows, never review text. */
@Composable
fun DetailCardPage(id: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val year = if (id == "director") null else InsightPrefs.year
    val (_, d) = rememberDetail(id, year)
    val period = year?.toString() ?: "All time"
    CardPage("Share", RewindDetails.title(id), "${RewindDetails.title(id)} $period", d) {
        d?.let { Story.detailCard(ctx, it, period) }
    }
}
