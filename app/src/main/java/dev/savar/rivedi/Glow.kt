package dev.savar.rivedi

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "A dark cinema, and the films are the light" (0.50). A few colours pulled once from each poster ([Glow.of], AndroidX
 * Palette), stored on the title ([Title.glow], with [Title.glowOf] = the poster they came from) so a page opens already
 * lit, then drawn as a soft gradient from the film's colour into the page ([FilmGlow]): subtle, never a colour wash,
 * text always on the plain page or a card. Only where one film is the subject: its title page, its log and recording,
 * Tonight's spotlight, an insight about one film. Lists stay neutral.
 */
object Glow {
    /** The poster's colours, most characteristic first: up to two, as ARGB. Pure, from a small bitmap. */
    fun of(b: Bitmap): List<Int> {
        val p = Palette.from(b).maximumColorCount(16).generate()
        fun sat(s: Palette.Swatch) = s.hsl[1]
        val dominant = p.dominantSwatch
        // The dominant colour when it has some colour in it; else the liveliest one the poster has.
        val main = listOfNotNull(dominant?.takeIf { sat(it) > 0.2f }, p.vibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, dominant)
            .firstOrNull() ?: return emptyList()
        val second = listOfNotNull(p.vibrantSwatch, p.lightVibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, p.darkMutedSwatch)
            .firstOrNull { far(it.rgb, main.rgb) }
        return listOfNotNull(main.rgb, second?.rgb)
    }

    private fun far(a: Int, b: Int): Boolean {
        val x = FloatArray(3); val y = FloatArray(3)
        ColorUtils.colorToHSL(a, x); ColorUtils.colorToHSL(b, y)
        val dh = minOf(kotlin.math.abs(x[0] - y[0]), 360 - kotlin.math.abs(x[0] - y[0]))
        return dh > 25 || kotlin.math.abs(x[2] - y[2]) > 0.2f
    }

    /** A poster colour made fit to glow: bright enough to read as light on ink, never neon. Grey posters glow grey. */
    fun tone(argb: Int): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(argb, hsl)
        hsl[1] = hsl[1].coerceAtMost(0.7f)
        hsl[2] = hsl[2].coerceIn(0.38f, 0.58f)
        return Color(ColorUtils.HSLToColor(hsl))
    }

    /** The stored colours if they belong to the current poster. */
    fun stored(t: Title?): List<Int> = t?.takeIf { it.poster.isNotBlank() && it.glowOf == it.poster }?.glow.orEmpty()

    /** Screenshot tests: worked out on the spot from the stand-in poster. */
    private val sync = HashMap<String, List<Int>>()
    fun now(t: Title?): List<Int> {
        if (t == null || t.poster.isBlank()) return emptyList()
        stored(t).takeIf { it.isNotEmpty() }?.let { return it }
        val fake = Images.fake ?: return emptyList()
        return synchronized(sync) { sync.getOrPut(t.poster) { fake(t.poster)?.let(::of).orEmpty() } }
    }

    /** Works out and stores a title's colours if it has none for its poster yet. Off the main thread. */
    suspend fun ensure(ctx: Context, t: Title) {
        if (t.poster.isBlank() || t.glowOf == t.poster || Images.fake != null) return
        val bmp = Images.load(ctx, t.poster, 96) ?: return
        val colors = withContext(Dispatchers.Default) { runCatching { of(bmp) }.getOrDefault(emptyList()) }
        if (colors.isEmpty()) return
        withContext(Dispatchers.Main) { Store.setGlow(t.id, colors, t.poster) }
    }

    /** Once per app start: every title with a poster gets its colours, a few at a time, so pages open already lit. */
    suspend fun sweep(ctx: Context) {
        Store.titles.values.filter { !it.deleted && it.poster.isNotBlank() && it.glowOf != it.poster }.forEach { ensure(ctx, it) }
    }
}

/** The glow's strength at its brightest, on ink. */
const val GLOW_DARK = 0.26f

/** The film's glow colours, toned to glow on ink; empty until known (then [FilmGlow] fades in, the page never shifts). */
@Composable
fun rememberGlow(t: Title?): List<Color> {
    val ctx = LocalContext.current
    val preview = LocalInspectionMode.current
    val raw = Glow.now(t)
    if (raw.isEmpty() && t != null && !preview) LaunchedEffect(t.id, t.poster) { Glow.ensure(ctx, t) }
    return raw.map { Glow.tone(it) }
}

/**
 * The glow, drawn behind a page or a card: the film's colour from the top, fading into the page by [reach] of the
 * height (then holding at [floor] of its strength, for a page lit faintly all the way down), and its second colour
 * from the top right. Only gradients, so it costs nothing per frame.
 */
@Composable
fun FilmGlow(colors: List<Color>, modifier: Modifier = Modifier, strength: Float = 1f, reach: Float = 0.7f, floor: Float = 0f) {
    val shown by animateFloatAsState(if (colors.isEmpty()) 0f else 1f, tween(450), label = "glow")
    val a = GLOW_DARK * strength
    val main = colors.firstOrNull() ?: Color.Transparent
    val second = colors.getOrNull(1) ?: main
    Box(modifier.drawBehind { if (shown > 0f) drawGlow(main, second, a * shown, reach, floor) })
}

/** The same, as a modifier: the glow drawn behind whatever this modifies, fixed to its bounds (a list scrolls over it). */
@Composable
fun Modifier.filmGlow(colors: List<Color>, strength: Float = 1f, reach: Float = 0.7f, floor: Float = 0f): Modifier {
    val shown by animateFloatAsState(if (colors.isEmpty()) 0f else 1f, tween(450), label = "glow")
    val a = GLOW_DARK * strength
    val main = colors.firstOrNull() ?: Color.Transparent
    val second = colors.getOrNull(1) ?: main
    return drawBehind { if (shown > 0f) drawGlow(main, second, a * shown, reach, floor) }
}

/**
 * The glow for a page that scrolls (0.51, the title page): drawn from the top of the list's first item (the header)
 * and moving with it, fading out before the header's end, so it scrolls away with the poster instead of sitting still
 * behind the page.
 */
@Composable
fun Modifier.scrollingGlow(colors: List<Color>, list: androidx.compose.foundation.lazy.LazyListState, strength: Float = 1f): Modifier {
    val shown by animateFloatAsState(if (colors.isEmpty()) 0f else 1f, tween(450), label = "glow")
    val a = GLOW_DARK * strength
    val main = colors.firstOrNull() ?: Color.Transparent
    val second = colors.getOrNull(1) ?: main
    return drawBehind {
        if (shown <= 0f) return@drawBehind
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@drawBehind
        if (first.index != 0) return@drawBehind
        val top = first.offset.toFloat()
        // As tall as the header plus a little, fading to nothing by then: once the header has gone, so has the glow.
        val h = first.size * 1.15f
        translate(top = top) {
            drawRect(
                Brush.verticalGradient(
                    0f to main.copy(alpha = a * shown),
                    0.5f to main.copy(alpha = a * shown * 0.6f),
                    1f to Color.Transparent,
                    endY = h,
                ),
                size = androidx.compose.ui.geometry.Size(size.width, h),
            )
            drawRect(
                Brush.radialGradient(
                    0f to second.copy(alpha = a * shown * 0.6f),
                    1f to Color.Transparent,
                    center = Offset(size.width, 0f),
                    radius = size.width * 0.9f,
                ),
                size = androidx.compose.ui.geometry.Size(size.width, h),
            )
        }
    }
}

/**
 * The same for a plain scrolling column (0.59, the log): drawn behind the page from its top, moving up as [scroll]
 * scrolls, and gone within about a screen. No floor: what's below sits on the plain page.
 */
@Composable
fun Modifier.scrollingGlow(colors: List<Color>, scroll: androidx.compose.foundation.ScrollState, strength: Float = 1f): Modifier {
    val shown by animateFloatAsState(if (colors.isEmpty()) 0f else 1f, tween(450), label = "glow")
    val a = GLOW_DARK * strength
    val main = colors.firstOrNull() ?: Color.Transparent
    val second = colors.getOrNull(1) ?: main
    return drawBehind {
        if (shown <= 0f) return@drawBehind
        val h = size.height * 0.9f
        val top = -scroll.value.toFloat()
        if (top + h <= 0f) return@drawBehind
        translate(top = top) { glowBand(main, second, a * shown, h) }
    }
}

/** The glow as a band [h] tall from the top, fading to nothing by its end. */
internal fun DrawScope.glowBand(main: Color, second: Color, alpha: Float, h: Float) {
    drawRect(
        Brush.verticalGradient(
            0f to main.copy(alpha = alpha),
            0.5f to main.copy(alpha = alpha * 0.6f),
            1f to Color.Transparent,
            endY = h,
        ),
        size = androidx.compose.ui.geometry.Size(size.width, h),
    )
    drawRect(
        Brush.radialGradient(
            0f to second.copy(alpha = alpha * 0.6f),
            1f to Color.Transparent,
            center = Offset(size.width, 0f),
            radius = size.width * 0.9f,
        ),
        size = androidx.compose.ui.geometry.Size(size.width, h),
    )
}

/** The glow's gradients, for callers that change colour every frame (Tonight's swipe). */
fun DrawScope.drawGlow(main: Color, second: Color, alpha: Float, reach: Float = 0.7f, floor: Float = 0f) {
    if (alpha <= 0f) return
    drawRect(
        Brush.verticalGradient(
            0f to main.copy(alpha = alpha),
            reach * 0.45f to main.copy(alpha = alpha * (0.55f + floor * 0.45f)),
            reach to main.copy(alpha = alpha * floor),
            1f to main.copy(alpha = alpha * floor * 0.6f),
        ),
    )
    drawRect(
        Brush.radialGradient(
            0f to second.copy(alpha = alpha * 0.6f),
            1f to Color.Transparent,
            center = Offset(size.width, 0f),
            radius = size.width * 0.9f,
        ),
    )
}

/** Between two films' glows, for a swipe part-way from one to the next. */
fun mixGlow(a: List<Color>, b: List<Color>, f: Float): Pair<Color, Color> {
    val a0 = a.firstOrNull() ?: Color.Transparent; val a1 = a.getOrNull(1) ?: a0
    val b0 = b.firstOrNull() ?: Color.Transparent; val b1 = b.getOrNull(1) ?: b0
    return lerp(a0, b0, f) to lerp(a1, b1, f)
}
