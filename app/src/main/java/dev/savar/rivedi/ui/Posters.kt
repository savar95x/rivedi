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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.drawBehind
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Poster cache: a small copy kept on disk (0.94.48: the download shrunk to [STORED_PX] wide WebP, at most
 * [PosterDisk.CAP] in all), decoded at the size shown, kept in memory. `persist = false` (search results, story cards)
 * keeps the download in memory only, so the disk holds nothing but the shrunk copies.
 */
object Images {
    // Half the size of the app's own heap (1.1.0; an eighth before), 128 MB on most phones: about 130 grid posters stay
    // decoded, so going back to a grid finds it as it was. An eighth held some 30, a screen and what's loaded ahead of it,
    // and opening one film pushed the grid out. Bitmaps live outside the heap since Android 8, so this takes none of it;
    // [trim] gives most back when the app is left.
    private val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 2).coerceIn(64L shl 20, 160L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    /** The app is out of sight: keep a screenful, so coming back is still instant. */
    fun trim() = mem.trimToSize(32 shl 20)

    private val gate = Semaphore(4)
    private val failed = HashMap<String, Long>()
    private const val RETRY_MS = 10 * 60_000L

    /** The width a poster is kept at on disk (0.94.48), never upscaled. */
    const val STORED_PX = 600
    private const val WEBP_QUALITY = 80

    @Suppress("DEPRECATION")
    private val WEBP = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    private fun file(ctx: Context, url: String) = File(PosterDisk.dir(ctx), PosterDisk.name(url))

    // A poster swapped for a sharper copy on disk (hires v1, 1.0.3): posters on screen key on this and load again.
    private val revs = androidx.compose.runtime.mutableStateMapOf<String, Int>()
    fun revision(url: String): Int = revs[url] ?: 0

    /** Screenshot tests: no network. */
    @Volatile var offline = false

    /** Screenshot tests: a stand-in poster for the story card. */
    @Volatile var fake: ((String) -> Bitmap?)? = null

    /** No poster to wait for: none given, or it failed lately. The tile may show the title's name then. */
    fun missing(url: String): Boolean = url.isBlank() || offline && fake == null ||
        synchronized(failed) { failed[url]?.let { System.currentTimeMillis() - it < RETRY_MS } == true }

    fun cached(url: String, px: Int): Bitmap? = fake?.let { f -> if (url.isBlank()) null else f(url) } ?: mem.get("$url@$px")

    /**
     * The same poster already decoded at another width, the largest (0.94.81): a title page opened from a tile has its
     * picture from the first frame instead of a blank tile, while the sharp copy loads.
     */
    fun anySize(url: String): Bitmap? {
        if (url.isBlank()) return null
        val prefix = "$url@"
        return mem.snapshot().entries.filter { it.key.startsWith(prefix) }.maxByOrNull { it.value.width }?.value
    }

    /**
     * The poster at [px] wide. [persist] (the default): from the disk copy, else downloaded, shrunk and stored.
     * `false`: downloaded into memory only and decoded from the original (search results, story cards at 2000 px),
     * nothing written to disk.
     */
    suspend fun load(ctx: Context, url: String, px: Int, persist: Boolean = true): Bitmap? = withContext(Dispatchers.IO) {
        fake?.let { return@withContext it(url) }
        if (url.isBlank() || offline) return@withContext null
        val key = "$url@$px"
        mem.get(key)?.let { return@withContext it }
        val failedAt = synchronized(failed) { failed[url] }
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_MS) return@withContext null
        PosterDisk.ready(ctx)
        val f = file(ctx, url)
        val bmp = if (persist) stored(ctx, f, url, px) else fresh(ctx, f, url, px)
        synchronized(failed) { if (bmp == null) failed[url] = System.currentTimeMillis() else failed.remove(url) }
        if (bmp != null) mem.put(key, bmp)
        bmp
    }

    // One write per file at a time: a second load of the same poster waits, then reads what the first stored.
    private val writing = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    private suspend fun stored(ctx: Context, f: File, url: String, px: Int): Bitmap? =
        writing.getOrPut(f.name) { kotlinx.coroutines.sync.Mutex() }.withLock { storedLocked(ctx, f, url, px) }

    private suspend fun storedLocked(ctx: Context, f: File, url: String, px: Int): Bitmap? {
        if (f.exists() && f.length() > 0) {
            val hit = runCatching { decode(f, px) }.getOrNull()
            if (hit != null) {
                f.setLastModified(System.currentTimeMillis()) // recently used, for the LRU trim
                if (PosterDisk.needsRefresh(ctx, f) || HiresV1.wants(ctx, f.name, url)) refreshLater(ctx, f, url)
                return hit
            }
        }
        PosterDisk.remove(f)
        val raw = File(f.parentFile, f.name + ".raw")
        // Hires v1 (1.0.3): a film's poster from IMDb when it has one, else the URL itself.
        val hires = HiresV1.source(ctx, url, STORED_PX)
        val fromHires = hires != null && fetch { Http.download(hires, raw) } != null && raw.length() > 0
        if (!fromHires) fetch { Http.download(url, raw) }
        val ok = raw.exists() && runCatching { shrink(raw, f) }.getOrDefault(false)
        raw.delete()
        if (!ok) {
            f.delete()
            return null
        }
        if (fromHires || HiresV1.none(url)) HiresV1.fetched(ctx, f.name)
        PosterDisk.added(ctx, f)
        return runCatching { decode(f, px) }.getOrNull()
    }

    /**
     * The journal's posters not on this phone yet, stored quietly in the background, three at a time (1.1.0): after a
     * restore or a reinstall, a fast scroll of the Gallery was a wall of empty tiles, each downloaded only once
     * reached. On Wi-Fi only, never past the disk's target size, and stops when downloads keep failing. Nothing is
     * decoded into memory or counted as failed: a poster you reach still loads the usual way.
     */
    suspend fun keepAll(ctx: Context, urls: List<String>) = withContext(Dispatchers.IO) {
        if (offline || fake != null) return@withContext
        PosterDisk.ready(ctx)
        val todo = urls.filter { it.isNotBlank() }.distinct().filter { file(ctx, it).length() <= 0 }
        var bad = 0
        for (few in todo.chunked(3)) {
            if (bad >= 2 || !PosterDisk.hasRoom() || !Net.unmetered(ctx)) break
            val got = kotlinx.coroutines.coroutineScope {
                few.map { url -> async { stored(ctx, file(ctx, url), url, STORED_PX)?.recycle() != null } }.awaitAll()
            }
            bad = if (got.any { it }) 0 else bad + 1
        }
    }

    // Posters whose re-download is under way this run, so each starts once.
    private val refreshing = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /**
     * A small poster kept before 0.95.20 as a lossy WebP (most film posters: Wikipedia's are about 220 to 300 px):
     * the stored copy is shown now, and the original downloaded again in the background and kept as it is. Done
     * once per file; if the download fails, the old copy stays and it's tried again on a later run.
     */
    private fun refreshLater(ctx: Context, f: File, url: String) {
        if (!refreshing.add(f.name)) return
        val app = ctx.applicationContext
        Bg.scope.launch(Dispatchers.IO) {
            try {
                writing.getOrPut(f.name) { kotlinx.coroutines.sync.Mutex() }.withLock {
                    val small = PosterDisk.needsRefresh(app, f)
                    // Hires v1 (1.0.3): a film stored from Wikipedia is swapped for IMDb's copy once.
                    val hires = HiresV1.source(app, url, STORED_PX)
                    if (hires == null && HiresV1.none(url)) HiresV1.fetched(app, f.name)
                    if (hires == null && !small) return@withLock // IMDb not reached: the next run tries again
                    val raw = File(f.parentFile, f.name + ".raw")
                    val fromHires = hires != null && fetch { Http.download(hires, raw) } != null && raw.length() > 0
                    if (!fromHires) {
                        if (!small) return@withLock
                        fetch { Http.download(url, raw) }
                    }
                    val ok = raw.exists() && raw.length() > 0 && runCatching { shrink(raw, f, replace = true) }.getOrDefault(false)
                    raw.delete()
                    if (ok) {
                        PosterDisk.refreshed(app, f.name)
                        if (fromHires) HiresV1.fetched(app, f.name)
                        PosterDisk.resized(app)
                        val prefix = "$url@"
                        mem.snapshot().keys.filter { it.startsWith(prefix) }.forEach { mem.remove(it) }
                        blurs.snapshot().keys.filter { it.startsWith(prefix) }.forEach { blurs.remove(it) }
                        // Posters on screen load the new copy, keeping the old picture until it's ready.
                        withContext(Dispatchers.Main) { revs[url] = (revs[url] ?: 0) + 1 }
                    }
                }
            } finally {
                refreshing.remove(f.name)
            }
        }
    }

    private suspend fun fresh(ctx: Context, f: File, url: String, px: Int): Bitmap? {
        // Hires v1 (1.0.3): story cards and the like get IMDb's poster at up to 2000 px for a film.
        val hires = HiresV1.source(ctx, url, px.coerceIn(300, 2000))
        val bytes = hires?.let { h -> fetch { Http.bytes(h) } } ?: fetch { Http.bytes(url) }
        if (bytes != null) runCatching { decode(bytes, px) }.getOrNull()?.let { return it }
        // Offline or a hiccup: the stored copy, if there is one, beats no poster. Read only, nothing written.
        return if (f.exists() && f.length() > 0) runCatching { decode(f, px) }.getOrNull() else null
    }

    // Until when every poster download waits (0.94.49): set by a "slow down" reply (429 / 503) from the image host.
    @Volatile private var pausedUntil = 0L

    /**
     * One download, at most four at a time. Wikimedia answers an app that asks for many images quickly with 429
     * ("too many requests"): then every download pauses for the time it asks (or a few seconds) and this one tries
     * again, up to [TRIES] times, instead of counting the poster as failed for ten minutes (0.94.48's missing posters).
     */
    private suspend fun <T : Any> fetch(get: () -> T): T? {
        repeat(TRIES) { attempt ->
            val wait = pausedUntil - System.currentTimeMillis()
            if (wait > 0) kotlinx.coroutines.delay(wait)
            val r = gate.withPermit { runCatching { get() } }
            r.getOrNull()?.let { return it }
            val e = r.exceptionOrNull() as? HttpStatusException ?: return null
            if (e.code != 429 && e.code != 503) return null
            pausedUntil = maxOf(pausedUntil, System.currentTimeMillis() + backoffMs(e.retryAfter, attempt))
        }
        return null
    }

    private const val TRIES = 5

    /** Pure (tested): the wait after a slow-down reply: the host's Retry-After, else 2, 4, 8… s; 1 to 30 s. */
    internal fun backoffMs(retryAfter: Long?, attempt: Int): Long =
        ((retryAfter ?: (2L shl attempt.coerceIn(0, 4))) * 1000).coerceIn(1_000L, 30_000L)

    /**
     * The raw download → [dest]. Wider than [STORED_PX]: shrunk to [STORED_PX] wide WebP. No wider (0.95.20): the
     * download kept byte for byte, since a second lossy pass only softens a poster that's already small (Wikipedia's
     * film posters). [replace]: [dest] may already hold an older copy, swapped only once the new one is complete.
     */
    private fun shrink(raw: File, dest: File, replace: Boolean = false): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.absolutePath, bounds)
        if (bounds.outWidth <= 0) return false
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        val written = if (keepAsIs(bounds.outWidth)) {
            runCatching { raw.copyTo(tmp, overwrite = true); true }.getOrDefault(false)
        } else {
            val b = decodeWith(STORED_PX, slack = 1f) { o -> BitmapFactory.decodeFile(raw.absolutePath, o) } ?: return false
            try {
                tmp.outputStream().use { out -> b.compress(WEBP, WEBP_QUALITY, out) }
            } finally {
                b.recycle()
            }
        }
        if (!written || tmp.length() <= 0) {
            tmp.delete()
            return false
        }
        if (replace) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest.length() > 0
    }

    /** Pure (tested): a download this wide is stored as it came, not re-encoded (0.95.20). */
    internal fun keepAsIs(width: Int) = width in 1..STORED_PX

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

    private fun decode(f: File, px: Int): Bitmap? = decodeWith(px) { o -> BitmapFactory.decodeFile(f.absolutePath, o) }

    private fun decode(bytes: ByteArray, px: Int): Bitmap? = decodeWith(px) { o -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) }

    /** Decodes with the largest power-of-two subsampling that keeps the width at least [px]. */
    private inline fun decodeWith(px: Int, slack: Float = 1.05f, read: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= px) sample *= 2
        val b = read(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // Then to the tile's own width (0.90), filtered once from under twice the size, so the tile draws it about
        // 1:1 instead of the GPU squeezing a bigger copy each frame. No sharpening. Smaller ones stay as they are.
        if (px <= 0 || b.width <= px * slack) return b
        val s = Bitmap.createScaledBitmap(b, px, (b.height * px.toFloat() / b.width).roundToInt().coerceAtLeast(1), true)
        if (s !== b) b.recycle()
        return s
    }
}

/**
 * The poster files on disk, `cache/images/` (0.94.48): never more than [CAP]. After a write that passes it, the least
 * recently used files go until the folder is under [TARGET]: first those of no title in the journal (search leftovers,
 * old posters), then journal posters, oldest first. A running total (listed once per run) saves listing the folder on
 * every write; each trim lists it again, so the total can't drift far.
 */
internal object PosterDisk {
    const val CAP = 100_000_000L
    const val TARGET = 90_000_000L
    private const val PREFS = "posters"
    private const val MIGRATED = "webp_cache" // 0.94.48: the old raw downloads wiped once

    private val total = AtomicLong(-1) // -1: not listed yet this run
    private val trimming = AtomicBoolean(false)
    private val lock = Any()

    fun dir(ctx: Context) = File(ctx.cacheDir, "images").apply { mkdirs() }

    /** A poster URL's file, the name the cache has always used. */
    fun name(url: String) = "${url.hashCode().toUInt()}.img"

    /** Once a run, before the first read (on the IO thread): the one-time wipe, then the size of what's there. */
    fun ready(ctx: Context) {
        if (total.get() >= 0) return
        synchronized(lock) {
            if (total.get() >= 0) return
            val dir = dir(ctx)
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(MIGRATED, false)) {
                dir.listFiles()?.forEach { it.delete() }
                prefs.edit().putBoolean(MIGRATED, true).commit()
            }
            total.set(sizeOf(dir))
        }
    }

    private const val REFRESHED = "small_originals" // 0.95.20: small lossy copies downloaded again, by file name

    /**
     * A file kept before 0.95.20 that a second download would make sharper: a WebP narrower than [Images.STORED_PX]
     * (so the original was that small and got a lossy pass anyway), not yet downloaded again. Reads 12 bytes and
     * the image's size, no pixels.
     */
    fun needsRefresh(ctx: Context, f: File): Boolean {
        val done = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(REFRESHED, null)
        if (done?.contains(f.name) == true) return false
        val head = runCatching { f.inputStream().use { s -> ByteArray(12).also { b -> if (s.read(b) < 12) return false } } }.getOrNull() ?: return false
        if (!isWebp(head)) return false
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.absolutePath, o)
        return o.outWidth in 1 until Images.STORED_PX
    }

    /** Pure (tested): a RIFF … WEBP header. */
    fun isWebp(head: ByteArray): Boolean = head.size >= 12 &&
        String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP"

    fun refreshed(ctx: Context, name: String) = synchronized(lock) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = HashSet(prefs.getStringSet(REFRESHED, emptySet()).orEmpty())
        if (set.add(name)) prefs.edit().putStringSet(REFRESHED, set).apply()
    }

    /** After a file was swapped for one of another size: list the folder again. */
    fun resized(ctx: Context) = synchronized(lock) { total.set(sizeOf(dir(ctx))) }

    fun added(ctx: Context, f: File) {
        if (total.addAndGet(f.length()) <= CAP || !trimming.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        Bg.scope.launch(Dispatchers.IO) {
            try { trim(app) } finally { trimming.set(false) }
        }
    }

    /** Room for more without a trim soon after. */
    fun hasRoom(): Boolean = total.get() < TARGET

    fun remove(f: File) {
        if (!f.exists()) return
        val n = f.length()
        if (f.delete()) total.addAndGet(-n)
    }

    private fun trim(ctx: Context) {
        val dir = dir(ctx)
        val files = posters(dir).map { Entry(it.name, it.length(), it.lastModified()) }
        val journal = Store.titles.values.asSequence().filter { !it.deleted && it.poster.isNotBlank() }.map { name(it.poster) }.toSet()
        plan(files, journal, TARGET).forEach { File(dir, it).delete() }
        total.set(sizeOf(dir))
    }

    private fun posters(dir: File): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".img") }?.toList().orEmpty()

    private fun sizeOf(dir: File) = posters(dir).sumOf { it.length() }

    data class Entry(val name: String, val size: Long, val used: Long)

    /**
     * Pure (tested): the files to delete, in order, to bring the total down to [target] or less. Files not in
     * [journal] go first, then journal posters, each least recently [Entry.used] first. Nothing when already under.
     */
    fun plan(files: List<Entry>, journal: Set<String>, target: Long): List<String> {
        var left = files.sumOf { it.size }
        if (left <= target) return emptyList()
        val out = ArrayList<String>()
        for (e in files.sortedWith(compareBy<Entry>({ it.name in journal }, { it.used }))) {
            if (left <= target) break
            out += e.name
            left -= e.size
        }
        return out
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
internal fun rememberBlurred(url: String, width: Int, radius: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val rev = Images.revision(url)
    val image by produceState(Images.cachedBlur(url, width, radius)?.asImageBitmap(), url, width, radius, rev) {
        // Same rule as [rememberImage]: keep the wrapper it started with, or Crossfade dips the backdrop.
        val hit = Images.cachedBlur(url, width, radius) ?: if (!inPreview && url.isNotBlank()) Images.blurred(ctx, url, width, radius) else null
        if (value?.asAndroidBitmap() !== hit) value = hit?.asImageBitmap()
    }
    return image
}

@Composable
private fun rememberImage(url: String, px: Int, persist: Boolean = true): ImageBitmap? {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    // A cached poster must reach the tile as the SAME ImageBitmap it started with (0.94.23): a fresh wrapper of the
    // same bitmap is a new state to Crossfade, which then fades the poster out and back in over itself, and the
    // tile's dark background shows through mid-fade (the long-press flicker: the lifted copy is a new Poster).
    // Not cached at this width: the same poster at another width stands in until the sharp copy is ready (0.94.81).
    val rev = Images.revision(url)
    val image by produceState((Images.cached(url, px) ?: Images.anySize(url))?.asImageBitmap(), url, px, persist, rev) {
        val hit = Images.cached(url, px) ?: if (!inPreview && url.isNotBlank()) Images.load(ctx, url, px, persist) else null
        if (value?.asAndroidBitmap() !== hit) value = hit?.asImageBitmap()
    }
    return image
}

/**
 * 2:3 poster with rounded corners. While it loads, a plain tonal tile (0.81: no name flashing up first), and the
 * picture fades in; a tile with the title's name only when there's no poster to wait for.
 */
@Composable
/**
 * [persist] = false: kept in memory only, never on disk (search results, 0.94.48).
 */
fun Poster(
    title: Title?,
    width: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    showName: Boolean = true,
    persist: Boolean = true,
    /** The width the picture is loaded at, if not [width] (0.95.11: a lifted Gallery poster, laid out as it grows). */
    loadWidth: Dp = width,
    /** An outline drawn over the picture (a lifted Gallery poster's cream edge, the title page's thin highlight). */
    edge: androidx.compose.foundation.BorderStroke? = null,
) {
    val height = width * 1.5f
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { loadWidth.roundToPx() }
    val url = title?.poster.orEmpty()
    key(url) {
        val img = rememberImage(url, px, persist)
        val shape = RoundedCornerShape(corner)
        Box(
            modifier.size(width, height).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .then(if (edge != null) Modifier.border(edge, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            // Fades only from the empty tile to a picture (0.94.81): the stand-in giving way to the sharp copy is
            // the same picture, so it swaps in place (a cross-fade there dimmed the poster mid-way).
            Crossfade(img != null, label = "poster") { has ->
                val b = img
                if (has && b != null) {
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
 * Your best films building up to the first of [titles]: each a little larger and brighter than the one behind it, the
 * first in front at the right. One picture, not a row of films to press: the card it sits on is what opens. [ground] is
 * the colour behind it, drawn round each poster so the edges read; [shows] is how much of each the next leaves uncovered.
 */
@Composable
fun PosterStack(titles: List<Title>, front: Dp, shows: Dp, ground: androidx.compose.ui.graphics.Color, corner: Dp = 10.dp) {
    val back = titles.lastIndex
    if (back < 0) return
    Box(Modifier.size(front + shows * back, front * 1.5f)) {
        for (k in back downTo 0) {
            var w = front
            repeat(k) { w *= 0.88f }
            Box(Modifier.align(Alignment.BottomStart).offset(x = shows * (back - k))) {
                Poster(titles[k], w, corner = corner, showName = false, edge = androidx.compose.foundation.BorderStroke(1.5.dp, ground))
                if (k > 0) Box(Modifier.size(w, w * 1.5f).clip(RoundedCornerShape(corner)).background(ground.copy(alpha = 0.18f * k)))
            }
        }
    }
}

/**
 * Up to three films held like a hand of cards: each turned about one point under them, the first of [titles] on top at
 * the right. Two lean apart evenly and one stands straight, so any number looks meant. Always the same size.
 */
@Composable
fun PosterFan(titles: List<Title>, width: Dp, ground: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val hand = titles.take(3).reversed()
    Box(modifier.size(width * 1.9f, width * 1.66f), contentAlignment = Alignment.Center) {
        hand.forEachIndexed { k, t ->
            val turn = (k - (hand.size - 1) / 2f) * 14f
            Box(Modifier.graphicsLayer { rotationZ = turn; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1.25f) }) {
                Poster(t, width, corner = 5.dp, showName = false, edge = androidx.compose.foundation.BorderStroke(1.dp, ground))
                val behind = hand.lastIndex - k
                if (behind > 0) Box(Modifier.size(width, width * 1.5f).clip(RoundedCornerShape(5.dp)).background(ground.copy(alpha = 0.16f * behind)))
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
 * **Pinch to zoom (0.95.19, the owner's ask):** two fingers anywhere zoom it up to [ZOOM_MAX]×, around the point
 * between them, even a small poster that goes soft; while zoomed, one finger pans it, held so its edges never come
 * inside the screen's (centred on an axis where it's still smaller than the screen). A tap still closes it, zoomed or
 * not; a pinch or a pan never does. Corners stay 16 dp on screen at any zoom.
 */
@Composable
fun PosterViewer(title: Title, onDismiss: () -> Unit) {
    // Fades in, and out again before it goes (1.0.8; it used to spring up and then vanish in one frame).
    val fade = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch { fade.animateTo(0f, androidx.compose.animation.core.tween(160)); onDismiss() }
    }
    androidx.compose.ui.window.Dialog({ close() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.runtime.LaunchedEffect(Unit) { fade.animateTo(1f, androidx.compose.animation.core.tween(160)) }
        var zoom by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
        var pan by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f * fade.value)) }
                .clickable(interactionSource = null, indication = null) { close() },
            contentAlignment = Alignment.Center,
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            // Decoded at about the screen's width at most: the real pixels of any poster smaller than that.
            val img = key(title.poster) { rememberImage(title.poster, with(density) { maxWidth.roundToPx() }) }
            if (img != null) {
                val natural = with(density) { (img.width * 2.5f).toDp() }
                val w = natural.coerceIn(160.dp, maxWidth * 0.86f)
                val h = w * img.height / img.width
                val box = with(density) { androidx.compose.ui.geometry.Size(maxWidth.toPx(), maxHeight.toPx()) }
                val drawn = with(density) { androidx.compose.ui.geometry.Size(w.toPx(), h.toPx()) }
                Box(
                    Modifier.fillMaxSize().pointerInput(box, drawn) {
                        pinchAndPan(
                            zoom = { zoom },
                            onChange = { centroid, k, move ->
                                val z = (zoom * k).coerceIn(1f, ZOOM_MAX)
                                val f = z / zoom
                                val c = centroid - androidx.compose.ui.geometry.Offset(box.width / 2, box.height / 2)
                                // The point between the fingers stays under them; then the finger's move.
                                val next = c - (c - pan) * f + move
                                zoom = z
                                pan = clampPan(next, drawn, box, z)
                            },
                        )
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        img,
                        contentDescription = title.name + " poster",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(w, h)
                            .graphicsLayer {
                                scaleX = zoom; scaleY = zoom
                                translationX = pan.x; translationY = pan.y
                                alpha = fade.value
                            }
                            .clip(RoundedCornerShape(16.dp / zoom)),
                    )
                }
            }
        }
    }
}

/** How far the poster viewer zooms in (0.95.19). */
internal const val ZOOM_MAX = 5f

/**
 * Where a poster of [size], zoomed [z]× about its centre, may sit, given as its centre's offset from the [box]'s
 * centre: its edges never come inside the box's, and on an axis where it's smaller than the box it stays centred.
 */
internal fun clampPan(pan: androidx.compose.ui.geometry.Offset, size: androidx.compose.ui.geometry.Size, box: androidx.compose.ui.geometry.Size, z: Float): androidx.compose.ui.geometry.Offset {
    val x = ((size.width * z - box.width) / 2).coerceAtLeast(0f)
    val y = ((size.height * z - box.height) / 2).coerceAtLeast(0f)
    return androidx.compose.ui.geometry.Offset(pan.x.coerceIn(-x, x), pan.y.coerceIn(-y, y))
}

/**
 * Two fingers zoom (with their pan), one finger pans only while [zoom] is above 1, so a tap or a drag at 1× is left
 * for the layer's own tap-to-close. Like `detectTransformGestures`, nothing moves until the fingers pass the touch
 * slop; from then on the gesture's changes are consumed, which keeps the tap from firing when the fingers lift.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.pinchAndPan(
    zoom: () -> Float,
    onChange: (centroid: androidx.compose.ui.geometry.Offset, zoomChange: Float, pan: androidx.compose.ui.geometry.Offset) -> Unit,
) = awaitEachGesture {
    var past = false
    var zoomSum = 1f
    var panSum = androidx.compose.ui.geometry.Offset.Zero
    val slop = viewConfiguration.touchSlop
    awaitFirstDown(requireUnconsumed = false)
    do {
        val event = awaitPointerEvent()
        if (event.changes.any { it.isConsumed }) break
        val pressed = event.changes.count { it.pressed }
        val k = event.calculateZoom()
        val move = event.calculatePan()
        val two = pressed >= 2
        if (!two && zoom() <= 1f) continue
        if (!past) {
            zoomSum *= k
            panSum += move
            val centroidSize = event.calculateCentroidSize(useCurrent = false)
            val zoomMotion = kotlin.math.abs(1 - zoomSum) * centroidSize
            past = zoomMotion > slop || panSum.getDistance() > slop
        }
        if (past) {
            val centroid = event.calculateCentroid(useCurrent = false)
            if (k != 1f || move != androidx.compose.ui.geometry.Offset.Zero) onChange(centroid, if (two) k else 1f, move)
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
    } while (event.changes.any { it.pressed })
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

