package dev.savar.rivedi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * Rewind's charts, each drawn the same on Rewind and on the page behind it. One coral thing in each, the rest in
 * greys, so the eye lands once. None shows an averaged score (CLAUDE.md, rule 5).
 */

/** A text-sized width, so a column of words still fits its words with larger system text. */
@Composable
private fun TextUnit.wide(): Dp = with(LocalDensity.current) { toDp() }

@Composable
private fun noteStyle() = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp)

/**
 * This year, a stick for each watch, as tall as your score, Goated in coral. An unrated one is a short stub. The
 * scale starts at 4, where almost nothing lands, so a 7 and a 9 look as different as they feel.
 */
@Composable
internal fun Sticks(g: RewindStats.Glance, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val coral = Accent.fill
    val rest = scheme.onSurface.copy(alpha = 0.36f)
    val none = scheme.surfaceContainerHighest
    val measurer = rememberTextMeasurer()
    val letter = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont, color = scheme.onSurfaceVariant)
    val now = letter.copy(color = scheme.onSurface)
    val say = "${g.sticks.size} watches, each as tall as your score. ${g.goated} Goated."
    Canvas(modifier.fillMaxWidth().height(176.dp).semantics { contentDescription = say }) {
        val foot = 26.dp.toPx()
        val h = size.height - foot
        val n = g.sticks.size
        // A few sticks stay together from the left rather than spreading into a fence.
        val step = (size.width / n).coerceAtMost(30.dp.toPx())
        val w = (step * 0.42f).coerceIn(1.5.dp.toPx(), 9.dp.toPx())
        g.sticks.forEachIndexed { k, s ->
            val tall = s.score?.let { ((it - 40) / 60f).coerceIn(0.1f, 1f) } ?: 0.05f
            val c = when { s.score == null -> none; s.score >= 90 -> coral; else -> rest }
            drawRoundRect(c, Offset(k * step + (step - w) / 2, h * (1 - tall)), Size(w, h * tall), CornerRadius(w / 2))
        }
        // Each month's letter under the middle of its sticks, left out where it would touch the one before.
        var clear = 0f
        var at = 0
        while (at < n) {
            val m = g.sticks[at].month
            var end = at
            while (end + 1 < n && g.sticks[end + 1].month == m) end++
            if (m != null) {
                val t = measurer.measure(m.getDisplayName(TextStyle.NARROW, Locale.getDefault()), if (end == n - 1) now else letter)
                val x = ((at + end + 1) * step - t.size.width) / 2
                if (x >= clear) {
                    drawText(t, topLeft = Offset(x, h + foot - t.size.height))
                    clear = x + t.size.width + 3.dp.toPx()
                }
            }
            at = end + 1
        }
    }
}

/** How many a month or a year, now in coral. */
@Composable
internal fun CountBars(g: RewindStats.Glance, modifier: Modifier = Modifier, height: Dp = 72.dp) {
    val scheme = MaterialTheme.colorScheme
    val max = (g.bars.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            g.bars.forEachIndexed { k, n ->
                // Two or three years stay bars, not slabs.
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.widthIn(max = 36.dp).fillMaxWidth().height(6.dp + (height - 6.dp) * (n.toFloat() / max)).clip(RoundedCornerShape(6.dp))
                            .background(if (k == g.hot) Accent.fill else scheme.onSurface.copy(alpha = 0.22f)),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            g.labels.forEachIndexed { k, l ->
                Text(
                    l, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                    color = if (k == g.hot) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** The bands from Goated down, a muted tint each, only for [BandStrip]: the one place where colour isn't a poster's or coral. */
private val BAND_TINTS = listOf(Brand.Coral, Color(0xFFCDB487), Color(0xFF9DB39A), Color(0xFF8E9FB8), Color(0xFF5E5C60))

/** How your titles fell across the bands: one strip, and each band's name and count under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BandStrip(taste: RewindStats.Taste, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            taste.bands.forEachIndexed { k, (_, n) ->
                if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(BAND_TINTS[k]))
            }
        }
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            taste.bands.forEachIndexed { k, (b, n) ->
                if (n > 0) Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(BAND_TINTS[k], CircleShape))
                    Text(b.label, style = rowSub(), maxLines = 1, modifier = Modifier.padding(start = 7.dp))
                    Text("$n", style = countStyle(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 5.dp))
                }
            }
        }
    }
}

/** Your bands as words, larger the better the band, each with a bar as long as its count. One takes you to its titles. */
@Composable
internal fun BandWords(taste: RewindStats.Taste, onBand: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sizes = listOf(25.sp, 21.sp, 18.sp, 16.sp, 15.sp)
    val shades = listOf(1f, 1f, 0.78f, 0.64f, 0.52f)
    val max = taste.bands.maxOf { it.second }.coerceAtLeast(1)
    Column {
        taste.bands.forEachIndexed { k, (b, n) ->
            if (n == 0) return@forEachIndexed
            Row(Modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Go to them") { onBand(b.label) }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    b.label,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = sizes[k], lineHeight = sizes[k] * 1.2f, letterSpacing = (-0.3).sp),
                    color = scheme.onSurface.copy(alpha = shades[k]), maxLines = 1, modifier = Modifier.width(112.sp.wide()),
                )
                Box(Modifier.weight(1f).height(10.dp)) {
                    Box(Modifier.fillMaxWidth(n.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(scheme.onSurface.copy(alpha = if (n == max) 0.8f else 0.32f)))
                }
                Text(n.toString(), style = countStyle(), textAlign = TextAlign.End, modifier = Modifier.width(36.sp.wide()))
            }
        }
    }
}

/** What you talked about most: each title's longest note as its waveform, as long as you talked. */
@Composable
internal fun TalkedRows(talked: List<RewindStats.Talked>) {
    val scheme = MaterialTheme.colorScheme
    val max = talked.maxOf { it.ms }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        talked.forEachIndexed { k, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.name, style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.8f))
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f)) {
                    val share = (t.ms.toFloat() / max).coerceIn(0.14f, 1f)
                    val wave = rememberWave(t.memo)
                    // Fewer bars, not thinner ones, for a shorter talk.
                    val bars = remember(wave, share) {
                        val n = (30 * share).toInt().coerceAtLeast(4)
                        if (wave.isEmpty()) List(n) { 8 } else List(n) { wave[it * wave.size / n] }
                    }
                    WaveBars(bars, Modifier.fillMaxWidth(bars.size / 30f).height(26.dp), played = if (k == 0) Brand.Coral else scheme.onSurface.copy(alpha = 0.5f))
                }
                Text(Fmt.duration(t.ms), style = countStyle(), color = scheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(58.sp.wide()))
            }
        }
    }
}

/** The longest memo as a row: play, its waveform (played part coral), its length. */
@Composable
internal fun LongestMemo(t: Title, m: Memo) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val loaded = Player.playing == m.file
    val playing = loaded && !Player.paused
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The triangle itself starts at the text's edge.
        IconButton(onClick = { play(ctx, nav, scope, m, here) { here = true } }, enabled = here || Drive.on, modifier = Modifier.offset(x = (-12).dp)) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, (if (playing) "Pause" else "Play") + " your longest memo, on ${t.name}", tint = if (loaded) Brand.Coral else scheme.onSurface)
        }
        WaveBars(rememberWave(m), Modifier.weight(1f).height(26.dp), progress = if (loaded) Player.progress else null, rest = scheme.onSurfaceVariant.copy(alpha = 0.45f), played = if (loaded) Brand.Coral else scheme.onSurfaceVariant)
        Text(Fmt.duration(m.durationMs), style = countStyle(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
    }
}

/** Your hottest takes: IMDb's score in grey, yours in cream (the widest gap in coral), and the line between them. */
@Composable
internal fun Takes(takes: List<RewindDetails.Point>) {
    val scheme = MaterialTheme.colorScheme
    val coral = Accent.fill
    val you = scheme.onSurface
    val crowd = scheme.onSurfaceVariant.copy(alpha = 0.8f)
    val line = scheme.onSurface.copy(alpha = 0.28f)
    val track = scheme.onSurface.copy(alpha = 0.07f)
    val lo = floor(takes.minOf { minOf(it.you, it.imdb) } - 0.2)
    val hi = ceil(takes.maxOf { maxOf(it.you, it.imdb) } + 0.1).coerceAtMost(10.0)
    Column {
        takes.forEachIndexed { k, p ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.8f))
                Spacer(Modifier.width(14.dp))
                val say = "You ${Scores.text(Scores.fromDecimal(p.you))}, IMDb ${Scores.text(Scores.fromDecimal(p.imdb))}"
                Canvas(Modifier.weight(1f).height(20.dp).semantics { contentDescription = say }) {
                    val r = 6.5.dp.toPx()
                    val y = size.height / 2
                    fun x(v: Double) = r + ((v - lo) / (hi - lo)).toFloat() * (size.width - 2 * r)
                    drawLine(track, Offset(r, y), Offset(size.width - r, y), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(if (k == 0) coral else line, Offset(x(p.imdb), y), Offset(x(p.you), y), 3.dp.toPx(), StrokeCap.Round)
                    drawCircle(crowd, r * 0.7f, Offset(x(p.imdb), y))
                    drawCircle(if (k == 0) coral else you, r, Offset(x(p.you), y))
                }
                Text(RewindDetails.signed(p.you - p.imdb), style = countStyle(), color = scheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(48.sp.wide()))
            }
        }
        Text("The small grey dot is IMDb, the other is you.", style = noteStyle(), color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Past this many in one row, a dot each stops being countable, and it's a bar of the share instead. */
private const val MAX_DOTS = 40

/** A dot for each title, filled when you gave it 8 or more. [most] is the biggest row beside it, so they all match. */
@Composable
internal fun DotRow(label: String, great: Int, n: Int, most: Int, hot: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val fill = if (hot) Accent.fill else scheme.onSurface.copy(alpha = 0.72f)
    val empty = scheme.onSurface.copy(alpha = 0.28f)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(112.sp.wide()))
        Box(Modifier.weight(1f).padding(top = 5.dp)) {
            if (most > MAX_DOTS) {
                Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(8.dp).clip(CircleShape).background(scheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(great.toFloat() / n).fillMaxHeight().clip(CircleShape).background(fill))
                }
            } else BoxWithConstraints {
                val d = 14.dp
                val gap = 6.dp
                val across = ((maxWidth + gap) / (d + gap)).toInt().coerceAtLeast(1)
                val lines = (n + across - 1) / across
                Canvas(Modifier.fillMaxWidth().height(d * lines + gap * (lines - 1))) {
                    val r = d.toPx() / 2
                    val stroke = 1.5.dp.toPx()
                    for (k in 0 until n) {
                        val c = Offset(r + (k % across) * (d + gap).toPx(), r + (k / across) * (d + gap).toPx())
                        if (k < great) drawCircle(fill, r, c) else drawCircle(empty, r - stroke / 2, c, style = Stroke(stroke))
                    }
                }
            }
        }
        Text("$great of $n", style = countStyle(), color = scheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(64.sp.wide()).padding(top = 2.dp))
    }
}

@Composable
internal fun DotsKey() = Text("Filled means you gave it 8 or more.", style = noteStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The nights you watch: a circle a weekday, its area how often, the busiest in coral. */
@Composable
internal fun WeekCircles(r: RewindStats.Rhythm) {
    val scheme = MaterialTheme.colorScheme
    val max = (r.weekdays.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth()) {
        r.weekdays.forEachIndexed { k, n ->
            val day = DayOfWeek.entries[k]
            val hot = k == r.top
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = day.getDisplayName(TextStyle.FULL, Locale.getDefault()) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                    if (n == 0) Box(Modifier.size(6.dp).background(scheme.surfaceContainerHighest, CircleShape))
                    else Box(
                        Modifier.size((44.dp * sqrt(n.toFloat() / max)).coerceAtLeast(24.dp)).background(if (hot) Accent.fill else scheme.surfaceContainerHighest, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(n.toString(), style = countStyle().copy(fontSize = 13.sp), color = if (hot) Accent.onFill else scheme.onSurface, maxLines = 1, softWrap = false)
                    }
                }
                Text(
                    day.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                    color = if (hot) scheme.onSurface else scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** A square for each day, weeks as columns, Monday at the top: coral on the days you watched, deeper on busier ones, today ringed in cream. */
@Composable
internal fun DayGrid(r: RewindStats.Rhythm) {
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val steps = listOf(Accent.fill.copy(alpha = 0.38f), Accent.fill.copy(alpha = 0.68f), Accent.fill)
    val ring = Brand.Cream
    val gapK = 0.22f
    val across = r.weeks + (r.weeks - 1) * gapK
    val down = 7 + 6 * gapK
    val say = "${r.counts.size} days with a watch, ${r.range}"
    Canvas(Modifier.fillMaxWidth().aspectRatio(across / down).semantics { contentDescription = say }) {
        val cell = minOf(size.width / across, size.height / down)
        val gap = cell * gapK
        val start = r.start.toEpochDay()
        val today = r.today.toEpochDay()
        for (col in 0 until r.weeks) for (row in 0 until 7) {
            val d = start + col * 7 + row
            if (d > r.to || d < r.from) continue
            val n = r.counts[d] ?: 0
            // The days still to come this year are there, faint.
            val c = if (d > today) empty.copy(alpha = 0.4f) else if (n == 0) empty else steps[(n - 1).coerceAtMost(2)]
            val at = Offset(col * (cell + gap), row * (cell + gap))
            drawRoundRect(c, at, Size(cell, cell), CornerRadius(cell * 0.22f))
            if (d == today) {
                val w = (cell * 0.14f).coerceAtLeast(1.5f)
                drawRoundRect(ring, at + Offset(w / 2, w / 2), Size(cell - w, cell - w), CornerRadius(cell * 0.2f), style = Stroke(w))
            }
        }
    }
}

/** The titles waiting longest on the watchlist, ready to pick: a poster each and its days. */
@Composable
internal fun WaitingPosters(longest: List<Pair<Title, Long>>, onTitle: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 10.dp
        val w = (maxWidth - gap * 2) / 3
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            longest.forEachIndexed { k, (t, days) ->
                Column(Modifier.width(w).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Open ${t.name}") { onTitle(t.id) }.padding(bottom = 4.dp)) {
                    Poster(t, w, Modifier.semantics { contentDescription = t.name })
                    Text(
                        if (days == 1L) "1 day" else "$days days",
                        style = countStyle(), color = if (k == 0) Accent.text else scheme.onSurfaceVariant, maxLines = 1,
                        modifier = Modifier.padding(start = 2.dp, top = 8.dp),
                    )
                }
            }
        }
    }
}
