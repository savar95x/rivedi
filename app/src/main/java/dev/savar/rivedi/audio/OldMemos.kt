package dev.savar.rivedi

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Old memos moved to today's format (0.94.50, the owner's ask): memos recorded before 0.8 are AAC in .m4a, about
 * twice the size of today's 16 kbps Opus .ogg. Once per start, each such memo on this phone is decoded and encoded
 * again as Opus into its twin `<same name>.ogg`; the new file is decoded back and must last as long as the old one
 * before it is kept. The watch then points at the twin (no other field changes: wave, transcript, length and date
 * stay), and only then is the .m4a deleted here. Drive uploads the twin at the next sync and clears the .m4a as an
 * orphan at the next full listing (after the upload, never before). A memo that fails is remembered and left alone.
 *
 * The rule "an .m4a whose .ogg twin exists is the twin" ([upgrade], [tidy]) is applied wherever memos come in
 * (load, save, merge), so a log opened before a memo was moved, or a copy from another phone, never brings the .m4a
 * back. Remove this file once the owner's memos are all .ogg.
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

    /** Moves every old memo on this phone. Call off the main thread; Store changes go to the main thread. */
    suspend fun run(ctx: Context) {
        if (Recorder.extension != "ogg") return // no Opus encoder: nothing to move to
        val dir = Store.memoDir(ctx)
        val failed = prefs(ctx).getStringSet("failed", emptySet()) ?: emptySet()
        val todo = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos } }.map { it.file }.distinct()
            .filter { old(it) && it !in failed }
        var moved = 0
        for (name in todo) {
            val src = File(dir, name)
            val dest = File(dir, twin(name))
            if (dest.isFile && dest.length() > 0) { moved++; continue } // moved before; the journal follows below
            if (!src.isFile || src.length() == 0L) continue // recorded on another phone and not downloaded here
            if (convert(src, dest)) moved++ else prefs(ctx).edit().putStringSet("failed", (prefs(ctx).getStringSet("failed", emptySet()) ?: emptySet()) + name).apply()
        }
        if (moved == 0) return
        withContext(Dispatchers.Main) { Store.followTwins(ctx) }
        // The journal now names the twins: the .m4a files are no longer used by any watch.
        val used = withContext(Dispatchers.Main) { Store.watches.flatMap { it.memos }.map { it.file }.toSet() }
        dir.listFiles()?.filter { it.isFile && old(it.name) && it.name !in used && File(dir, twin(it.name)).let { t -> t.isFile && t.length() > 0 } }
            ?.forEach { it.delete() }
    }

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
