package dev.savar.rivedi

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Old memos moved to today's format (0.94.50, the owner's ask): memos recorded before 0.8 are AAC in .m4a, about
 * twice the size of today's 16 kbps Opus .ogg. Once per start (force migration v1, 0.94.56: also the ones only in
 * Google Drive, downloaded first, with [MigrationBanner] showing progress), each such memo is decoded and encoded
 * again as Opus into its twin `<same name>.ogg`; the new file is decoded back and must last as long as the old one
 * before it is kept. The watch then points at the twin (no other field changes: wave, transcript, length and date
 * stay), and only then is the .m4a deleted here. Drive uploads the twin at the next sync and deletes the .m4a in the
 * same sync once the twin is there (Drive.kt, 0.94.52), never before. A memo that fails is remembered and left alone.
 *
 * The rule "an .m4a whose .ogg twin exists is the twin" ([upgrade], [tidy]) is applied wherever memos come in
 * (load, save, merge), so a log opened before a memo was moved, or a copy from another phone, never brings the .m4a
 * back. Remove this file once the owner's memos are all .ogg (he asked to drop it in a later version).
 */
object OldMemos {
    internal fun twin(name: String) = name.substringBeforeLast('.') + ".ogg"
    private fun old(name: String) = name.endsWith(".m4a")

    /** [m] with its file moved to its twin when the twin exists ([has]). */
    internal fun upgrade(m: Memo, has: (String) -> Boolean): Memo =
        if (old(m.file) && has(twin(m.file))) m.copy(file = twin(m.file)) else m

    /** [memos] with moved files followed, and no .m4a kept beside its own twin (two copies of one memo). */
    internal fun tidy(memos: List<Memo>, has: (String) -> Boolean): List<Memo> {
        val up = memos.map { upgrade(it, has) }
        val names = up.map { it.file }.toSet()
        return up.filterNot { old(it.file) && twin(it.file) in names }.distinctBy { it.file }
    }

    /** True when a twin is on this phone. */
    internal fun onPhone(ctx: Context): (String) -> Boolean {
        val dir = Store.memoDir(ctx)
        return { name -> File(dir, name).let { it.isFile && it.length() > 0 } }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("old_memos", Context.MODE_PRIVATE)

    /** Where the new files stand in Google Drive after a run. */
    enum class InDrive { OFF, UPLOADED, LATER }

    /** What a run did: moved, space saved, failed, not on this phone (nor in Drive), and Drive. */
    data class Report(val moved: Int, val saved: Long, val failed: Int, val elsewhere: Int, val drive: InDrive = InDrive.OFF)

    // Force migration v1 (0.94.56, the owner's ask): the big banner at the top follows these.
    enum class Phase { IDLE, RUNNING, DONE }
    var phase by mutableStateOf(Phase.IDLE); private set
    var step by mutableStateOf(""); private set
    var done by mutableIntStateOf(0); private set
    var total by mutableIntStateOf(0); private set
    var result by mutableStateOf(""); private set

    fun close() { phase = Phase.IDLE }

    /**
     * Force migration v1: every old memo, also the ones only in Drive (downloaded first), is converted, the journal
     * follows, and Drive gets the new files (and drops the old ones) before the banner says it's done. Call off the
     * main thread, once per start.
     */
    private val started = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun force(ctx: Context) {
        if (!started.compareAndSet(false, true)) return // once per run, also when the screen is recreated
        if (Recorder.extension != "ogg") return // no Opus encoder: nothing to move to
        val dir = Store.memoDir(ctx)
        val failed = prefs(ctx).getStringSet("failed", emptySet()) ?: emptySet()
        val olds = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos } }.filter { old(it.file) }.distinctBy { it.file }
        val todo = olds.filter { it.file !in failed && !File(dir, twin(it.file)).let { t -> t.isFile && t.length() > 0 } }
        val twins = olds.any { File(dir, twin(it.file)).let { t -> t.isFile && t.length() > 0 } }
        var moved = 0
        var saved = 0L
        var fails = olds.count { it.file in failed }
        var elsewhere = 0
        val newFiles = ArrayList<String>()
        if (todo.isNotEmpty()) withContext(Dispatchers.Main) { total = todo.size; done = 0; step = "Getting ready"; phase = Phase.RUNNING }
        todo.forEachIndexed { i, m ->
            val src = File(dir, m.file)
            val dest = File(dir, twin(m.file))
            val n = "memo ${i + 1} of ${todo.size}"
            if (!src.isFile || src.length() == 0L) {
                withContext(Dispatchers.Main) { step = "Downloading $n from Google Drive" }
                // Recorded on another phone or before a reinstall: only in Drive.
                if (!Drive.on || !Drive.fetch(ctx, m) || !src.isFile || src.length() == 0L) {
                    elsewhere++
                    withContext(Dispatchers.Main) { done = i + 1 }
                    return@forEachIndexed
                }
            }
            withContext(Dispatchers.Main) { step = "Converting $n" }
            val before = src.length()
            if (convert(src, dest)) {
                moved++
                saved += before - dest.length()
                newFiles += dest.name
            } else {
                fails++
                prefs(ctx).edit().putStringSet("failed", (prefs(ctx).getStringSet("failed", emptySet()) ?: emptySet()) + m.file).apply()
            }
            withContext(Dispatchers.Main) { done = i + 1 }
        }
        if (moved > 0 || twins) {
            withContext(Dispatchers.Main) { Store.followTwins(ctx) }
            // The journal now names the twins: the .m4a files are no longer used by any watch.
            val used = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos }.map { it.file }.toSet() }
            dir.listFiles()?.filter { it.isFile && old(it.name) && it.name !in used && File(dir, twin(it.name)).let { t -> t.isFile && t.length() > 0 } }
                ?.forEach { it.delete() }
        }
        val drive = if (!Drive.on || moved == 0) InDrive.OFF else upload(ctx, newFiles)
        val r = Report(moved, saved, fails, elsewhere, drive)
        val msg = message(r)
        val p = prefs(ctx)
        // The banner after any work, otherwise only when there's something new to say (not on every start).
        if (todo.isEmpty() && p.getString("last_message", null) == msg) return
        p.edit().putString("last_message", msg).apply()
        withContext(Dispatchers.Main) { result = msg; phase = Phase.DONE }
    }

    /** Syncs until Drive has the new files (at most about three minutes); LATER if it couldn't. */
    private suspend fun upload(ctx: Context, files: List<String>): InDrive {
        withContext(Dispatchers.Main) { step = "Uploading to Google Drive" }
        repeat(36) { i ->
            kotlinx.coroutines.delay(5_000)
            val idle = withContext(Dispatchers.Main) { !Drive.busy }
            if (idle && Drive.uploaded(ctx, files)) return InDrive.UPLOADED
            if (Drive.waitingForWifi) return InDrive.LATER
            if (idle && i % 2 == 1) withContext(Dispatchers.Main) { Drive.syncSoon(ctx) }
        }
        return InDrive.LATER
    }

    /** What a run did, in a few sentences: converted and saved, couldn't be, not found anywhere, and Drive. */
    internal fun message(r: Report): String {
        fun memos(n: Int) = if (n == 1) "1 old memo" else "$n old memos"
        val parts = buildList {
            if (r.moved > 0) add("Converted ${memos(r.moved)} to the new format, saved ${mb(r.saved)}")
            if (r.failed > 0) add(if (r.failed == 1) "1 old memo couldn't be converted and stays as it was" else "${r.failed} old memos couldn't be converted and stay as they were")
            if (r.elsewhere > 0) add(if (r.elsewhere == 1) "1 old memo isn't on this phone or in Google Drive, so it wasn't converted" else "${r.elsewhere} old memos aren't on this phone or in Google Drive, so they weren't converted")
            when (r.drive) {
                InDrive.UPLOADED -> add("Google Drive has the new files")
                InDrive.LATER -> add("Google Drive will get the new files at its next sync")
                InDrive.OFF -> Unit
            }
        }
        return if (parts.isEmpty()) "No old memos to convert: they're all in the new format" else parts.joinToString(". ") + "."
    }

    internal fun mb(bytes: Long): String =
        if (bytes < 100_000) "${(bytes / 1000).coerceAtLeast(1)} KB" else "%.1f MB".format(java.util.Locale.US, bytes / 1_000_000.0)

    /** [src] → Opus [dest], kept only if it decodes back to the same length; false leaves nothing behind. */
    private fun convert(src: File, dest: File): Boolean {
        val tmp = File(dest.parentFile, dest.name + ".part")
        tmp.delete()
        val ok = runCatching {
            val w = OpusWriter(tmp)
            var inBytes = 0L
            try {
                Pcm.decode(src) { b, n -> w.feed(b, n); inBytes += n }
            } catch (e: Exception) {
                w.close(); throw e
            }
            if (!w.finish()) return@runCatching false
            var outBytes = 0L
            Pcm.decode(tmp) { _, n -> outBytes += n }
            val inMs = inBytes * 1000 / 2 / SAMPLE_RATE
            val outMs = outBytes * 1000 / 2 / SAMPLE_RATE
            inMs > 0 && sameLength(inMs, outMs) && tmp.length() in 1 until src.length()
        }.getOrDefault(false)
        if (!ok || !tmp.renameTo(dest)) {
            tmp.delete()
            return false
        }
        return true
    }

    /** Within half a second, or 2 % of a long memo. */
    internal fun sameLength(aMs: Long, bMs: Long): Boolean = kotlin.math.abs(aMs - bMs) <= maxOf(500L, aMs / 50)
}

/** 16 kHz mono PCM → Opus in Ogg at 16 kbps, the recorder's own settings. */
private class OpusWriter(file: File) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS).apply {
        configure(
            MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 16_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            },
            null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
        )
        start()
    }
    private val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var started = false
    private var samples = 0L

    fun feed(b: ByteArray, n: Int) {
        var off = 0
        while (off < n) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                val inBuf = codec.getInputBuffer(idx)!!
                inBuf.clear()
                val len = minOf(inBuf.remaining(), n - off)
                inBuf.put(b, off, len)
                codec.queueInputBuffer(idx, 0, len, samples * 1_000_000L / SAMPLE_RATE, 0)
                samples += len / 2
                off += len
            }
            drain(false)
        }
    }

    /** Ends the stream; true when there was audio to write. Always releases everything. */
    fun finish(): Boolean = try {
        while (true) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                codec.queueInputBuffer(idx, 0, 0, samples * 1_000_000L / SAMPLE_RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain(false)
        }
        drain(true)
        if (started) { muxer.stop(); true } else false
    } finally {
        close()
    }

    fun close() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { muxer.release() }
    }

    private fun drain(end: Boolean) {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                }
                idx >= 0 -> {
                    val out = codec.getOutputBuffer(idx)!!
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!config && info.size > 0 && started) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        muxer.writeSampleData(track, out, info)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }
}
