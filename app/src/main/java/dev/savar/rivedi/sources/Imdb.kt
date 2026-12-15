package dev.savar.rivedi

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * IMDb ratings, from IMDb's own non-commercial dataset (title.ratings.tsv.gz, refreshed daily by IMDb, free for
 * personal use, no key). Wikidata doesn't carry IMDb ratings, so this is the only clean source.
 *
 * The file (several MB) is downloaded at most once a week (on Wi-Fi only if "Use mobile data for sync" is off), and kept
 * in the app's files. Ratings for the titles in the journal are looked up from it and kept in a small map, so a
 * title page shows its rating instantly. Not synced: each phone builds its own.
 */
object Imdb {
    private const val URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"
    private const val WEEK = 7L * 24 * 3600 * 1000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    /** tconst → rating ("7.6"), for titles in the journal. Compose state, so pages update when it fills in. */
    val ratings = mutableStateMapOf<String, String>()
    private var loaded = false

    /** Status for Settings. */
    var busy by androidx.compose.runtime.mutableStateOf(false)
        private set
    var error by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    var updatedAt by androidx.compose.runtime.mutableLongStateOf(0L)
        private set
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("imdb", Context.MODE_PRIVATE)

    private fun dataFile(ctx: Context) = File(ctx.filesDir, "imdb-ratings.tsv.gz")
    private fun mapFile(ctx: Context) = File(ctx.filesDir, "imdb-ratings.json")

    fun rating(tconst: String): String? = if (tconst.isBlank()) null else ratings[tconst]

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        dataFile(ctx).takeIf { it.exists() }?.let { updatedAt = it.lastModified() }
        runCatching {
            val o = JSONObject(mapFile(ctx).readText())
            o.keys().forEach { ratings[it] = o.getString(it) }
        }
    }

    /**
     * On app open: refresh the dataset if it's a week old (or missing) and the network allows it, then fill the map.
     * [now]: Settings → Update now, which downloads on any network.
     */
    fun refreshIfDue(ctx: Context, now: Boolean = false) {
        val app = ctx.applicationContext
        scope.launch {
            lock.withLock {
                val f = dataFile(app)
                val due = now || !f.exists() || System.currentTimeMillis() - f.lastModified() > WEEK
                // Always on since 0.52; on mobile data only when Settings → "Use mobile data for sync" allows.
                if (due && (now || Net.allowed(app))) {
                    busy = true
                    runCatching { Http.download(URL, f) }
                        .onSuccess { error = null; updatedAt = f.lastModified() }
                        .onFailure { error = if (it is java.net.UnknownHostException) "No connection" else (it.message ?: "Download failed") }
                }
                if (f.exists()) fill(app, wanted())
                busy = false
            }
        }
    }

    /** A title was just added: look its rating up from the file we have (no download). */
    fun lookupSoon(ctx: Context, tconst: String) {
        if (tconst.isBlank() || ratings.containsKey(tconst)) return
        val app = ctx.applicationContext
        scope.launch { lock.withLock { if (dataFile(app).exists()) fill(app, setOf(tconst)) } }
    }

    private fun wanted(): Set<String> = Store.titles.values.filter { !it.deleted && it.imdb.isNotBlank() }.map { it.imdb }.toSet()

    private fun fill(ctx: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val found = runCatching { dataFile(ctx).inputStream().use { scan(it, ids) } }.getOrNull() ?: return
        found.forEach { (k, v) -> ratings[k] = v }
        runCatching {
            val o = JSONObject()
            ratings.forEach { (k, v) -> o.put(k, v) }
            mapFile(ctx).writeText(o.toString())
        }
    }

    /** Streams the gzip'd TSV (tconst, averageRating, numVotes) and returns the ratings for [ids]. */
    internal fun scan(gz: InputStream, ids: Set<String>): Map<String, String> {
        val out = HashMap<String, String>()
        GZIPInputStream(gz.buffered(1 shl 16)).bufferedReader().useLines { lines ->
            for (line in lines) {
                val tab = line.indexOf('\t')
                if (tab <= 0) continue
                val id = line.substring(0, tab)
                if (id in ids) {
                    val end = line.indexOf('\t', tab + 1)
                    out[id] = if (end > tab) line.substring(tab + 1, end) else line.substring(tab + 1)
                    if (out.size == ids.size) break
                }
            }
        }
        return out
    }

    /** Tests and screenshots. */
    fun seed(map: Map<String, String>) {
        loaded = true
        ratings.clear()
        ratings.putAll(map)
    }
}
