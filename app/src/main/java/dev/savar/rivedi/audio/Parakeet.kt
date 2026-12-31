package dev.savar.rivedi

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * Speech to text by NVIDIA's Parakeet (English, CC BY 4.0) through sherpa-onnx, all on the phone: a choice beside the
 * phone's own recognizer (Settings → Speech to text). The model is downloaded only when it's chosen; until it's ready
 * the phone's recognizer carries on. A memo is written down after it's recorded, and that goes on after Save: the words
 * reach the entry when they're done, or the next time Rivedi opens.
 *
 * Main thread only, except where it says so.
 */
object Parakeet {
    enum class State { ABSENT, DOWNLOADING, NO_WIFI, UNPACKING, READY, FAILED }

    var state by mutableStateOf(State.ABSENT); private set
    /** 0..1 while downloading or unpacking. */
    var progress by mutableFloatStateOf(0f); private set
    var error by mutableStateOf<String?>(null); private set
    var chosen by mutableStateOf(false); private set
    /** Does new memos write themselves down with it? */
    val on: Boolean get() = chosen && state == State.READY
    /** Memo files waiting for their words, or getting them now. */
    val pending = mutableStateListOf<String>()

    /** The library is only in the APK for 64-bit ARM. */
    val supported: Boolean get() = "arm64-v8a" in Build.SUPPORTED_ABIS

    /** The open log takes a memo's words itself (they belong in its draft) and says true; otherwise they go to the saved entry. */
    var listener: ((file: String, words: String, error: String?) -> Boolean)? = null

    // The sherpa-onnx project's package. Its hash is checked, so if they ever replace the file, the download fails with a
    // message instead of running something else: then test the new one and change these.
    private const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8.tar.bz2"
    private const val SHA = "32138e576b4f074155bb3c51f3a7c242c741948b5fce2c6e670cfbf43ccd4775"
    private const val BYTES = 482_423_982L
    private const val ARCHIVE = "parakeet.tar.bz2"
    private val FILES = setOf("encoder.int8.onnx", "encoder.int8.weights", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt", "ort.config")
    /** The download and the model side by side while it unpacks. */
    private const val ROOM = 1_250_000_000L
    /** A memo that takes the app down with it twice isn't tried a third time. */
    private const val TRIES = 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private var worker: Job? = null
    private val queue = ArrayDeque<Pair<String, Boolean>>()
    /** The ones only the open log wants: not taken up again when Rivedi next opens. */
    private val again = HashSet<String>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("parakeet", Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.noBackupFilesDir, "parakeet")
    private fun archive(ctx: Context) = File(ctx.getExternalFilesDir(null), ARCHIVE)
    private fun manager(ctx: Context) = ctx.getSystemService(DownloadManager::class.java)

    fun load(context: Context) {
        val ctx = context.applicationContext
        val p = prefs(ctx)
        chosen = p.getBoolean("chosen", false)
        if (dir(ctx).isDirectory) state = State.READY
        else if (p.getLong("download", -1) >= 0) { state = State.DOWNLOADING; watch(ctx) }
        val left = p.getStringSet("pending", emptySet()).orEmpty()
        if (left.isEmpty() || state != State.READY) return
        left.filter { p.getInt("try:$it", 0) < TRIES && File(Store.memoDir(ctx), it).exists() }.forEach { pending += it; queue += it to false }
        keep(ctx)
        // After the app has opened: reading the model is heavy.
        scope.launch { delay(3_000); run(ctx) }
    }

    // ---------- the model ----------

    fun choose(context: Context, on: Boolean) {
        val ctx = context.applicationContext
        chosen = on
        prefs(ctx).edit().putBoolean("chosen", on).apply()
        if (on && (state == State.ABSENT || state == State.FAILED)) download(ctx, mobile = false)
        else if (on && state == State.NO_WIFI) download(ctx, mobile = true) // asked again: mobile data is fine then
    }

    private fun download(ctx: Context, mobile: Boolean) {
        val before = prefs(ctx).getLong("download", -1)
        if (before >= 0) runCatching { manager(ctx).remove(before) }
        if (ctx.noBackupFilesDir.usableSpace < ROOM) return fail(ctx, "It needs 1.3 GB free while it installs")
        runCatching {
            archive(ctx).delete()
            manager(ctx).enqueue(
                DownloadManager.Request(Uri.parse(URL)).setTitle("Parakeet for Rivedi").setDescription("Speech to text on your phone")
                    .setAllowedOverMetered(mobile).setAllowedOverRoaming(false)
                    .setDestinationInExternalFilesDir(ctx, null, ARCHIVE),
            )
        }.onSuccess {
            prefs(ctx).edit().putLong("download", it).putBoolean("mobile", mobile).apply()
            error = null
            progress = 0f
            state = State.DOWNLOADING
            watch(ctx)
        }.onFailure { fail(ctx, "Couldn't start the download") }
    }

    private class At(val status: Int, val reason: Int, val bytes: Long)

    /** Android's downloader does the work, also while Rivedi is closed; this follows it, then unpacks. */
    private fun watch(ctx: Context) {
        watching?.cancel()
        watching = scope.launch {
            val id = prefs(ctx).getLong("download", -1)
            val mobile = prefs(ctx).getBoolean("mobile", false)
            while (true) {
                val at = withContext(Dispatchers.IO) { runCatching { ask(ctx, id) }.getOrNull() }
                if (at == null) { forget(ctx); state = State.ABSENT; return@launch } // cancelled from its notification
                when (at.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> break
                    DownloadManager.STATUS_FAILED -> {
                        val why = if (at.reason == DownloadManager.ERROR_INSUFFICIENT_SPACE) "There isn't enough space" else "The download stopped (${at.reason})"
                        runCatching { manager(ctx).remove(id) }
                        fail(ctx, why)
                        return@launch
                    }
                    else -> {
                        progress = (at.bytes.toFloat() / BYTES).coerceIn(0f, 1f)
                        state = if (at.status != DownloadManager.STATUS_RUNNING && !mobile && !Net.unmetered(ctx)) State.NO_WIFI else State.DOWNLOADING
                    }
                }
                delay(700)
            }
            progress = 0f
            state = State.UNPACKING
            val done = withContext(Dispatchers.IO) { runCatching { unpack(ctx) } }
            runCatching { manager(ctx).remove(id) } // deletes the archive too
            archive(ctx).delete()
            done.onSuccess { forget(ctx); state = State.READY }.onFailure { fail(ctx, it.message ?: "Couldn't unpack it") }
        }
    }

    private fun ask(ctx: Context, id: Long): At? = manager(ctx).query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (!c.moveToFirst()) return null
        At(
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
        )
    }

    private fun unpack(ctx: Context) {
        val part = File(ctx.noBackupFilesDir, "parakeet.part")
        part.deleteRecursively()
        part.mkdirs()
        try {
            val sha = TarBz2.unpack(archive(ctx).inputStream(), part, FILES) { progress = (it.toFloat() / BYTES).coerceIn(0f, 1f) }
            if (sha != SHA) throw IOException("The download isn't the one Rivedi expects")
            if (FILES.any { !File(part, it).exists() }) throw IOException("The download is missing files")
            dir(ctx).deleteRecursively()
            if (!part.renameTo(dir(ctx))) throw IOException("Couldn't install it")
        } finally {
            part.deleteRecursively()
        }
    }

    private fun forget(ctx: Context) { prefs(ctx).edit().remove("download").remove("mobile").apply() }

    private fun fail(ctx: Context, why: String) {
        forget(ctx)
        error = why
        state = State.FAILED
    }

    /** Stops the download, or deletes the model; back to the phone's recognizer. */
    fun remove(context: Context) {
        val ctx = context.applicationContext
        watching?.cancel()
        val id = prefs(ctx).getLong("download", -1)
        if (id >= 0) runCatching { manager(ctx).remove(id) }
        forget(ctx)
        chosen = false
        prefs(ctx).edit().putBoolean("chosen", false).apply()
        state = State.ABSENT
        error = null
        scope.launch(Dispatchers.IO) { dir(ctx).deleteRecursively(); archive(ctx).delete() }
    }

    /** Screenshots only. */
    internal fun preview(s: State, at: Float = 0f, on: Boolean = true) { state = s; progress = at; chosen = on; error = if (s == State.FAILED) "The download stopped" else null }

    // ---------- writing memos down ----------

    /** Write [file] down. [again]: a memo that has words already; only the open log wants those, so leaving it drops them. */
    fun write(context: Context, file: String, again: Boolean = false) {
        if (file in pending) return
        val ctx = context.applicationContext
        pending += file
        if (again) this.again += file else this.again -= file
        queue += file to again
        keep(ctx)
        run(ctx)
    }

    fun cancel(ctx: Context, file: String) {
        if (file !in pending) return
        pending -= file
        queue.removeAll { it.first == file }
        keep(ctx.applicationContext)
    }

    private fun keep(ctx: Context) {
        val p = prefs(ctx)
        val e = p.edit().putStringSet("pending", pending.toSet() - again)
        p.all.keys.filter { it.startsWith("try:") && it.removePrefix("try:") !in pending }.forEach { e.remove(it) }
        e.apply()
    }

    private fun run(ctx: Context) {
        if (worker?.isActive == true) return
        worker = scope.launch {
            var model: OfflineRecognizer? = null
            try {
                while (true) {
                    val (file, again) = queue.removeFirstOrNull() ?: break
                    val p = prefs(ctx)
                    // Written before it starts, not later: it's for when the app doesn't live to say so.
                    withContext(Dispatchers.IO) { p.edit().putInt("try:$file", p.getInt("try:$file", 0) + 1).commit() }
                    val words = withContext(Dispatchers.IO) {
                        runCatching {
                            val m = model ?: open(dir(ctx)).also { model = it }
                            Tidy.tidy(listen(m, File(Store.memoDir(ctx), file)))
                        }
                    }
                    if (file !in pending) continue // cancelled meanwhile
                    pending -= file
                    keep(ctx)
                    val said = words.getOrDefault("")
                    val err = if (words.isFailure) "Parakeet couldn't write this one down. Your memo is still saved." else null
                    if (SpeechTest.takes(file)) { SpeechTest.parakeet(file, said); continue } // speech test v1
                    hand(file, said, err, again)
                }
            } finally {
                runCatching { model?.release() } // about a gigabyte: never kept around
            }
        }
    }

    /** The words of [file] to whoever holds it: the open log, else its saved entry. */
    internal fun hand(file: String, said: String, err: String?, again: Boolean = false) {
        val taken = listener?.invoke(file, said, err) == true
        if (!taken && !again && said.isNotBlank()) Store.written(file, said)
    }

    private fun open(dir: File): OfflineRecognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = File(dir, "encoder.int8.onnx").path,
                    decoder = File(dir, "decoder.int8.onnx").path,
                    joiner = File(dir, "joiner.int8.onnx").path,
                ),
                tokens = File(dir, "tokens.txt").path,
                modelType = "nemo_transducer",
                numThreads = 4,
            ),
        ),
    )

    private fun listen(m: OfflineRecognizer, file: File): String {
        val bytes = ByteArrayOutputStream()
        Pcm.decode(file) { b, n -> bytes.write(b, 0, n) }
        val raw = bytes.toByteArray()
        val pcm = ShortArray(raw.size / 2) { ((raw[it * 2].toInt() and 0xff) or (raw[it * 2 + 1].toInt() shl 8)).toShort() }
        return Pieces.cut(pcm).map { r ->
            val s = m.createStream()
            try {
                s.acceptWaveform(FloatArray(r.last - r.first + 1) { pcm[r.first + it] / 32768f }, SAMPLE_RATE)
                m.decode(s)
                m.getResult(s).text.trim()
            } finally {
                s.release()
            }
        }.filter { it.isNotEmpty() }.joinToString(" ")
    }
}

/** Reads a .tar.bz2 once: the wanted files by name into a folder, and the SHA-256 of the whole archive. */
internal object TarBz2 {
    fun unpack(source: InputStream, into: File, wanted: Set<String>, onRead: (Long) -> Unit = {}): String {
        val sha = MessageDigest.getInstance("SHA-256")
        var read = 0L
        val counted = object : FilterInputStream(source.buffered(1 shl 16)) {
            override fun read(): Int = super.read().also { if (it >= 0) { sha.update(it.toByte()); read++ } }
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, len).also { if (it > 0) { sha.update(b, off, it); read += it } }
        }
        counted.use { zipped ->
            val tar = BZip2CompressorInputStream(java.io.BufferedInputStream(zipped, 1 shl 16), true)
            val head = ByteArray(512)
            val buf = ByteArray(1 shl 16)
            while (full(tar, head) && head[0] != 0.toByte()) {
                val name = String(head, 0, 100).substringBefore('\u0000').substringAfterLast('/')
                val size = String(head, 124, 12).trim { it <= ' ' }.ifEmpty { "0" }.toLong(8)
                val plain = head[156] == '0'.code.toByte() || head[156] == 0.toByte()
                val out = if (plain && name in wanted) File(into, name).outputStream() else null
                var left = (size + 511) / 512 * 512
                var mine = size
                try {
                    while (left > 0) {
                        val n = tar.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) throw IOException("The download is cut short")
                        if (mine > 0) out?.write(buf, 0, minOf(n.toLong(), mine).toInt())
                        mine -= n
                        left -= n
                        onRead(read)
                    }
                } finally {
                    out?.close()
                }
            }
            while (tar.read(buf) >= 0) Unit
            while (zipped.read(buf) >= 0) Unit
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    private fun full(s: InputStream, b: ByteArray): Boolean {
        var n = 0
        while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) return false; n += r }
        return true
    }
}
