@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlin.math.roundToInt
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import java.io.File

/** Poster cache: downloaded once to disk, decoded at the size shown, kept in memory. */
object Images {
    // An eighth of the app's memory (0.81; 24 MB before), so a screen or two of grid posters stay decoded.
    private val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).coerceIn(24L shl 20, 128L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(4)
    private val failed = HashMap<String, Long>()
    private const val RETRY_MS = 10 * 60_000L

    private fun file(ctx: Context, url: String) = File(File(ctx.cacheDir, "images").apply { mkdirs() }, "${url.hashCode().toUInt()}.img")

    /** Screenshot tests: no network. */
    @Volatile var offline = false

    /** Screenshot tests: a stand-in poster for the story card. */
    @Volatile var fake: ((String) -> Bitmap?)? = null

    /** No poster to wait for: none given, or it failed lately. The tile may show the title's name then. */
    fun missing(url: String): Boolean = url.isBlank() || offline && fake == null ||
        synchronized(failed) { failed[url]?.let { System.currentTimeMillis() - it < RETRY_MS } == true }

    fun cached(url: String, px: Int): Bitmap? = fake?.let { f -> if (url.isBlank()) null else f(url) } ?: mem.get("$url@$px")

    suspend fun load(ctx: Context, url: String, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        fake?.let { return@withContext it(url) }
        if (url.isBlank() || offline) return@withContext null
        val key = "$url@$px"
        mem.get(key)?.let { return@withContext it }
        val failedAt = synchronized(failed) { failed[url] }
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_MS) return@withContext null
        val f = file(ctx, url)
        var bmp = if (f.exists() && f.length() > 0) runCatching { decode(f, px) }.getOrNull() else null
        if (bmp == null) {
            f.delete()
            gate.withPermit { runCatching { Http.download(url, f) } }
            bmp = runCatching { decode(f, px) }.getOrNull()
            if (bmp == null) f.delete()
        }
        synchronized(failed) { if (bmp == null) failed[url] = System.currentTimeMillis() else failed.remove(url) }
        if (bmp != null) mem.put(key, bmp)
        bmp
    }

    private val blurs = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /**
     * Blurs are worked out once, off the main thread, on a small copy of the poster, and cached (0.49): drawing is then
     * just a scaled bitmap, which costs nothing per frame, so a backdrop never drops a frame at 120 Hz (a live
     * RenderEffect blur is redone whenever anything over it redraws, as the recording view does every frame).
     * Works on every Android version, not just 12+. [width] and [radius] are in screen pixels.
     */
    private fun blurPlan(width: Int, radius: Int): Pair<Int, Int> {
        val scale = minOf(1f, 8f / radius.coerceAtLeast(1))
        return maxOf(16, (width * scale).toInt()) to maxOf(1, Math.round(radius * scale))
    }

    fun cachedBlur(url: String, width: Int, radius: Int): Bitmap? {
        val (w, r) = blurPlan(width, radius)
        val key = "$url@$w#$r"
        blurs.get(key)?.let { return it }
        // Screenshot tests: the stand-in poster, blurred on the spot so the shot shows it.
        val f = fake ?: return null
        if (url.isBlank()) return null
        return f(url)?.let { Blur.of(it, w, r) }?.also { blurs.put(key, it) }
    }

    suspend fun blurred(ctx: Context, url: String, width: Int, radius: Int): Bitmap? {
        cachedBlur(url, width, radius)?.let { return it }
        val (w, r) = blurPlan(width, radius)
        val src = load(ctx, url, w) ?: return null
        return withContext(Dispatchers.Default) { Blur.of(src, w, r) }.also { blurs.put("$url@$w#$r", it) }
    }

    /** Decodes with the largest power-of-two subsampling that keeps the width at least [px]. */
    private fun decode(f: File, px: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= px) sample *= 2
        val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // Then to the tile's own width (0.90), filtered once from under twice the size, so the tile draws it about
        // 1:1 instead of the GPU squeezing a bigger copy each frame. No sharpening. Smaller ones stay as they are.
        if (px <= 0 || b.width <= px * 1.05f) return b
        val s = Bitmap.createScaledBitmap(b, px, (b.height * px.toFloat() / b.width).roundToInt().coerceAtLeast(1), true)
        if (s !== b) b.recycle()
        return s
    }
}

/** A three-pass box blur (close to a Gaussian of sigma ≈ radius), edges clamped. Pure, on a small bitmap. */
internal object Blur {
    fun of(src: Bitmap, width: Int, radius: Int): Bitmap {
        val w = width.coerceAtLeast(1)
        val h = maxOf(1, Math.round(src.height.toFloat() * w / src.width))
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            pass(px, tmp, w, h, radius, horizontal = true)
            pass(tmp, px, w, h, radius, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun at(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) src[line * w + c] else src[c * w + line]
            }
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val c = at(i)
                a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            for (i in 0 until len) {
                val out = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
                val add = at(i + r + 1)
                val sub = at(i - r)
                a += (add ushr 24) - (sub ushr 24)
                rr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                b += (add and 0xFF) - (sub and 0xFF)
            }
        }
    }
}

@Composable
private fun rememberBlurred(url: String, width: Int, radius: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val image by produceState(Images.cachedBlur(url, width, radius)?.asImageBitmap(), url, width, radius) {
        // Same rule as [rememberImage]: keep the wrapper it started with, or Crossfade dips the backdrop.
        val hit = Images.cachedBlur(url, width, radius) ?: if (!inPreview && url.isNotBlank()) Images.blurred(ctx, url, width, radius) else null
        if (value?.asAndroidBitmap() !== hit) value = hit?.asImageBitmap()
    }
    return image
}

@Composable
private fun rememberImage(url: String, px: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    // A cached poster must reach the tile as the SAME ImageBitmap it started with (0.94.23): a fresh wrapper of the
    // same bitmap is a new state to Crossfade, which then fades the poster out and back in over itself, and the
    // tile's dark background shows through mid-fade (the long-press flicker: the lifted copy is a new Poster).
    val image by produceState(Images.cached(url, px)?.asImageBitmap(), url, px) {
        val hit = Images.cached(url, px) ?: if (!inPreview && url.isNotBlank()) Images.load(ctx, url, px) else null
        if (value?.asAndroidBitmap() !== hit) value = hit?.asImageBitmap()
    }
    return image
}

/**
 * 2:3 poster with rounded corners. While it loads, a plain tonal tile (0.81: no name flashing up first), and the
 * picture fades in; a tile with the title's name only when there's no poster to wait for.
 */
@Composable
/** [shared]: a key for the poster-to-page transition (see Shared.kt); null when this poster doesn't open a page. */
fun Poster(title: Title?, width: Dp, modifier: Modifier = Modifier, corner: Dp = 10.dp, showName: Boolean = true, shared: String? = null) {
    val height = width * 1.5f
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { width.roundToPx() }
    val url = title?.poster.orEmpty()
    key(url) {
        val img = rememberImage(url, px)
        Box(
            modifier.posterShared(shared).size(width, height).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(img, label = "poster") { b ->
                if (b != null) {
                    Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (!Images.missing(url)) {
                            // Loading: nothing but the tile.
                        } else if (showName && width >= 72.dp && title != null) {
                            Text(
                                title.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                modifier = Modifier.padding(8.dp),
                            )
                        } else {
                            Icon(
                                if (title?.kind == Kind.TV) Icons.Rounded.Tv else Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The poster at the full width of the screen, cropped from the top, for the title page's header. Loaded at that
 * width (the cache keeps a copy per size). With [blur], a pre-blurred cached copy (see [Images.blurred]). Until it
 * arrives, a plain block ([placeholder]) or nothing.
 */
@Composable
fun PosterBackdrop(title: Title, modifier: Modifier = Modifier, blur: Dp = 0.dp, placeholder: Boolean = true) {
    val base = if (placeholder) modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else modifier
    androidx.compose.foundation.layout.BoxWithConstraints(base) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val px = with(density) { maxWidth.roundToPx() }
        val r = with(density) { blur.roundToPx() }
        key(title.poster) {
            val img = if (r > 0) rememberBlurred(title.poster, px, r) else rememberImage(title.poster, px)
            Crossfade(img, label = "backdrop", modifier = Modifier.fillMaxSize()) { b ->
                if (b != null) {
                    Image(b, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * The poster on its own, sharp: tap the title page's header. Shown no bigger than 2.5× its real pixels (and never
 * wider than the screen allows), so a small Wikipedia poster comes up small and clean instead of big and soft. A
 * plain full-screen layer, not a sheet; a tap anywhere or Back closes it.
 */
@Composable
fun PosterViewer(title: Title, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
        val grow by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0.9f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 400f), label = "grow")
        val fade by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, label = "fade")
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f * fade))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            // Decoded at about the screen's width at most: the real pixels of any poster smaller than that.
            val img = key(title.poster) { rememberImage(title.poster, with(density) { maxWidth.roundToPx() }) }
            if (img != null) {
                val natural = with(density) { (img.width * 2.5f).toDp() }
                val w = natural.coerceIn(160.dp, maxWidth * 0.86f)
                Image(
                    img,
                    contentDescription = title.name + " poster",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(w, w * img.height / img.width)
                        .graphicsLayer { scaleX = grow; scaleY = grow; alpha = fade }
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
        }
    }
}

/**
 * Loads the posters a screen or so ahead of a poster grid (0.81, the owner saw blank tiles while scrolling): from about
 * where the list is, the next [ahead] titles, at the size the grid draws them, into the memory and disk caches.
 * [titles] are in the grid's order; the list's position is mapped onto them by proportion, which is near enough.
 */
@Composable
internal fun PrefetchPosters(state: androidx.compose.foundation.lazy.LazyListState, titles: List<Title>, cellWidth: Dp, ahead: Int = 30) {
    val ctx = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { cellWidth.roundToPx() }
    if (LocalInspectionMode.current || titles.isEmpty() || px <= 0) return
    androidx.compose.runtime.LaunchedEffect(state, titles, px) {
        androidx.compose.runtime.snapshotFlow {
            val i = state.layoutInfo
            val last = i.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (i.totalItemsCount == 0) 0 else (last.toLong() * titles.size / i.totalItemsCount).toInt()
        }.collectLatest { at ->
            kotlinx.coroutines.delay(120)
            titles.subList(at.coerceIn(0, titles.size), (at + ahead).coerceAtMost(titles.size)).forEach { t ->
                val url = t.poster.orEmpty()
                if (url.isNotBlank() && Images.cached(url, px) == null) Images.load(ctx, url, px)
            }
        }
    }
}

