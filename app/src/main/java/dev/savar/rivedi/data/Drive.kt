package dev.savar.rivedi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Sync: the journal and its voice memos in the user's own Google Drive, in Rivedi's hidden app folder (scope
 * drive.appdata: only Rivedi can see or read those files, and they count against the user's own Drive storage,
 * never the developer's). There is no other server.
 *
 * Journal items are one small JSON file each; memos keep their own (unique) file names. A sync pulls items newer in
 * Drive, merges them (Store.merge: last write wins per item, memos unioned), pushes items newer here, uploads new
 * memos, deletes the ones removed here and, once a day, memos no watch has referred to for a week. Other phones
 * download a memo the first time it plays.
 *
 * Needs a Google Cloud project with the Drive API on and an Android OAuth client for dev.savar.rivedi with the
 * release key's SHA-1; without it Google answers DEVELOPER_ERROR and [error] says so.
 */
object Drive {
    private const val APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    private const val EMAIL = "email"
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    private const val ORPHAN_MS = 7L * 24 * 3600 * 1000

    var on by mutableStateOf(false)
        private set
    var email by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var lastSync by mutableLongStateOf(0L)
        private set
    /** Memos of this journal that are safely in Drive. */
    var inDrive by mutableIntStateOf(0)
        private set
    /**
     * Google wants the user to approve again. While the Cloud project is in Testing, Google ends every approval
     * after 7 days; memos wait on the phone until a tap on Reconnect in Settings.
     */
    var needsConsent by mutableStateOf(false)
        private set
    /** Space Rivedi takes in the user's Drive (its app folder: journal files and memos); -1 until first measured. */
    var usedBytes by mutableLongStateOf(-1L)
        private set
    /** Voice memos counted in that space. */
    var usedMemos by mutableIntStateOf(0)
        private set
    var measuring by mutableStateOf(false)
        private set
    /**
     * The first restore after a fresh install (0.95.31): Diary, Watchlist and Rewind show it in place of their
     * empty state. See [RestoreTracker] for when it may show (never without journal files in Drive to download).
     */
    val restore = RestoreTracker()
    /** The memo file being downloaded for playback. */
    var downloading by mutableStateOf<String?>(null)
        private set

    private var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("drive", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs(ctx)
        on = p.getBoolean("on", false)
        email = p.getString("email", "") ?: ""
        lastSync = p.getLong("lastSync", 0)
        inDrive = p.getInt("inDrive", 0)
        usedBytes = p.getLong("usedBytes", -1L)
        usedMemos = p.getInt("usedMemos", 0)
    }

    /**
     * Adds up the app folder's files (0.94.42, Settings → Sync). Drive counts this space against the user's own
     * storage. Remembered, so Settings shows the last figure at once and refreshes it in the background.
     */
    suspend fun measure(ctx: Context) {
        if (!on || measuring || seeded) return
        measuring = true
        try {
            withContext(Dispatchers.IO) {
                val token = token(ctx) ?: return@withContext
                var bytes = 0L
                var memos = 0
                var page = ""
                do {
                    val url = "$API/files?spaces=appDataFolder&pageSize=1000&fields=nextPageToken,files(name,size)" +
                        if (page.isNotBlank()) "&pageToken=" + URLEncoder.encode(page, "UTF-8") else ""
                    val o = JSONObject(retrying { Http.get(url, auth(token)) })
                    o.optJSONArray("files").mapObjects { f -> f }.forEach { f ->
                        bytes += f.optString("size").toLongOrNull() ?: 0L
                        if (isAudio(f.optString("name"))) memos++
                    }
                    page = o.optString("nextPageToken")
                } while (page.isNotBlank())
                usedBytes = bytes
                usedMemos = memos
                prefs(ctx).edit().putLong("usedBytes", bytes).putInt("usedMemos", memos).apply()
            }
        } catch (e: Exception) {
            // Keep the last figure; the row says nothing new.
        } finally {
            measuring = false
        }
    }

    // ---------- access ----------

    private fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(APPDATA), Scope(EMAIL))).build()

    /** What [connect] needs next: a Google consent screen to show, or nothing (it's done, or it failed). */
    sealed interface Step {
        data class Consent(val intent: PendingIntent) : Step
        data object Done : Step
        data class Failed(val message: String) : Step
    }

    /** First step of turning it on, from Settings. Shows Google's account picker and consent when needed. */
    suspend fun connect(ctx: Context): Step = try {
        val r = Identity.getAuthorizationClient(ctx).authorize(request()).await()
        if (r.hasResolution()) Step.Consent(r.pendingIntent!!) else finish(ctx, r)
    } catch (e: Exception) {
        Step.Failed(describe(e))
    }

    /** After the consent screen. */
    suspend fun connected(ctx: Context, data: Intent?): Step = try {
        finish(ctx, Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        Step.Failed(describe(e))
    }

    private suspend fun finish(ctx: Context, r: AuthorizationResult): Step {
        val token = r.accessToken ?: return Step.Failed("Google didn't grant access")
        val mail = withContext(Dispatchers.IO) {
            runCatching { JSONObject(Http.get("https://www.googleapis.com/oauth2/v3/userinfo", auth(token))).optString("email") }.getOrDefault("")
        }
        if (mail != email || !on) resetIndex(ctx)
        on = true
        email = mail
        error = null
        needsConsent = false
        prefs(ctx).edit().putBoolean("on", true).putString("email", mail).apply()
        syncSoon(ctx)
        return Step.Done
    }

    /** Stops syncing. What's already in Drive stays there (and still plays on other phones that have it on). */
    fun disconnect(ctx: Context) {
        resetIndex(ctx)
        on = false
        restore.off()
        error = null
        needsConsent = false
        prefs(ctx).edit().putBoolean("on", false).apply()
    }

    /** A fresh token without any UI, or null (and [error] set) when Google wants the user back in Settings. */
    private suspend fun token(ctx: Context): String? = try {
        val r = Identity.getAuthorizationClient(ctx).authorize(request()).await()
        if (r.hasResolution()) {
            needsConsent = true
            error = null
            null
        } else {
            r.accessToken
        }
    } catch (e: Exception) {
        error = describe(e)
        null
    }

    private fun describe(e: Exception): String = when {
        e is ApiException && e.statusCode == 10 -> "Rivedi isn't registered in your Google Cloud project yet (Android client)"
        e is ApiException && e.statusCode == 16 -> "Cancelled"
        e is ApiException && e.statusCode == 7 -> "No connection"
        e is HttpStatusException && e.code == 403 && "accessNotConfigured" in e.body -> "The Drive API isn't turned on in the Cloud project"
        else -> describeLookup(e)
    }

    /** The connection dropped or never came up (as opposed to Drive answering with an error). */
    private fun isOffline(e: Throwable): Boolean =
        (e is java.io.IOException && e !is HttpStatusException) || (e is ApiException && e.statusCode == 7)

    private fun auth(token: String) = mapOf("Authorization" to "Bearer $token")

    // ---------- sync ----------
    //
    // The journal is one small JSON file per title ("title-<id>.json") and per watch ("watch-<id>.json"), each
    // tagged with its updatedAt in appProperties.u, so a sync only downloads what's newer than this phone's copy
    // and only uploads what's newer than Drive's. Audio memos sit beside them under their own file names. A local
    // index (files/drive-index.json) remembers each file's id and u; it's refreshed from "changed since" listings
    // and rebuilt from a full listing once a day (which also removes duplicates two phones may have created).

    private const val DAY = 24L * 3600 * 1000
    private val timer = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var soonJob: kotlinx.coroutines.Job? = null

    /** A few seconds after an edit (edits come in bursts). */
    fun soon(ctx: Context) {
        if (!on) return
        soonJob?.cancel()
        soonJob = timer.launch { kotlinx.coroutines.delay(3_000); syncSoon(ctx) }
    }

    /** On opening the app: if the last sync is more than two minutes old. */
    fun syncIfStale(ctx: Context) {
        if (on && System.currentTimeMillis() - lastSync > 2 * 60_000L) syncSoon(ctx)
    }

    /** True while sync is held back for Wi-Fi (Settings → "Use mobile data for sync" off, on a metered network). */
    var waitingForWifi by mutableStateOf(false)
        private set

    /** Sync in the background. Safe to call often: runs one at a time. */
    fun syncSoon(ctx: Context? = app) {
        val c = ctx?.applicationContext ?: return
        if (!on) return
        waitingForWifi = !Net.allowed(c)
        if (waitingForWifi) return
        scope.launch {
            if (lock.isLocked) return@launch
            lock.withLock {
                withContext(Dispatchers.Main) { busy = true }
                val r = runCatching { syncNow(c) }
                withContext(Dispatchers.Main) {
                    busy = false
                    r.exceptionOrNull()?.let {
                        error = describe(it as? Exception ?: Exception(it))
                        restore.failed(offline = isOffline(it))
                    }
                }
            }
        }
    }

    /** A memo removed on this phone: its copy in Drive goes at the next sync. */
    fun forget(names: Collection<String>) {
        val c = app ?: return
        if (names.isEmpty()) return
        val p = prefs(c)
        p.edit().putStringSet("gone", (p.getStringSet("gone", emptySet()) ?: emptySet()) + names).apply()
        soon(c)
    }

    internal data class Remote(val id: String, val name: String, val created: Long, val modified: Long, val u: Long)

    private class Index(var cursor: String, var fullAt: Long, val files: MutableMap<String, Remote>)

    internal fun titleFile(id: String) = "title-$id.json"
    internal fun watchFile(id: String) = "watch-$id.json"
    private fun isItem(name: String) = name.endsWith(".json") && (name.startsWith("title-") || name.startsWith("watch-"))
    private fun isAudio(name: String) = name.endsWith(".opus") || name.endsWith(".ogg") || name.endsWith(".m4a")

    private fun indexFile(ctx: Context) = File(ctx.filesDir, "drive-index.json")

    private fun loadIndex(ctx: Context): Index = runCatching {
        val o = JSONObject(indexFile(ctx).readText())
        val files = HashMap<String, Remote>()
        o.optJSONArray("files").mapObjects { f ->
            Remote(f.getString("id"), f.getString("name"), f.optLong("c"), f.optLong("m"), f.optLong("u", -1))
        }.forEach { files[it.name] = it }
        Index(o.optString("cursor"), o.optLong("fullAt"), files)
    }.getOrElse { Index("", 0, HashMap()) }

    private fun saveIndex(ctx: Context, ix: Index) {
        val arr = org.json.JSONArray()
        ix.files.values.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("c", it.created).put("m", it.modified).put("u", it.u)) }
        val f = indexFile(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(JSONObject().put("cursor", ix.cursor).put("fullAt", ix.fullAt).put("files", arr).toString())
        tmp.renameTo(f)
    }

    private fun resetIndex(ctx: Context) {
        indexFile(ctx).delete()
    }

    private suspend fun syncNow(ctx: Context) {
        val token = token(ctx) ?: return
        val p = prefs(ctx)
        val ix = loadIndex(ctx)
        val now = System.currentTimeMillis()

        // 1. What changed in Drive (everything, once a day or on a fresh index).
        val full = ix.cursor.isBlank() || now - ix.fullAt > DAY
        val (seen, newest) = list(token, if (full) null else ix.cursor)
        if (full) {
            ix.files.clear()
            // Two phones can create the same title's file before either has seen the other's: keep the newest.
            seen.groupBy { it.name }.values.filter { it.size > 1 }.forEach { dupes ->
                dupes.sortedByDescending { maxOf(it.u, it.modified) }.drop(1).forEach { delete(token, it.id) }
            }
        }
        seen.groupBy { it.name }.forEach { (name, rs) -> ix.files[name] = rs.maxBy { maxOf(it.u, it.modified) } }
        if (newest > 0) ix.cursor = Instant.ofEpochMilli(newest - 5_000).toString() // a little overlap; re-reading is harmless
        if (full) ix.fullAt = now

        // 2. Pull: items newer in Drive than here.
        val localT = Store.titles
        val localW = Store.watches.associateBy { it.id }
        val pull = seen.filter { isItem(it.name) }.distinctBy { it.name }.map { ix.files[it.name]!! }.filter { r ->
            val local = when {
                r.name.startsWith("title-") -> localT[r.name.removePrefix("title-").removeSuffix(".json")]?.updatedAt
                else -> localW[r.name.removePrefix("watch-").removeSuffix(".json")]?.updatedAt
            }
            local == null || r.u < 0 || r.u > local
        }
        // A phone with nothing on it, about to download journal files: a first restore (0.95.30). Decided here, after
        // the listing, so it never shows for an empty Drive; cleared as soon as the downloads are merged.
        val localItems = Store.titles.size + Store.watches.size
        withContext(Dispatchers.Main) { restore.listed(localItems, pull.size) }
        val done = java.util.concurrent.atomic.AtomicInteger()
        val texts = parallel(pull) { r ->
            (r to downloadText(token, r.id)).also {
                val n = done.incrementAndGet()
                if (restore.restoring) withContext(Dispatchers.Main) { restore.progress(n) }
            }
        }
        val titles = texts.filter { it.first.name.startsWith("title-") }.mapNotNull { runCatching { Title.fromJson(JSONObject(it.second)) }.getOrNull() }
        val watches = texts.filter { it.first.name.startsWith("watch-") }.mapNotNull { runCatching { Watch.fromJson(JSONObject(it.second)) }.getOrNull() }
        withContext(Dispatchers.Main) {
            if (titles.isNotEmpty() || watches.isNotEmpty()) Store.merge(titles, watches)
            restore.merged()
        }

        // 3. Push: items newer here than in Drive.
        data class Out(val name: String, val json: String, val u: Long)
        val out = Store.titles.values.filter { it.updatedAt > (ix.files[titleFile(it.id)]?.u ?: -1) }.map { Out(titleFile(it.id), it.toJson().toString(), it.updatedAt) } +
            Store.watches.filter { it.updatedAt > (ix.files[watchFile(it.id)]?.u ?: -1) }.map { Out(watchFile(it.id), it.toJson().toString(), it.updatedAt) }
        out.chunked(100).forEach { batch ->
            parallel(batch) { o -> upload(token, o.name, o.json.toByteArray(), "application/json", ix.files[o.name]?.id, o.u) }.forEach { ix.files[it.name] = it }
            saveIndex(ctx, ix)
        }

        // chapters v1: this block. A problem with it never stops the journal's sync.
        runCatching {
            Chapters.sync(
                ix.files[Chapters.FILE]?.u,
                download = { downloadText(token, ix.files[Chapters.FILE]!!.id) },
                upload = { json, u -> ix.files[Chapters.FILE] = upload(token, Chapters.FILE, json, "application/json", ix.files[Chapters.FILE]?.id, u) },
            )
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

        // 4. Audio: forget what was deleted here, upload what's missing, clear week-old orphans.
        val gone = p.getStringSet("gone", emptySet()) ?: emptySet()
        gone.forEach { name -> ix.files.remove(name)?.let { delete(token, it.id) } }
        if (gone.isNotEmpty()) p.edit().putStringSet("gone", emptySet()).apply()
        val referenced = Store.watches.filter { !it.deleted }.flatMap { it.memos }.map { it.file }.toSet()
        val dir = Store.memoDir(ctx)
        referenced.filter { it !in ix.files }.forEach { name ->
            val f = File(dir, name)
            if (f.isFile && f.length() > 0) {
                ix.files[name] = upload(token, name, f.readBytes(), if (f.extension == "m4a") "audio/mp4" else "audio/ogg", null, -1)
            }
        }
        if (full) {
            ix.files.values.filter { isAudio(it.name) && it.name !in referenced && now - it.created > ORPHAN_MS }.toList().forEach {
                delete(token, it.id)
                ix.files.remove(it.name)
            }
        }
        saveIndex(ctx, ix)

        val memos = referenced.count { it in ix.files }
        withContext(Dispatchers.Main) {
            inDrive = memos
            lastSync = now
            error = null
            restore.synced()
        }
        p.edit().putLong("lastSync", now).putInt("inDrive", memos).apply()
    }

    /** Runs [f] over [items], eight at a time. */
    private suspend fun <A, B> parallel(items: List<A>, f: suspend (A) -> B): List<B> = kotlinx.coroutines.coroutineScope {
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        items.map { a -> async { gate.withPermit { f(a) } } }.map { it.await() }
    }

    /** Downloads a memo recorded on another phone, for playing. */
    suspend fun fetch(ctx: Context, m: Memo): Boolean {
        if (!on) return false
        downloading = m.file
        try {
            return withContext(Dispatchers.IO) {
                val token = token(ctx) ?: return@withContext false
                val q = URLEncoder.encode("name = '${m.file.replace("'", "\\'")}'", "UTF-8")
                val o = JSONObject(Http.get("$API/files?spaces=appDataFolder&q=$q&fields=files(id)", auth(token)))
                val id = o.optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
                if (id == null) {
                    error = "That memo isn't in Drive yet: open Rivedi on the phone it was recorded on"
                    return@withContext false
                }
                val dest = Store.memoFile(ctx, m)
                val tmp = File(dest.parentFile, dest.name + ".part")
                val c = open("$API/files/$id?alt=media", token)
                try {
                    if (c.responseCode != 200) throw HttpStatusException(c.responseCode)
                    c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                } finally {
                    c.disconnect()
                }
                tmp.renameTo(dest)
            }
        } catch (e: Exception) {
            error = describe(e)
            return false
        } finally {
            downloading = null
        }
    }

    /** Files changed since [since] (RFC 3339), or all of them; and the newest modification time seen. */
    private suspend fun list(token: String, since: String?): Pair<List<Remote>, Long> {
        val out = ArrayList<Remote>()
        var newest = 0L
        var page = ""
        do {
            val q = since?.let { "&q=" + URLEncoder.encode("modifiedTime > '$it'", "UTF-8") }.orEmpty()
            val url = "$API/files?spaces=appDataFolder&pageSize=1000$q&fields=nextPageToken,files(id,name,createdTime,modifiedTime,appProperties)" +
                if (page.isNotBlank()) "&pageToken=" + URLEncoder.encode(page, "UTF-8") else ""
            val o = JSONObject(retrying { Http.get(url, auth(token)) })
            o.optJSONArray("files").mapObjects { f -> remote(f) }.forEach {
                out += it
                newest = maxOf(newest, it.modified)
            }
            page = o.optString("nextPageToken")
        } while (page.isNotBlank())
        return out to newest
    }

    private fun remote(f: JSONObject) = Remote(
        f.getString("id"),
        f.optString("name"),
        runCatching { Instant.parse(f.optString("createdTime")).toEpochMilli() }.getOrDefault(0L),
        runCatching { Instant.parse(f.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L),
        f.optJSONObject("appProperties")?.optString("u")?.toLongOrNull() ?: -1,
    )

    private suspend fun downloadText(token: String, id: String): String = retrying {
        val c = open("$API/files/$id?alt=media", token)
        try {
            if (c.responseCode != 200) throw HttpStatusException(c.responseCode)
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private suspend fun delete(token: String, id: String) {
        runCatching { retrying { Http.send("DELETE", "$API/files/$id", null, auth(token)) } }
            .onFailure { if (it !is HttpStatusException || it.code != 404) throw it }
    }

    /**
     * Creates [name] in the app folder, or replaces the content of [existing] (a PATCH, sent as POST with Google's
     * method override since HttpURLConnection has no PATCH), tagging it with [u].
     */
    private suspend fun upload(token: String, name: String, bytes: ByteArray, mime: String, existing: String?, u: Long): Remote = retrying {
        val boundary = "rivedi" + System.nanoTime()
        val meta = JSONObject().put("name", name)
        if (existing == null) meta.put("parents", org.json.JSONArray().put("appDataFolder"))
        if (u >= 0) meta.put("appProperties", JSONObject().put("u", u.toString()))
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n".toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val url = (if (existing == null) "$UPLOAD/files" else "$UPLOAD/files/$existing") +
            "?uploadType=multipart&fields=id,name,createdTime,modifiedTime,appProperties"
        val c = open(url, token, "POST")
        try {
            if (existing != null) c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            c.setFixedLengthStreamingMode(head.size + bytes.size + tail.size)
            c.outputStream.use { out ->
                out.write(head)
                out.write(bytes)
                out.write(tail)
            }
            val ok = c.responseCode in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) throw HttpStatusException(c.responseCode, text)
            remote(JSONObject(text))
        } finally {
            c.disconnect()
        }
    }

    /** Drive answers 429/403 "rate limit" or 5xx under load: wait and try again, twice. */
    private suspend fun <T> retrying(f: () -> T): T {
        var wait = 1_000L
        repeat(2) {
            try {
                return f()
            } catch (e: HttpStatusException) {
                val busy = e.code == 429 || e.code >= 500 || (e.code == 403 && "ateLimitExceeded" in e.body)
                if (!busy) throw e
                kotlinx.coroutines.delay(wait)
                wait *= 3
            }
        }
        return f()
    }

    private fun open(url: String, token: String, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
        }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }

    /** Screenshot tests. */
    /** Screenshot tests: never reach Google. */
    private var seeded = false

    internal fun seed(on: Boolean, email: String = "", inDrive: Int = 0, lastSync: Long = 0, usedBytes: Long = -1L, usedMemos: Int = 0) {
        seeded = true
        restore.off()
        this.usedBytes = usedBytes
        this.usedMemos = usedMemos
        this.on = on
        this.email = email
        this.inDrive = inDrive
        this.lastSync = lastSync
        error = null
    }
}
