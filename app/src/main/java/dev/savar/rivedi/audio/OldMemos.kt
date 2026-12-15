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
 * Old memos moved to today's format. Force migration v1 (0.94.50–0.94.59, the owner's ask): AAC .m4a memos from
 * before 0.8 re-encoded as 16 kbps Opus. Force migration v2 (0.94.64): Opus .ogg memos repacked by [OggPack] into
 * `<same name>.opus`, about 40 % smaller with the same sound (Android's writer had put every 20 ms in its own page).
 * Every time Rivedi comes to the front, each old memo, on this phone or only in Google Drive (downloaded first, with
 * [MigrationBanner] showing progress), goes to its twin; the twin is decoded back and must last as long as the memo
 * before it is kept. The watch then points at the twin (no other field changes: wave, transcript, length and date
 * stay), and only then is the old file deleted here. Drive uploads the twin at the next sync and deletes the old file
 * in the same sync once the twin is there (Drive.kt), never before. A memo that fails stays as it was and is tried
 * again next time.
 *
 * The rule "an old file whose newer twin exists is the twin" ([upgrade], [tidy]) is applied wherever memos come in
 * (load, save, merge), so a log opened before a memo was moved, or a copy from another phone, never brings the old
 * file back. Remove this file once the owner's memos are all .opus (he asked to drop it in a later version).
 */
object OldMemos {
    // How current a memo file is: .m4a (AAC, before 0.8) < .ogg (Opus, one packet a page, 0.8–0.94.63) < .opus
    // (Opus packed about a second a page, 0.94.64). Anything else counts as current.
    private fun rank(name: String) = when (name.substringAfterLast('.', "")) { "m4a" -> 0; "ogg" -> 1; else -> 2 }
    private fun base(name: String) = name.substringBeforeLast('.')
    internal fun old(name: String) = rank(name) < 2

    /** Where an old memo goes: the same name as .opus. */
    internal fun twin(name: String) = base(name) + ".opus"

    /** The newer files an old memo may have moved to, newest first. */
    internal fun newer(name: String): List<String> =
        if (rank(name) == 0) listOf(base(name) + ".opus", base(name) + ".ogg") else if (rank(name) == 1) listOf(base(name) + ".opus") else emptyList()

    /** [m] with its file moved to its newest twin that exists ([has]). */
    internal fun upgrade(m: Memo, has: (String) -> Boolean): Memo =
        newer(m.file).firstOrNull(has)?.let { m.copy(file = it) } ?: m

    /** [memos] with moved files followed, and no old file kept beside a newer copy of itself (two copies of one memo). */
    internal fun tidy(memos: List<Memo>, has: (String) -> Boolean): List<Memo> {
        val up = memos.map { upgrade(it, has) }
        val names = up.map { it.file }.toSet()
        return up.filterNot { m -> newer(m.file).any { it in names } }.distinctBy { it.file }
    }

    /** True when a twin is on this phone. */
    internal fun onPhone(ctx: Context): (String) -> Boolean {
        val dir = Store.memoDir(ctx)
        return { name -> File(dir, name).let { it.isFile && it.length() > 0 } }
    }

    /** Where the new files stand in Google Drive after a run. */
    enum class InDrive { OFF, UPLOADED, LATER }

    /**
     * What a run did: moved, space saved, failed, not on this phone nor in Drive, and Drive; then the whole journal
     * after it: every memo, and how many are still in the old format (0.94.59: the owner wants to see it's all done).
     */
    data class Report(
        val moved: Int, val saved: Long, val failed: Int, val elsewhere: Int, val drive: InDrive = InDrive.OFF,
        val memos: Int = 0, val stillOld: Int = 0,
    )

    // Force migration v1 (0.94.56, the owner's ask): the big banner at the top follows these.
    enum class Phase { IDLE, RUNNING, DONE }
    var phase by mutableStateOf(Phase.IDLE); private set
    var step by mutableStateOf(""); private set
    var done by mutableIntStateOf(0); private set
    var total by mutableIntStateOf(0); private set
    var result by mutableStateOf(""); private set

    fun close() { phase = Phase.IDLE }

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    /** True when the journal still names an old memo (a sync may just have brought one). */
    fun anyOld(): Boolean = Store.watches.any { w -> w.memos.any { old(it.file) } }

    /**
     * Force migration v1: every old memo, on this phone or only in Drive (downloaded first), is converted, the
     * journal follows, and Drive gets the new files (and drops the old ones) before the banner says it's done.
     * 0.94.59 (the owner's ask): runs every time Rivedi comes to the front ([banner] true: the banner shows even when
     * there's nothing to convert, with the count of memos checked), and after a sync that brings an old memo
     * ([banner] false: the banner only if there's work). Never two at once. Call off the main thread.
     */
    suspend fun force(ctx: Context, banner: Boolean) {
        if (!running.compareAndSet(false, true)) return
        try {
            if (banner) withContext(Dispatchers.Main) { total = 0; done = 0; step = "Checking your voice memos"; phase = Phase.RUNNING }
            // A sync under way may be bringing memos (a fresh install pulls the whole journal): let it finish.
            var waited = 0
            while (withContext(Dispatchers.Main) { Drive.busy } && waited < 60_000) { kotlinx.coroutines.delay(1_000); waited += 1_000 }
            val r = convertAll(ctx)
            if (!banner && r.moved == 0 && r.failed == 0) return
            val msg = message(r)
            withContext(Dispatchers.Main) { result = msg; phase = Phase.DONE }
        } finally {
            running.set(false)
        }
    }

    private suspend fun convertAll(ctx: Context): Report {
        val dir = Store.memoDir(ctx)
        val all = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos } }.distinctBy { it.file }
        fun count(r: Report): Report {
            val now = Store.watches.flatMap { it.memos }.distinctBy { it.file }
            return r.copy(memos = now.size, stillOld = now.count { old(it.file) })
        }
        val encoder = Recorder.extension == "opus" // an .m4a needs the Opus encoder; an .ogg is only repacked
        val olds = all.filter { old(it.file) }
        val todo = olds.filter { !File(dir, twin(it.file)).let { t -> t.isFile && t.length() > 0 } }
        val twins = olds.size > todo.size
        var moved = 0
        var saved = 0L
        var fails = 0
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
            withContext(Dispatchers.Main) { step = "Packing $n" }
            val before = src.length()
            val ok = when {
                src.extension == "ogg" -> pack(src, dest)
                !encoder -> false
                else -> {
                    // AAC: encoded as Opus first (checked by length), then packed.
                    val mid = File(dir, src.nameWithoutExtension + ".mid.ogg")
                    (convert(src, mid) && pack(mid, dest)).also { mid.delete() }
                }
            }
            if (ok) {
                moved++
                saved += before - dest.length()
                newFiles += dest.name
            } else {
                fails++
            }
            withContext(Dispatchers.Main) { done = i + 1 }
        }
        if (moved > 0 || twins) {
            withContext(Dispatchers.Main) { Store.followTwins(ctx) }
            // The journal now names the twins: the old files are no longer used by any watch.
            val used = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos }.map { it.file }.toSet() }
            dir.listFiles()?.filter { it.isFile && old(it.name) && it.name !in used && newer(it.name).any { t -> File(dir, t).let { f -> f.isFile && f.length() > 0 } } }
                ?.forEach { it.delete() }
        }
        val drive = if (!Drive.on || moved == 0) InDrive.OFF else upload(ctx, newFiles)
        return withContext(Dispatchers.Main) { count(Report(moved, saved, fails, elsewhere, drive)) }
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

    /** What a run did, in a few sentences, ending with where the whole journal stands. */
    internal fun message(r: Report): String {
        fun memos(n: Int) = if (n == 1) "1 old memo" else "$n old memos"
        val parts = buildList {
            if (r.moved > 0) add("Packed ${memos(r.moved)} into the new format, saved ${mb(r.saved)}")
            if (r.failed > 0) add(if (r.failed == 1) "1 old memo couldn't be packed and stays as it was" else "${r.failed} old memos couldn't be packed and stay as they were")
            if (r.elsewhere > 0) add(if (r.elsewhere == 1) "1 old memo isn't on this phone or in Google Drive, so it wasn't packed" else "${r.elsewhere} old memos aren't on this phone or in Google Drive, so they weren't packed")
            when (r.drive) {
                InDrive.UPLOADED -> add("Google Drive has the new files")
                InDrive.LATER -> add("Google Drive will get the new files at its next sync")
                InDrive.OFF -> Unit
            }
            add(
                when {
                    r.memos == 0 -> "Your journal has no voice memos yet"
                    r.stillOld == 0 -> "All ${r.memos} voice memos are in the new format"
                    else -> "${r.stillOld} of ${r.memos} voice memos ${if (r.stillOld == 1) "is" else "are"} still in the old format"
                },
            )
        }
        val head = if (r.moved == 0 && r.failed == 0 && r.elsewhere == 0) "No old memos to pack. " else ""
        return head + parts.joinToString(". ") + "."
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

    /**
     * [src] (Opus in Ogg) packed into [dest] ([OggPack.repack]: the same packets, byte for byte). Kept only if the
     * phone decodes the new file to the memo's own length and it is no bigger; false leaves nothing behind.
     */
    private fun pack(src: File, dest: File): Boolean {
        val tmp = File(dest.parentFile, dest.name + ".part")
        tmp.delete()
        val ok = runCatching {
            val b = src.readBytes()
            val want = OggPack.read(b)?.let { OggPack.durationMs(it) } ?: return@runCatching false
            val out = OggPack.repack(b) ?: return@runCatching false
            tmp.writeBytes(out)
            var outBytes = 0L
            Pcm.decode(tmp) { _, n -> outBytes += n }
            want > 0 && sameLength(want, outBytes * 1000 / 2 / SAMPLE_RATE) && tmp.length() <= src.length()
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
