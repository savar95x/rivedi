package dev.savar.rivedi

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

/** The story cards' palette (`Story.kt`), brought into the app for the signature moments (0.44). */
object Brand {
    val Coral = Color(0xFFE2957A)
    val Cream = Color(0xFFEEE7DC)
    val Ink = Color(0xFF0F0F11)
}

/** Memo waveforms: bar heights 0–100. Pure parts tested in ModelTest. */
object Waves {
    const val BARS = 48

    /**
     * Loudness samples → [bars] bars: the loudest sample in each slice, scaled to the memo's own loudest so a quiet
     * memo still has a shape, with a small floor so silence reads as a line, not nothing.
     */
    fun bars(levels: List<Float>, bars: Int = BARS): List<Int> {
        if (levels.isEmpty()) return emptyList()
        val n = minOf(bars, levels.size)
        val peak = levels.max().coerceAtLeast(0.02f)
        return (0 until n).map { i ->
            val from = i * levels.size / n
            val to = maxOf(from + 1, (i + 1) * levels.size / n)
            val v = levels.subList(from, to).max() / peak
            (8 + v * 92).toInt().coerceIn(8, 100)
        }
    }

    private val cache = mutableStateMapOf<String, List<Int>>()

    /** A memo's waveform: its own if it has one (0.44+), else worked out once from the audio and kept for the session. */
    suspend fun of(ctx: Context, m: Memo): List<Int> {
        if (m.wave.isNotEmpty()) return m.wave
        cache[m.file]?.let { return it }
        val f = Store.memoFile(ctx, m)
        if (!f.exists()) return emptyList()
        val wave = withContext(Dispatchers.IO) {
            val levels = ArrayList<Float>()
            var sum = 0.0
            var count = 0
            runCatching {
                Pcm.decode(f) { b, n ->
                    var i = 0
                    while (i + 1 < n) {
                        val s = (b[i].toInt() and 0xff) or (b[i + 1].toInt() shl 8)
                        sum += s.toDouble() * s
                        count++
                        // One level per 1024 samples (64 ms at 16 kHz), like the recorder's chunks.
                        if (count == 1024) {
                            levels += ((sqrt(sum / count) / 32768.0) * 6).coerceIn(0.0, 1.0).toFloat()
                            sum = 0.0; count = 0
                        }
                        i += 2
                    }
                }
            }
            bars(levels)
        }
        if (wave.isNotEmpty()) cache[m.file] = wave
        return wave
    }

    private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

    /** "11 Dec", when the memo was recorded. */
    fun day(m: Memo): String =
        if (m.createdAt < 978_307_200_000L) "" else DAY.format(Instant.ofEpochMilli(m.createdAt).atZone(ZoneId.systemDefault()))
}

/** A memo's waveform, loaded from the memo or its audio. Empty until known. */
@Composable
fun rememberWave(m: Memo): List<Int> {
    val ctx = LocalContext.current
    var wave by remember(m.file, m.wave) { mutableStateOf(m.wave) }
    LaunchedEffect(m.file, m.wave) { if (wave.isEmpty()) wave = Waves.of(ctx, m) }
    return wave
}

/**
 * Static bars, rounded, centred on a line. With [progress] the played part takes [played] and the rest [rest].
 * An empty [wave] draws a calm flat line of short bars so the layout never jumps when it arrives.
 */
@Composable
fun WaveBars(wave: List<Int>, modifier: Modifier = Modifier, progress: Float? = null, played: Color = Brand.Coral, rest: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)) {
    Canvas(modifier) {
        val bars = wave.ifEmpty { List(Waves.BARS) { 8 } }
        val n = bars.size
        val gap = size.width / n
        val w = (gap * 0.55f).coerceAtLeast(1.5f)
        bars.forEachIndexed { i, v ->
            val h = (size.height * v / 100f).coerceAtLeast(w)
            val x = i * gap + (gap - w) / 2
            val c = if (progress != null && (i + 0.5f) / n <= progress) played else if (progress == null) played.copy(alpha = 0.85f) else rest
            drawRoundRect(c, Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}

/**
 * The live waveform while recording: the mic's level sampled every 50 ms into a scrolling history, the newest on the
 * right, the whole row gliding left between samples so it moves every frame (smooth at 120 Hz) instead of stepping.
 * Each bar eases toward its level, so it breathes rather than jumps.
 */
@Composable
fun LiveWave(level: () -> Float, paused: Boolean, modifier: Modifier = Modifier, color: Color = Brand.Coral, fake: Boolean = false) {
    val count = 56
    val history = remember { FloatArray(count) { if (fake) (0.15f + 0.75f * kotlin.math.abs(kotlin.math.sin(it * 0.55f + 1f)) * (0.4f + (it % 7) / 10f)).coerceIn(0.08f, 1f) else 0.06f } }
    var shift by remember { mutableStateOf(0f) }
    var tick by remember { mutableStateOf(0) }
    if (!fake) LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameMillis { it }
        var smooth = 0.06f
        while (true) {
            val now = withFrameMillis { it }
            smooth += (level().coerceIn(0f, 1f) - smooth) * 0.35f
            val f = (now - last) / 50f
            if (f >= 1f) {
                System.arraycopy(history, 1, history, 0, count - 1)
                history[count - 1] = (0.06f + smooth * 0.94f).coerceIn(0.06f, 1f)
                last = now
                shift = 0f
            } else {
                shift = f
            }
            tick++
        }
    }
    Canvas(modifier) {
        tick // redraw every frame
        val gap = size.width / (count - 1)
        val w = gap * 0.5f
        for (i in 0 until count) {
            val v = history[i]
            val h = (size.height * v).coerceAtLeast(w)
            val x = (i - shift) * gap - w / 2
            // Older bars fade toward the left edge.
            val a = (0.25f + 0.75f * i / (count - 1)) * if (paused) 0.5f else 1f
            drawRoundRect(color.copy(alpha = a), Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}

/**
 * A memo you can play and scrub on its own waveform (0.44, title page): tap a bar to jump there, drag along it to
 * scrub. Its transcript (0.74) stays folded behind a quiet "Transcript" until asked for, and isn't offered at all when
 * its words are already in [thoughts] (`Tidy.covered`): the same text never shows twice. Opened, it reads at the
 * card's full width in the upright serif, tidied (`Tidy.tidy`), with Hide and an Original toggle for the raw words.
 */
@Composable
fun MemoPlayer(m: Memo, label: String?, modifier: Modifier = Modifier, thoughts: String = "") {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val loaded = Player.playing == m.file
    val playing = loaded && !Player.paused
    val wave = rememberWave(m)
    val enabled = here || Drive.on
    var drag by remember { mutableStateOf<Float?>(null) }
    fun seekTo(f: Float) {
        if (loaded) Player.seek(f.coerceIn(0f, 1f)) else if (enabled) play(ctx, nav, scope, m, here) { here = true }
    }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = { play(ctx, nav, scope, m, here) { here = true } },
                enabled = enabled,
                shape = CircleShape,
                color = if (loaded) Brand.Coral else scheme.surfaceContainerHighest,
                contentColor = if (loaded) Brand.Ink else scheme.onSurface,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            WaveBars(
                wave,
                progress = drag ?: if (loaded) Player.progress else 0f,
                rest = scheme.onSurfaceVariant.copy(alpha = if (enabled) 0.45f else 0.2f),
                modifier = Modifier.weight(1f).height(36.dp)
                    .pointerInput(m.file, loaded, enabled) { detectTapGestures { o -> seekTo(o.x / size.width) } }
                    .pointerInput(m.file, loaded) {
                        if (!loaded) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                            onDragEnd = { drag?.let(Player::seek); drag = null },
                            onDragCancel = { drag = null },
                        ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                    },
            )
            Spacer(Modifier.width(12.dp))
            val at = when {
                drag != null -> Fmt.duration((drag!! * Player.durationMs).toLong())
                loaded -> Fmt.duration(Player.positionMs.toLong())
                else -> Fmt.duration(m.durationMs)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(at, style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp), color = if (loaded) scheme.onSurface else scheme.onSurfaceVariant)
                if (label != null) Text(label, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp), color = scheme.onSurfaceVariant)
            }
        }
        if (!enabled) {
            Text("On another phone", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 52.dp, top = 2.dp))
        }
        val offer = remember(m.transcript, thoughts) { m.transcript.isNotBlank() && !Tidy.covered(m.transcript, thoughts) }
        if (offer) {
            var open by remember(m.file) { mutableStateOf(false) }
            var raw by remember(m.file) { mutableStateOf(false) }
            val tidied = remember(m.transcript) { Tidy.tidy(m.transcript) }
            if (!open) {
                Text(
                    "Transcript",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 44.dp, top = 2.dp).clip(RoundedCornerShape(8.dp))
                        .clickable { open = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(
                        if (raw) m.transcript else tidied,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.sp, letterSpacing = 0.sp),
                        color = scheme.onSurface,
                    )
                    Row(Modifier.padding(top = 4.dp)) {
                        TranscriptAction("Hide") { open = false; raw = false }
                        if (tidied != m.transcript) TranscriptAction(if (raw) "Tidied" else "Original") { raw = !raw }
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscriptAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(end = 16.dp, top = 6.dp, bottom = 6.dp),
    )
}

/** Every memo of a watch, one player each, in order, with when it was recorded. */
@Composable
fun MemoPlayers(memos: List<Memo>, thoughts: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        memos.forEachIndexed { i, m ->
            MemoPlayer(m, listOfNotNull("${i + 1}".takeIf { memos.size > 1 }, Waves.day(m).ifBlank { null }).joinToString(" · ").ifBlank { null }, thoughts = thoughts)
        }
    }
}

/**
 * A watch's memos as one row (0.51): "7 memos · 6:23" with Play all (one after another, from the first on this phone);
 * tap the row for the list of players. While one of them plays, its waveform shows under the row with the played part
 * in coral, so the folded row still shows where you are. A single memo is just its player.
 */
@Composable
fun MemoStack(memos: List<Memo>, thoughts: String = "") {
    if (memos.size == 1) { MemoPlayer(memos[0], Waves.day(memos[0]).ifBlank { null }, thoughts = thoughts); return }
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var open by remember(memos.map { it.file }) { mutableStateOf(false) }
    val files = memos.map { it.file }
    val loaded = memos.indexOfFirst { it.file == Player.playing }
    val all = Player.playingAll != null && Player.playingAll in files
    val total = memos.sumOf { it.durationMs }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(onClick = { open = !open }, shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val playing = all && !Player.paused
                    Surface(
                        onClick = { Player.playAll(ctx, memos) },
                        shape = CircleShape,
                        color = if (all) Brand.Coral else scheme.surfaceContainerHighest,
                        contentColor = if (all) Brand.Ink else scheme.onSurface,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play all", Modifier.size(22.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            androidx.compose.ui.text.buildAnnotatedString {
                                append("${memos.size} voice notes  ")
                                pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = MonoFont, color = scheme.onSurfaceVariant)); append(Fmt.duration(total)); pop()
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (loaded >= 0) "Playing ${loaded + 1} of ${memos.size}" else "Play all",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "memos")
                    Icon(
                        Icons.Rounded.ExpandMore, if (open) "Hide voice notes" else "Show voice notes",
                        Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = scheme.onSurfaceVariant,
                    )
                }
                // Folded, the one playing still shows how far it's got.
                if (!open && loaded >= 0) {
                    val wave = rememberWave(memos[loaded])
                    WaveBars(wave, progress = Player.progress, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp).height(24.dp))
                }
            }
        }
        if (open) MemoPlayers(memos, thoughts)
    }
}

/**
 * The log's memo chips (0.44): a little stack, in order, each with a play button, its waveform, its length and date.
 * Since 0.61 the actions sit behind one ⋯ (Transcribe or Transcribe again, and Delete), so Delete is never a tap
 * away from Transcribe. Without [onDelete] and [onTranscribe] there's no ⋯ at all. [busy] shows the transcribing
 * spinner in its place. [trailing] is anything else to put at the end.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MemoChip(
    m: Memo,
    onDelete: (() -> Unit)? = null,
    onTranscribe: (() -> Unit)? = null,
    transcribeEnabled: Boolean = true,
    busy: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var here by remember(m.file) { mutableStateOf(Store.memoFile(ctx, m).exists()) }
    val loaded = Player.playing == m.file
    val playing = loaded && !Player.paused
    val wave = rememberWave(m)
    var menu by remember { mutableStateOf(false) }
    // On the page, no box, its wave grey until it plays (1.1.0): coral is for the mic and what's playing.
    Box(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { play(ctx, nav, scope, m, here) { here = true } }, enabled = here || Drive.on) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = if (loaded) Brand.Coral else scheme.onSurface)
            }
            WaveBars(wave, progress = if (loaded) Player.progress else 0f, rest = scheme.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.weight(1f).height(26.dp))
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.duration(m.durationMs), style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp))
                Waves.day(m).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp), color = scheme.onSurfaceVariant) }
            }
            trailing()
            if (busy) {
                androidx.compose.material3.LoadingIndicator(Modifier.size(40.dp))
            } else if (onDelete != null || onTranscribe != null) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreHoriz, "Memo options") }
                    androidx.compose.material3.DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        if (onTranscribe != null) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (m.transcript.isNotBlank()) "Transcribe again" else "Transcribe") },
                                enabled = transcribeEnabled,
                                onClick = { menu = false; onTranscribe() },
                            )
                        }
                        if (onDelete != null) {
                            androidx.compose.material3.DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}
