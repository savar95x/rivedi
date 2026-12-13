package dev.savar.rivedi

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class Settings(
    /** BCP-47 tag for transcription, "" = the phone's language. */
    val speechLang: String = "",
    /** Scores, in your order, with your switches (Settings → Scores). */
    val axes: List<AxisDef> = Axes.BUILT_IN,
    /** Your options per "how you watched" dimension; missing = the defaults. */
    val options: Map<String, List<String>> = emptyMap(),
    /** Saved setups. */
    val presets: List<Preset> = emptyList(),
    /**
     * Advanced logging (0.40), off by default: the extra scores and how you watched (with going in and what it asks
     * of you). Off, a log is the headline score, your voice, thoughts, state of mind and a line. Data already saved in
     * those fields is kept and still shows.
     */
    val advanced: Boolean = false,
) {
    val dimensions: List<Dimension> get() = Watching.DIMENSIONS.map { d -> options[d.id]?.let { d.copy(options = it) } ?: d }
    val activeAxes: List<AxisDef> get() = axes.filter { it.on }
    /** The headline score: the first one in your list (Engagement unless you move another up). */
    val headline: AxisDef? get() = activeAxes.firstOrNull()
    /** The scores the log offers: all you've switched on with Advanced, otherwise the headline alone. */
    val logAxes: List<AxisDef> get() = if (advanced) activeAxes else listOfNotNull(headline)
    fun headlineOf(w: Watch): Int? = headline?.let { w.scores[it.id] }
    fun axisLabel(id: String): String = axes.firstOrNull { it.id == id }?.label
        ?: Axes.BUILT_IN.firstOrNull { it.id == id }?.label ?: "Score"
}

/**
 * All journal state as Compose state, saved to files/journal.json. Deletions are kept as tombstones
 * (`deleted = true`) so they reach other devices through sync; the UI never shows them.
 */
object Store {
    var titles by mutableStateOf<Map<String, Title>>(emptyMap())
        private set
    var watches by mutableStateOf<List<Watch>>(emptyList())
        private set
    var settings by mutableStateOf(Settings())
        private set

    private var app: Context? = null
    private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null

    private fun file(ctx: Context) = File(ctx.filesDir, "journal.json")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun memoDir(ctx: Context) = File(ctx.filesDir, "memos").apply { mkdirs() }
    fun memoFile(ctx: Context, m: Memo) = File(memoDir(ctx), m.file)

    fun load(ctx: Context) {
        app = ctx.applicationContext
        if (loaded) return
        loaded = true
        val p = prefs(ctx)
        settings = Settings(
            speechLang = p.getString("speech_lang", "") ?: "",
            axes = Axes.merge(runCatching { JSONArray(p.getString("axes", "[]")).mapObjects(AxisDef::fromJson) }.getOrDefault(emptyList())),
            options = runCatching {
                val o = JSONObject(p.getString("options", "{}") ?: "{}")
                o.keys().asSequence().associateWith { o.getJSONArray(it).strings().map(Opts::key) }
            }.getOrDefault(emptyMap()),
            presets = runCatching { JSONArray(p.getString("presets", "[]")).mapObjects(Preset::fromJson) }.getOrDefault(emptyList()),
            advanced = p.getBoolean("advanced", false),
        )
        val f = file(ctx)
        if (f.exists()) runCatching { read(f.readText()) }.onSuccess { (t, w) ->
            titles = t.associateBy { it.id }
            watches = w
        }
    }

    internal fun read(text: String): Pair<List<Title>, List<Watch>> {
        val o = JSONObject(text)
        val t = o.optJSONArray("titles")?.let { a -> (0 until a.length()).mapNotNull { runCatching { Title.fromJson(a.getJSONObject(it)) }.getOrNull() } } ?: emptyList()
        val w = o.optJSONArray("watches")?.let { a -> (0 until a.length()).mapNotNull { runCatching { Watch.fromJson(a.getJSONObject(it)) }.getOrNull() } } ?: emptyList()
        return t to w
    }

    fun json(): String = JSONObject()
        .put("version", 1)
        .put("titles", JSONArray(titles.values.map { it.toJson() }))
        .put("watches", JSONArray(watches.map { it.toJson() }))
        .toString()

    /** Saves shortly after the last change, then lets sync push it. */
    private fun changed() {
        val ctx = app ?: return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(300)
            writeNow(ctx)
            Drive.soon(ctx)
        }
    }

    @Synchronized
    fun writeNow(ctx: Context) {
        val f = file(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json())
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    // ---------- reads ----------

    fun title(id: String): Title? = titles[id]?.takeUnless { it.deleted }

    /** Every live watch, newest first. */
    fun diary(): List<Watch> = watches.filter { !it.deleted && titles[it.titleId]?.deleted == false }
        .sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })

    fun watchesOf(titleId: String): List<Watch> = diary().filter { it.titleId == titleId }

    fun watchlist(): List<Title> = titles.values.filter { !it.deleted && it.onWatchlist }.sortedByDescending { it.watchlistAt }

    fun watch(id: String): Watch? = watches.firstOrNull { it.id == id && !it.deleted }

    /** Shows in progress, most recently started first. */
    fun watching(): List<Watch> = diary().filter { it.watching }

    /** The Watching shelf (0.76): shows in progress you haven't stopped, most recently touched first. */
    fun shelf(): List<Watch> = diary().filter { Shows.onShelf(it) }.sortedByDescending { it.updatedAt }

    /**
     * 3 for "Film #3 of 2026": this watch's place among the year's finished, exactly dated watches of the same
     * kind. 0 when it has no place (undated, or still watching).
     */
    fun yearNumber(w: Watch): Int {
        if (!w.dated || w.watching) return 0
        val kind = titles[w.titleId]?.kind ?: return 0
        val year = w.date.year
        return diary().filter { titles[it.titleId]?.kind == kind && it.dated && !it.watching && it.date.year == year }
            .sortedWith(compareBy<Watch> { it.day }.thenBy { it.createdAt })
            .indexOfFirst { it.id == w.id } + 1
    }

    /**
     * Has this been watched before? For films, any earlier watch counts. For shows, only an earlier watch of the
     * same season(s), so logging season 2 after season 1 isn't a "rewatch".
     */
    fun isRewatch(w: Watch): Boolean {
        val tv = titles[w.titleId]?.kind == Kind.TV
        return diary().any {
            it.titleId == w.titleId && it.id != w.id && !it.watching &&
                (it.day < w.day || (it.day == w.day && it.createdAt < w.createdAt)) &&
                (!tv || coversSame(it, w))
        }
    }

    /**
     * Every watch that [isRewatch], worked out in one pass and kept until the journal changes: the lists ask for
     * every row, and asking [isRewatch] row by row re-sorts the whole diary each time (too slow at thousands).
     */
    fun rewatchIds(): Set<String> {
        val ws = watches
        val ts = titles
        rewatchCache?.let { (w, t, ids) -> if (w === ws && t === ts) return ids }
        val ids = rewatchesOf(diary(), ts)
        rewatchCache = Triple(ws, ts, ids)
        return ids
    }

    private var rewatchCache: Triple<List<Watch>, Map<String, Title>, Set<String>>? = null

    /** [isRewatch] for a whole diary at once: per title, oldest first, so each watch only looks at the ones before it. */
    internal fun rewatchesOf(diary: List<Watch>, titles: Map<String, Title>): Set<String> {
        val out = HashSet<String>()
        diary.groupBy { it.titleId }.forEach { (id, group) ->
            if (group.size < 2) return@forEach
            val tv = titles[id]?.kind == Kind.TV
            val asc = group.sortedWith(compareBy<Watch> { it.day }.thenBy { it.createdAt })
            asc.forEachIndexed { i, w ->
                for (j in 0 until i) {
                    val e = asc[j]
                    if (!e.watching && (e.day < w.day || (e.day == w.day && e.createdAt < w.createdAt)) && (!tv || coversSame(e, w))) {
                        out += w.id
                        break
                    }
                }
            }
        }
        return out
    }

    private fun coversSame(a: Watch, b: Watch): Boolean = when {
        a.whole && b.whole -> true
        a.whole -> b.seasons.isNotEmpty()
        b.whole -> a.seasons.isNotEmpty()
        else -> a.seasons.any { it in b.seasons }
    }

    /** Finished watches this year, exact date or just the year. */
    fun countThisYear(kind: Kind, year: Int = LocalDate.now().year): Int =
        diary().count { titles[it.titleId]?.kind == kind && !it.watching && it.year == year }

    // ---------- writes ----------

    /** Adds or refreshes a title's details, keeping its watchlist state. */
    fun putTitle(t: Title) {
        val old = titles[t.id]
        val merged = t.copy(
            watchlistAt = if (old != null && !old.deleted) old.watchlistAt else t.watchlistAt,
            pinnedAt = if (old != null && !old.deleted) old.pinnedAt else t.pinnedAt,
            note = if (old != null && !old.deleted) old.note else t.note,
            // Lines are yours, not the source's: a details refresh never touches them.
            lines = if (old != null && !old.deleted) old.lines else t.lines,
            // The poster's colours stay while the poster does.
            glow = if (t.glow.isEmpty() && old != null && old.poster == t.poster) old.glow else t.glow,
            glowOf = if (t.glow.isEmpty() && old != null && old.poster == t.poster) old.glowOf else t.glowOf,
            updatedAt = System.currentTimeMillis(),
            deleted = false,
        )
        titles = titles + (t.id to merged)
        changed()
        app?.let { Imdb.lookupSoon(it, merged.imdb) }
    }

    /** A title's poster colours (0.50). Not an edit: updatedAt stays, so nothing re-uploads to Drive. */
    fun setGlow(id: String, colors: List<Int>, of: String) {
        val t = titles[id] ?: return
        if (t.poster != of) return
        titles = titles + (id to t.copy(glow = colors, glowOf = of))
        changed()
    }

    /**
     * Once (0.90): films whose poster is a scaled thumbnail of an English Wikipedia file move to the file itself
     * ([Wiki.original]), so the posters already in the journal sharpen too. Not an edit: updatedAt stays, like the
     * glow (which follows the new poster), so nothing re-uploads; every phone does the same.
     */
    fun sharpenPosters() {
        val next = titles.mapValues { (_, t) -> Wiki.original(t.poster).let { if (it == t.poster) t else t.copy(poster = it) } }
        if (next.values.zip(titles.values).none { (a, b) -> a !== b }) return
        titles = next
        changed()
    }

    /** A show's episodes per season (0.76, from TVmaze). Not an edit: updatedAt stays, like the glow. */
    /** A show's average episode from TVmaze (0.93.3), filled in the background; like the glow, no updatedAt bump. */
    fun setRuntime(id: String, minutes: Int) {
        val t = titles[id] ?: return
        if (t.runtime != null) return
        titles = titles + (id to t.copy(runtime = minutes))
        changed()
    }

    fun setEpisodes(id: String, counts: List<Int>) {
        val t = titles[id] ?: return
        if (t.seasonEpisodes == counts) return
        titles = titles + (id to t.copy(seasonEpisodes = counts))
        changed()
    }

    fun setWatchlist(id: String, on: Boolean) {
        val t = titles[id] ?: return
        if (t.onWatchlist == on) return
        titles = titles + (id to t.copy(watchlistAt = if (on) System.currentTimeMillis() else null, pinnedAt = null, updatedAt = System.currentTimeMillis()))
        changed()
    }

    /** Undo for a watchlist change (0.93.1): puts back when it was added and its pin, as [before] had them. */
    fun restoreWatchlist(before: Title) {
        val t = titles[before.id] ?: return
        titles = titles + (before.id to t.copy(watchlistAt = before.watchlistAt, pinnedAt = before.pinnedAt, updatedAt = System.currentTimeMillis()))
        changed()
    }

    /** Pinned titles sit above the rest of the watchlist, whatever the sort. Only for titles on it. */
    fun setPinned(id: String, on: Boolean) {
        val t = titles[id]?.takeIf { it.onWatchlist } ?: return
        if ((t.pinnedAt != null) == on) return
        titles = titles + (id to t.copy(pinnedAt = if (on) System.currentTimeMillis() else null, updatedAt = System.currentTimeMillis()))
        changed()
    }

    /** Adds a line to a title, or replaces the one with the same id. */
    fun saveLine(titleId: String, line: Line) {
        val t = titles[titleId] ?: return
        val i = t.lines.indexOfFirst { it.id == line.id }
        val lines = if (i < 0) t.lines + line else t.lines.toMutableList().also { it[i] = line }
        titles = titles + (titleId to t.copy(lines = lines, updatedAt = System.currentTimeMillis()))
        changed()
    }

    fun deleteLine(titleId: String, lineId: String) {
        val t = titles[titleId] ?: return
        if (t.lines.none { it.id == lineId }) return
        titles = titles + (titleId to t.copy(lines = t.lines.filterNot { it.id == lineId }, updatedAt = System.currentTimeMillis()))
        changed()
    }

    /** Every line you've kept, newest first, with its title. */
    fun lines(): List<Pair<Title, Line>> =
        titles.values.filter { !it.deleted }.flatMap { t -> t.lines.map { t to it } }.sortedByDescending { it.second.createdAt }

    fun setNote(id: String, note: String) {
        val t = titles[id] ?: return
        if (t.note == note) return
        titles = titles + (id to t.copy(note = note, updatedAt = System.currentTimeMillis()))
        changed()
    }

    fun saveWatch(w: Watch) {
        val now = System.currentTimeMillis()
        // How long it waited (0.45): if it's on the watchlist as you log it, keep when it went on.
        val listed = w.listedAt ?: titles[w.titleId]?.takeIf { it.onWatchlist }?.watchlistAt
        val saved = w.copy(updatedAt = now, listedAt = listed, scoredAt = stamp(watches.firstOrNull { it.id == w.id }, w, now))
        watches = watches.filter { it.id != w.id } + saved
        // Logged it: it's watched, so it leaves the watchlist.
        titles[w.titleId]?.takeIf { it.onWatchlist }?.let {
            titles = titles + (it.id to it.copy(watchlistAt = null, pinnedAt = null, updatedAt = now))
        }
        changed()
    }

    /**
     * When each score was given: a score that's new or changed since the saved copy gets [now]; one left alone keeps
     * its time; a cleared one loses it. Memorable is meant to come days later, so its time is worth having.
     */
    internal fun stamp(before: Watch?, after: Watch, now: Long): Map<String, Long> =
        after.scores.keys.mapNotNull { k ->
            val t = if (before != null && before.scores[k] == after.scores[k]) before.scoredAt[k] else now
            t?.let { k to it }
        }.toMap()

    fun deleteWatch(id: String) {
        val ctx = app
        val w = watches.firstOrNull { it.id == id } ?: return
        if (ctx != null) w.memos.forEach { memoFile(ctx, it).delete() }
        Drive.forget(w.memos.map { it.file })
        watches = watches.map { if (it.id == id) it.copy(deleted = true, memos = emptyList(), updatedAt = System.currentTimeMillis()) else it }
        changed()
    }

    /** Removes the title and every watch of it. */
    fun deleteTitle(id: String) {
        watches.filter { it.titleId == id && !it.deleted }.forEach { deleteWatch(it.id) }
        titles[id]?.let { titles = titles + (id to it.copy(deleted = true, watchlistAt = null, pinnedAt = null, updatedAt = System.currentTimeMillis())) }
        changed()
    }

    fun updateSettings(ctx: Context, f: (Settings) -> Settings) {
        settings = f(settings)
        val s = settings
        prefs(ctx).edit().remove("tmdb")
            .putString("speech_lang", s.speechLang)
            .putString("axes", JSONArray(s.axes.map { it.toJson() }).toString())
            .putString("options", JSONObject().apply { s.options.forEach { (k, v) -> put(k, JSONArray(v)) } }.toString())
            .putString("presets", JSONArray(s.presets.map { it.toJson() }).toString())
            .putBoolean("advanced", s.advanced)
            .apply()
    }

    /**
     * Last write wins, per item. Memos are merged rather than replaced: their audio only exists on the phone
     * that recorded it, so a newer edit from another device must not drop them.
     */
    fun merge(remoteTitles: List<Title>, remoteWatches: List<Watch>): Int {
        var n = 0
        val t = titles.toMutableMap()
        for (r in remoteTitles) {
            val l = t[r.id]
            if (l == null || r.updatedAt > l.updatedAt) {
                // Colours are worked out per phone: keep ours if the incoming copy has none for the same poster.
                t[r.id] = if (l != null && r.glow.isEmpty() && l.poster == r.poster) r.copy(glow = l.glow, glowOf = l.glowOf) else r
                n++
            }
        }
        val w = watches.associateBy { it.id }.toMutableMap()
        for (r in remoteWatches) {
            val l = w[r.id]
            if (l == null || r.updatedAt > l.updatedAt) {
                val memos = if (l == null || r.deleted) r.memos else (r.memos + l.memos).distinctBy { it.file }
                w[r.id] = r.copy(memos = memos)
                n++
            }
        }
        if (n > 0) {
            titles = t
            watches = w.values.toList()
            changed()
        }
        return n
    }

    /** Screenshots and tests only. */
    fun seed(t: List<Title>, w: List<Watch>, s: Settings = Settings()) {
        loaded = true
        titles = t.associateBy { it.id }
        watches = w
        settings = s
    }
}
