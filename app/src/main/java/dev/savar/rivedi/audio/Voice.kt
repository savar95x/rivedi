package dev.savar.rivedi

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

const val SAMPLE_RATE = 16_000

/**
 * Records the mic once and uses it twice: every chunk of 16 kHz mono PCM is encoded (Opus at 16 kbps in an .opus
 * Ogg file, packed by [OggPack] after recording, about 0.12 MB a minute; AAC .m4a at 32 kbps where the phone has no
 * Opus encoder) and, at the same time, handed
 * to [onPcm] for live transcription.
 */
class Recorder {
    companion object {
        /** The memo format this phone records: "opus" (Opus in Ogg, Android 10+ normally has it) or "m4a" (AAC). */
        val extension: String by lazy {
            val opus = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 16_000)
            }
            if (runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(opus) }.getOrNull() != null) "opus" else "m4a"
        }
    }

    var recording by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    /** Paused mid-memo (0.37): the mic keeps reading but nothing is written, so the memo has no gap. */
    var paused by mutableStateOf(false)
        private set
    @Volatile private var holding = false

    fun pause() { if (recording) { holding = true; paused = true } }
    fun resume() { holding = false; paused = false }

    /** 0..1, smoothed, for the level meter. */
    var level by mutableFloatStateOf(0f)
        private set

    /** Every chunk's loudness while recording (one per 64 ms), for the memo's waveform (0.44). */
    private val peaks = ArrayList<Float>()

    /** The memo's waveform, [bars] bar heights 0–100, from what the mic heard. */
    fun wave(bars: Int = Waves.BARS): List<Int> = Waves.bars(synchronized(peaks) { peaks.toList() }, bars)

    @Volatile private var stopRequested = false
    private var thread: Thread? = null
    @Volatile private var error: String? = null

    @SuppressLint("MissingPermission") // the caller asks for RECORD_AUDIO first
    fun start(file: File, onPcm: (ByteArray, Int) -> Unit): Boolean {
        if (recording) return false
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val record = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 4, 8192))
        }.getOrNull() ?: return false
        if (record.state != AudioRecord.STATE_INITIALIZED) { record.release(); return false }

        stopRequested = false
        error = null
        synchronized(peaks) { peaks.clear() }
        elapsedMs = 0
        holding = false
        paused = false
        recording = true
        thread = Thread({ loop(record, file, onPcm) }, "mise-recorder").apply { start() }
        return true
    }

    /** Blocks until the memo file is finished. Call off the main thread. Returns its length in ms, or null. */
    fun stop(): Long? {
        stopRequested = true
        thread?.join(5_000)
        thread = null
        recording = false
        holding = false
        paused = false
        level = 0f
        return if (error == null) elapsedMs else null
    }

    private fun loop(record: AudioRecord, file: File, onPcm: (ByteArray, Int) -> Unit) {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        // Opus goes through Android's Ogg writer into this file first, then [OggPack] packs it into [file] (0.94.64).
        val raw = File(file.path + ".mux")
        var packs = false
        try {
            // Opus in Ogg when the file asks for it; if that encoder or muxer won't start, AAC in MP4 into the same
            // file (players read the contents, not the name), so a memo is never lost to a codec quirk.
            val opus = file.extension == "opus" && runCatching {
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS).apply {
                    configure(
                        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, SAMPLE_RATE, 1).apply {
                            setInteger(MediaFormat.KEY_BIT_RATE, 16_000)
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                        },
                        null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
                    )
                    start()
                }
                muxer = MediaMuxer(raw.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                packs = true
            }.onFailure {
                runCatching { codec?.release() }
                codec = null
                runCatching { muxer?.release() }
                muxer = null
                packs = false
                raw.delete()
            }.isSuccess
            if (!opus) {
                val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                }
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
                muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            val codec = codec!!
            val muxer = muxer!!
            val mux = Mux(muxer)
            val info = MediaCodec.BufferInfo()
            val buf = ByteArray(2048) // 64 ms
            val silence = ByteArray(buf.size)
            var samples = 0L
            record.startRecording()
            while (!stopRequested) {
                val n = record.read(buf, 0, buf.size)
                if (n <= 0) continue
                if (holding) {
                    // Paused: drop what the mic hears. Timestamps come from samples written, so the memo plays on
                    // without a gap. The transcriber gets silence instead, as if you'd stopped talking, so its
                    // session stays open for when you resume.
                    java.util.Arrays.fill(silence, 0)
                    onPcm(silence, n)
                    level *= 0.6f
                    continue
                }
                onPcm(buf, n)
                val r = rms(buf, n)
                level = level * 0.5f + Math.pow(r.toDouble(), 0.75).toFloat() * 0.5f
                synchronized(peaks) { peaks.add(r) }
                var off = 0
                while (off < n) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val inBuf = codec.getInputBuffer(idx)!!
                        inBuf.clear()
                        val len = minOf(inBuf.remaining(), n - off)
                        inBuf.put(buf, off, len)
                        codec.queueInputBuffer(idx, 0, len, samples * 1_000_000L / SAMPLE_RATE, 0)
                        samples += len / 2
                        off += len
                    }
                    drain(codec, mux, info, endOfStream = false)
                }
                elapsedMs = samples * 1000 / SAMPLE_RATE
            }
            record.stop()
            // End of stream, then empty the encoder.
            while (true) {
                val idx = codec.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    codec.queueInputBuffer(idx, 0, 0, samples * 1_000_000L / SAMPLE_RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    break
                }
                drain(codec, mux, info, endOfStream = false)
            }
            drain(codec, mux, info, endOfStream = true)
            if (mux.started) muxer.stop() else error = "Nothing recorded"
        } catch (e: Exception) {
            error = e.message ?: "Recording failed"
        } finally {
            runCatching { record.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
            if (packs) {
                // Packed when it can be; otherwise Android's file as it is (bigger, same sound), never lost.
                if (error != null || !OggPack.repackFile(raw, file)) { file.delete(); raw.renameTo(file) }
                raw.delete()
            }
        }
    }

    private class Mux(val muxer: MediaMuxer) {
        var track = -1
        var started = false
    }

    private fun drain(codec: MediaCodec, mux: Mux, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    mux.track = mux.muxer.addTrack(codec.outputFormat)
                    mux.muxer.start()
                    mux.started = true
                }
                idx >= 0 -> {
                    val out = codec.getOutputBuffer(idx)!!
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!config && info.size > 0 && mux.started) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        mux.muxer.writeSampleData(mux.track, out, info)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun rms(b: ByteArray, n: Int): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < n) {
            val s = (b[i].toInt() and 0xff) or (b[i + 1].toInt() shl 8)
            sum += s.toDouble() * s
            i += 2
        }
        val r = sqrt(sum / (n / 2).coerceAtLeast(1)) / 32768.0
        return (r * 3).coerceIn(0.0, 1.0).toFloat() // was 6: a voice close to the phone hit the top and its wave went flat
    }
}

/**
 * Which speech languages this phone can transcribe without the internet (0.94.36). The on-device recognizer only
 * knows the languages downloaded in the phone's speech settings; everything else needs Google's online recognizer.
 * Asked once per app run ([refresh]) and remembered here, so [Transcriber] picks the right recognizer up front.
 */
object SpeechSupport {
    var checked by mutableStateOf(false); private set
    private var installed by mutableStateOf<Set<String>>(emptySet())
    private var pending by mutableStateOf<Set<String>>(emptySet())
    private var downloadable by mutableStateOf<Set<String>>(emptySet())
    /** Languages the on-device recognizer refused this run, whatever it claimed. */
    private val refused = mutableSetOf<String>()

    enum class Status { OFFLINE, DOWNLOADING, CAN_DOWNLOAD, ONLINE, UNKNOWN }

    /** "" (the phone's language) → its tag, e.g. "en-IN". */
    fun resolve(tag: String): String = tag.ifBlank { java.util.Locale.getDefault().toLanguageTag() }

    private fun Set<String>.has(tag: String): Boolean =
        any { it.equals(tag, ignoreCase = true) } || (tag.contains('-') && any { it.equals(tag.substringBefore('-'), ignoreCase = true) })

    fun status(tag: String): Status {
        val t = resolve(tag)
        return when {
            !checked -> Status.UNKNOWN
            t in refused -> Status.ONLINE
            installed.has(t) -> Status.OFFLINE
            pending.has(t) -> Status.DOWNLOADING
            downloadable.has(t) -> Status.CAN_DOWNLOAD
            else -> Status.ONLINE
        }
    }

    /** false when the on-device recognizer is known not to have [tag]; null when we don't know yet. */
    fun onDevice(tag: String): Boolean? = when (status(tag)) {
        Status.OFFLINE -> true
        Status.UNKNOWN -> null
        else -> false
    }

    fun refused(tag: String) { refused += resolve(tag) }

    /** Ask the on-device recognizer what it has. Main thread; answers arrive a moment later. */
    fun refresh(ctx: Context) {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) return
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull() ?: return
        runCatching {
            r.checkRecognitionSupport(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                ctx.mainExecutor,
                object : android.speech.RecognitionSupportCallback {
                    override fun onSupportResult(s: android.speech.RecognitionSupport) {
                        installed = s.installedOnDeviceLanguages.toSet()
                        pending = s.pendingOnDeviceLanguages.toSet()
                        downloadable = s.supportedOnDeviceLanguages.toSet()
                        checked = true
                        r.destroy()
                    }
                    override fun onError(error: Int) { r.destroy() }
                },
            )
        }.onFailure { r.destroy() }
    }

    /** Ask the phone to download [tag] for offline speech (it shows its own progress). Until then: online. */
    fun download(ctx: Context, tag: String): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) return false
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull() ?: return false
        val ok = runCatching {
            r.triggerModelDownload(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolve(tag)))
        }.isSuccess
        r.destroy()
        if (ok) pending = pending + resolve(tag)
        return ok
    }
}

/**
 * Live speech to text from our own PCM, through a pipe ([RecognizerIntent.EXTRA_AUDIO_SOURCE]). On-device first when
 * the phone has the language; otherwise, and whenever the on-device recognizer refuses the language at the start,
 * Google's online recognizer (0.94.36: Hindi failed with "isn't downloaded" because nothing fell back). Audio fed
 * before the switch is replayed, so the first words aren't lost.
 *
 * Create, [start] and destroy on the main thread; [feed] from any thread (it never blocks the recorder).
 */
class Transcriber(
    private val ctx: Context,
    private val lang: String,
    private val onPartial: (String) -> Unit,
    private val onSegment: (String) -> Unit,
    private val onDone: (error: String?) -> Unit,
    /** Names it should expect: the film, who made it, who's in it. */
    private val names: List<String> = emptyList(),
) {
    private var recognizer: SpeechRecognizer? = null
    private var readEnd: ParcelFileDescriptor? = null
    private var firstOut: OutputStream? = null
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var alive = false
    @Volatile private var finished = false
    /** Words came back: from here on there's no switching recognizers, and no need to keep audio for a replay. */
    @Volatile private var heard = false
    /** A new pipe's write end, set on the main thread when falling back; the pump thread takes it. */
    @Volatile private var swapTo: OutputStream? = null
    private var onDeviceNow = false
    private var fellBack = false
    private var done = false

    companion object {
        /** ~15 s of 16 kHz 16-bit mono: plenty for the on-device recognizer to refuse a language. */
        private const val REPLAY_CAP = SAMPLE_RATE * 2 * 15

        fun supported(ctx: Context): Boolean =
            Build.VERSION.SDK_INT >= 33 && (SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) || SpeechRecognizer.isRecognitionAvailable(ctx))
    }

    fun start(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        if (!SpeechSupport.checked) SpeechSupport.refresh(ctx) // for next time
        val device = SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) && SpeechSupport.onDevice(lang) != false
        val cloud = SpeechRecognizer.isRecognitionAvailable(ctx)
        val out = when {
            device -> listen(onDevice = true)
            cloud -> listen(onDevice = false)
            else -> null
        } ?: return false
        firstOut = out
        alive = true
        Thread({ pump() }, "rivedi-transcriber").apply { isDaemon = true; start() }
        return true
    }

    /** A recognizer reading a new pipe; returns the pipe's write end. */
    private fun listen(onDevice: Boolean): OutputStream? {
        val r = runCatching {
            if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        }.getOrNull() ?: return null
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: run { r.destroy(); return null }
        readEnd = pipe[0]
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (lang.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Its own commas and full stops where it has them, and better words over quick ones: nobody watches them come.
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            if (names.isNotEmpty()) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(names))
            // Only when the phone has the language: asking the online recognizer to prefer offline for a language
            // it hasn't downloaded fails the same way.
            if (onDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        r.setRecognitionListener(listener)
        recognizer = r
        onDeviceNow = onDevice
        r.startListening(intent)
        return ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
    }

    fun feed(buf: ByteArray, n: Int) {
        if (!alive || finished) return
        if (queue.size < 400) queue.offer(buf.copyOf(n)) // ~25 s of backlog at most; drop rather than stall
    }

    /** For files: waits instead of dropping when the recognizer falls behind (decoding is faster than real time). */
    fun feedWaiting(buf: ByteArray, n: Int) {
        while (alive && !finished && queue.size > 48) Thread.sleep(15)
        if (alive && !finished) queue.offer(buf.copyOf(n))
    }

    /** No more audio: the recognizer finishes what it has, then reports [onDone]. */
    fun finish() {
        finished = true
        queue.offer(ByteArray(0))
    }

    private fun pump() {
        var sink = firstOut
        val replay = java.io.ByteArrayOutputStream()
        try {
            while (alive) {
                swapTo?.let { next ->
                    swapTo = null
                    runCatching { sink?.close() }
                    sink = next
                    if (replay.size() > 0) runCatching { next.write(replay.toByteArray()) }
                }
                val b = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (b.isEmpty()) break
                if (!heard) { if (replay.size() < REPLAY_CAP) replay.write(b) } else if (replay.size() > 0) replay.reset()
                try {
                    sink?.write(b)
                } catch (e: IOException) {
                    // The recognizer stopped reading: either it's done, or we're switching to the online one.
                    var waited = 0
                    while (alive && swapTo == null && waited < 2000) { Thread.sleep(20); waited += 20 }
                    if (swapTo == null) break
                }
            }
        } finally {
            runCatching { sink?.close() }
            swapTo?.let { runCatching { it.close() } }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            first(partialResults)?.let { if (it.isNotBlank()) heard = true; onPartial(it) }
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            first(segmentResults)?.takeIf { it.isNotBlank() }?.let { heard = true; onSegment(it) }
            onPartial("")
        }

        override fun onResults(results: Bundle?) {
            first(results)?.takeIf { it.isNotBlank() }?.let(onSegment)
            end(null)
        }

        override fun onEndOfSegmentedSession() = end(null)

        override fun onError(error: Int) {
            val language = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (language && onDeviceNow && !heard && !fellBack && alive && !done && SpeechRecognizer.isRecognitionAvailable(ctx)) {
                // The phone doesn't have this language offline: carry on with the online recognizer.
                fellBack = true
                SpeechSupport.refused(lang)
                runCatching { recognizer?.destroy() }
                recognizer = null
                runCatching { readEnd?.close() }
                val next = listen(onDevice = false)
                if (next != null) { swapTo = next; return }
            }
            val name = SPEECH_LANGS.firstOrNull { it.first == lang && lang.isNotBlank() }?.second ?: "This language"
            end(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        "$name isn't available for speech on this phone. Your memo is still saved."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        if (onDeviceNow) "Speech service needs a connection"
                        else "$name needs the internet until it's downloaded for offline use. Your memo is still saved."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy"
                    else -> "Live transcript stopped (error $error)"
                },
            )
        }
    }

    private fun first(b: Bundle?): String? = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun end(error: String?) {
        if (done) return
        done = true
        alive = false
        queue.offer(ByteArray(0))
        onPartial("")
        destroy()
        onDone(error)
    }

    fun destroy() {
        alive = false
        runCatching { recognizer?.destroy() }
        recognizer = null
        runCatching { readEnd?.close() }
        readEnd = null
    }
}

/** Decodes one of our memos back to 16 kHz mono PCM, for "Transcribe" on a memo recorded without a transcript. */
object Pcm {
    fun decode(file: File, sink: (ByteArray, Int) -> Unit) {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(file.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException("No audio")
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!).apply { configure(fmt, null, null, 0); start() }
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            // Opus decodes at 48 kHz (and old AAC memos at 16 kHz): bring everything to 16 kHz mono for the recognizer.
            fun resampler(f: MediaFormat) = To16k(
                runCatching { f.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(SAMPLE_RATE),
                runCatching { f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(1),
                sink,
            )
            var rs = resampler(codec.outputFormat)
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) rs = resampler(codec.outputFormat)
                if (o >= 0) {
                    val b = codec.getOutputBuffer(o)!!
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    rs.push(b)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            ex.release()
        }
    }
}

/**
 * 16-bit PCM at any rate and channel count → 16 kHz mono, by averaging each output sample's share of the input
 * (a box filter: exact for 48 → 16 kHz, and plenty for speech recognition).
 */
internal class To16k(inRate: Int, private val channels: Int, private val sink: (ByteArray, Int) -> Unit) {
    private val step = inRate.toDouble() / SAMPLE_RATE
    private var phase = 0.0
    private var sum = 0L
    private var count = 0
    private var last = 0
    private val out = ByteArray(8192)
    private var n = 0

    fun push(b: java.nio.ByteBuffer) {
        val s = b.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        while (s.remaining() >= 2 * channels) {
            var frame = 0
            repeat(channels) { frame += s.short.toInt() }
            frame /= channels
            sum += frame
            count++
            phase += 1.0
            while (phase >= step) {
                if (count > 0) { last = (sum / count).toInt(); sum = 0; count = 0 }
                emit(last)
                phase -= step
            }
        }
        flush()
    }

    private fun emit(v: Int) {
        out[n++] = (v and 0xff).toByte()
        out[n++] = (v shr 8 and 0xff).toByte()
        if (n == out.size) flush()
    }

    private fun flush() {
        if (n > 0) sink(out, n)
        n = 0
    }
}

/** One memo plays at a time. */
object Player {
    /** The memo that's loaded (playing or paused), or null. */
    var playing by mutableStateOf<String?>(null)
        private set
    var paused by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var durationMs by mutableIntStateOf(0)
        private set

    private var mp: MediaPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null

    /** What plays after the current memo, for "Play all" (0.51). Emptied by any other play or stop. */
    private var queue: List<Memo> = emptyList()
    /** The memos "Play all" was started on (the first of them identifies the set), or null. */
    var playingAll by mutableStateOf<String?>(null)
        private set

    /** Plays [memo]; on the loaded memo, pauses or resumes. */
    fun toggle(ctx: Context, memo: Memo) {
        val cur = mp
        if (playing == memo.file && cur != null) {
            if (cur.isPlaying) cur.pause() else cur.start()
            paused = !cur.isPlaying
            return
        }
        stop()
        start(ctx.applicationContext, memo)
    }

    /** Plays [memos] one after another, from the first that's on this phone (0.51). On the set already playing: pause or resume. */
    fun playAll(ctx: Context, memos: List<Memo>) {
        val here = memos.filter { Store.memoFile(ctx, it).exists() }
        if (here.isEmpty()) return
        val cur = mp
        if (playingAll == here.first().file && cur != null) {
            if (cur.isPlaying) cur.pause() else cur.start()
            paused = !cur.isPlaying
            return
        }
        stop()
        playingAll = here.first().file
        queue = here.drop(1)
        start(ctx.applicationContext, here.first())
    }

    private fun next(ctx: Context) {
        val n = queue.firstOrNull()
        if (n == null) { stop(); return }
        queue = queue.drop(1)
        release()
        start(ctx, n)
    }

    private fun start(ctx: Context, memo: Memo) {
        val f = Store.memoFile(ctx, memo)
        if (!f.exists()) return
        val p = runCatching {
            MediaPlayer().apply {
                setDataSource(f.absolutePath)
                prepare()
                setOnCompletionListener { next(ctx) }
                start()
            }
        }.getOrNull() ?: return
        mp = p
        playing = memo.file
        paused = false
        durationMs = runCatching { p.duration }.getOrDefault(memo.durationMs.toInt()).coerceAtLeast(1)
        ticker = scope.launch {
            while (isActive) {
                positionMs = runCatching { p.currentPosition }.getOrDefault(0)
                progress = positionMs.toFloat() / durationMs
                delay(100)
            }
        }
    }

    /** Jumps to [fraction] of the loaded memo. */
    fun seek(fraction: Float) {
        val p = mp ?: return
        val to = (fraction.coerceIn(0f, 1f) * durationMs).toInt()
        runCatching { p.seekTo(to) }
        positionMs = to
        progress = fraction.coerceIn(0f, 1f)
    }

    fun stop() {
        queue = emptyList()
        playingAll = null
        release()
    }

    private fun release() {
        ticker?.cancel()
        ticker = null
        mp?.let { runCatching { it.stop() }; it.release() }
        mp = null
        playing = null
        paused = false
        progress = 0f
        positionMs = 0
    }
}

