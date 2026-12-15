@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Which span Rewind's insights cover; kept while the app is open. */
object InsightPrefs {
    var span by mutableStateOf(Span.YEAR)
}

/** Everything the insights need, from the live store. */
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

/** The insights for [span], worked out off the main thread whenever the journal changes. Null while working. */
@Composable
fun rememberInsights(span: Span): List<Insight>? {
    // The last result is kept (0.51): coming back to Rewind it's there at once, so the list is as long as when you
    // left and the scroll position comes back with it. Worked out again (off the main thread) only when data changes.
    val key = InsightsCache.Key(Store.watches, Store.titles, Store.settings, span)
    val state by produceState(InsightsCache.get(key), Store.watches, Store.titles, Store.settings, span) {
        InsightsCache.get(key)?.let { value = it; return@produceState }
        val input = insightInput(span)
        value = withContext(Dispatchers.Default) { Insights.all(input) }.also { InsightsCache.put(key, it) }
    }
    return state
}

private object InsightsCache {
    data class Key(val watches: Any, val titles: Any, val settings: Any, val span: Span)
    private var key: Key? = null
    private var value: List<Insight>? = null
    // Identity, not equality: the store replaces its lists and maps on every change, and comparing thousands of
    // watches field by field would cost more than it saves.
    fun get(k: Key): List<Insight>? = value?.takeIf { key?.let { it.watches === k.watches && it.titles === k.titles && it.settings === k.settings && it.span == k.span } == true }
    fun put(k: Key, v: List<Insight>) { key = k; value = v }
}

/** The serif for the insights' sentences: the story cards' voice. */
@Composable
private fun sentenceStyle() = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont)

/** One insight: its topic in coral capitals, one plain sentence in the serif, a small chart. Tap for the films. */
@Composable
fun InsightCard(insight: Insight, onOpen: () -> Unit) {
    // An insight about one film glows in that film's colour (0.50); one about many films stays neutral.
    val glow = rememberGlow(insight.film?.let { Store.title(it) })
    Surface(onClick = onOpen, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.filmGlow(glow, reach = 0.9f, floor = 0.2f).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
            Topic(insight.topic)
            Spacer(Modifier.height(8.dp))
            Text(insight.sentence, style = sentenceStyle())
            Spacer(Modifier.height(16.dp))
            InsightChart(insight.chart)
        }
    }
}

@Composable
private fun Topic(text: String) = Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = TextUnit(1.8f, TextUnitType.Sp)),
    // Muted grey caps (0.51): the card's one coral highlight belongs to its chart.
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun InsightChart(c: Chart) {
    when (c) {
        is Chart.Bars -> BarsChart(c)
        is Chart.Columns -> ColumnsChart(c)
        is Chart.Versus -> VersusChart(c)
        is Chart.Change -> ChangeChart(c)
        is Chart.Words -> WordsChart(c)
        is Chart.TwoWords -> TwoWordsChart(c)
        is Chart.Figures -> FiguresChart(c)
    }
}

@Composable
private fun BarsChart(c: Chart.Bars) {
    val scheme = MaterialTheme.colorScheme
    // One coral bar at most (0.51): the first hot one; the rest neutral.
    val hot = c.rows.indexOfFirst { it.hot }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        c.rows.forEachIndexed { i, r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.42f))
                Box(Modifier.weight(0.58f).height(10.dp).clip(CircleShape).background(scheme.surfaceContainerHighest)) {
                    Box(
                        Modifier.fillMaxWidth((r.value / c.max).toFloat().coerceIn(0.03f, 1f)).fillMaxHeight().clip(CircleShape)
                            .background(if (i == hot) Brand.Coral else scheme.onSurfaceVariant.copy(alpha = 0.35f)),
                    )
                }
                Text(r.text, style = MaterialTheme.typography.labelMedium, color = if (i == hot) scheme.onSurface else scheme.onSurfaceVariant, modifier = Modifier.width(72.dp).padding(start = 10.dp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun ColumnsChart(c: Chart.Columns) {
    val scheme = MaterialTheme.colorScheme
    val max = (c.counts.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        c.counts.forEachIndexed { i, n ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier.fillMaxWidth().height((64f * n / max).coerceAtLeast(3f).dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                        .background(if (i == c.hot) Brand.Coral else if (n == 0) scheme.surfaceContainerHighest else scheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
                Text(c.labels[i], style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
            }
        }
    }
}

/**
 * Two dots on a 1–10 track: you, and the crowd in a quiet tone, joined by a line. Only the film the sentence is about
 * (the widest gap) has its "you" dot in coral (0.51); the others are cream.
 */
@Composable
private fun VersusChart(c: Chart.Versus) {
    val scheme = MaterialTheme.colorScheme
    val crowd = scheme.onSurfaceVariant
    val track = scheme.surfaceContainerHighest
    val lead = c.rows.indices.maxByOrNull { kotlin.math.abs(c.rows[it].me - c.rows[it].crowd) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        c.rows.forEachIndexed { i, r ->
            val me = if (i == lead) Brand.Coral else scheme.onSurface
            Column {
                Row {
                    Text(r.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("you ${Insights.f1(r.me)}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                    Text("  ·  IMDb ${Insights.f1(r.crowd)}", style = MaterialTheme.typography.labelMedium, color = crowd)
                }
                Canvas(Modifier.fillMaxWidth().height(16.dp).padding(top = 6.dp)) {
                    val y = size.height / 2
                    fun x(v: Double) = ((v - 1) / 9).toFloat().coerceIn(0f, 1f) * size.width
                    drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 4f, cap = StrokeCap.Round)
                    drawLine(crowd.copy(alpha = 0.5f), Offset(x(r.crowd), y), Offset(x(r.me), y), strokeWidth = 6f, cap = StrokeCap.Round)
                    drawCircle(crowd, 7f, Offset(x(r.crowd), y))
                    drawCircle(me, 9f, Offset(x(r.me), y))
                }
            }
        }
    }
}

@Composable
private fun ChangeChart(c: Chart.Change) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The first row is the film the sentence names: only its new score is coral (0.51).
        c.rows.forEachIndexed { i, r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(Insights.f1(r.from), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text("  →  ", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(Insights.f1(r.to), style = MaterialTheme.typography.labelLarge, color = if (i == 0) Accent.text else scheme.onSurface)
            }
        }
    }
}

/** Words sized by how often you say them; only the top word in coral (0.51), the rest cream to grey. */
@Composable
private fun WordsChart(c: Chart.Words) {
    val scheme = MaterialTheme.colorScheme
    val max = c.words.maxOf { it.second }.toFloat()
    val min = c.words.minOf { it.second }.toFloat()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        c.words.forEachIndexed { i, (w, n) ->
            val t = if (max == min) 1f else (n - min) / (max - min)
            Text(
                w,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = (15 + 13 * t).sp),
                color = if (i == 0) Accent.text else scheme.onSurface.copy(alpha = 0.55f + 0.45f * t),
            )
        }
    }
}

@Composable
private fun TwoWordsChart(c: Chart.TwoWords) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        listOf("Films you love" to c.high, "Films you don't" to c.low).forEachIndexed { k, (head, ws) ->
            Column(Modifier.weight(1f)) {
                Text(head, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                if (ws.isEmpty()) Text("–", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                ws.forEachIndexed { j, w ->
                    // Only the top word of the films you love is coral (0.51).
                    Text(w, style = MaterialTheme.typography.titleMedium.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic), color = if (k == 0 && j == 0) Accent.text else if (k == 0) scheme.onSurface else scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FiguresChart(c: Chart.Figures) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        c.figures.forEachIndexed { i, (v, l) ->
            Column(Modifier.weight(1f)) {
                // The first figure is the one the sentence is about: coral; the rest cream (0.51).
                Text(v, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = QuoteFont), color = if (i == 0) Accent.text else scheme.onSurface)
                Text(l, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** The span switch: This year / All time, two soft pills. */
@Composable
fun SpanSwitch(span: Span, onSpan: (Span) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Span.entries.forEach { s ->
            val on = s == span
            Surface(
                onClick = { onSpan(s) },
                shape = CircleShape,
                // Selected like every other choice (0.51): cream. Rewind's coral is for insights.
                color = if (on) Accent.selected else scheme.surfaceContainerHigh,
                contentColor = if (on) Accent.onSelected else scheme.onSurfaceVariant,
            ) {
                Text(s.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
    }
}

/** An insight in full, then the films behind it, each with what it contributed. Tap one to open it. */
@Composable
fun InsightPage(id: String, span: Span) {
    val nav = LocalNav.current
    val list = rememberInsights(span)
    val insight = list?.firstOrNull { it.id == id }
    Page(insight?.topic ?: "Insight", onBack = { nav.back() }) { pad ->
        if (insight == null) return@Page
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = rememberKeptListState("insight"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("head") {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp)) {
                    Text(span.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(insight.sentence, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont))
                    Spacer(Modifier.height(20.dp))
                    InsightChart(insight.chart)
                }
            }
            val rows = insight.behind.mapNotNull { b -> Store.title(b.titleId)?.let { it to b.note } }
            rows.forEachIndexed { i, (t, note) ->
                item(key = "b:$i:" + t.id) {
                    Box(Modifier.padding(bottom = if (i == rows.lastIndex) 0.dp else ListGap)) {
                        Pill(onClick = { nav.open(Route.TitlePage(t.id)) }, shape = groupShape(i, rows.size)) {
                            Poster(t, 40.dp, corner = 8.dp, showName = false)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
