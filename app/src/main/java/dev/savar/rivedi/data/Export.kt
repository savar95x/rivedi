package dev.savar.rivedi

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * One plain JSON file of the whole journal, for a notebook (pandas, etc). Not a backup (no audio, and it is never
 * read back in): a flat, documented shape that stays put while the app's own format moves. See
 * docs/export-schema.md, and bump [SCHEMA] with any change that breaks a reader.
 */
object Export {
    const val SCHEMA = 2 // 2 (app 0.40): verdict tiers deleted (`tiers`, `tier`); lines gain `watchId`

    fun fileName(): String = "Rivedi-export-" + java.time.LocalDate.now() + ".json"

    suspend fun write(ctx: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
            val o = withContext(Dispatchers.Main) { json(Store.titles.values.toList(), Store.watches, Store.settings, System.currentTimeMillis(), app) }
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(o.toString(2).toByteArray()) }
            val n = o.getJSONArray("watches").length()
            "Exported $n ${if (n == 1) "watch" else "watches"}"
        }
    }

    private fun iso(ms: Long): Any = if (ms > 0) Instant.ofEpochMilli(ms).toString() else JSONObject.NULL

    /** The export itself. Deleted items are left out. Pure, so tests pin the shape. */
    fun json(titles: List<Title>, watches: List<Watch>, settings: Settings, now: Long, app: String): JSONObject {
        val live = titles.filter { !it.gone }
        val liveIds = live.map { it.id }.toSet()
        val ws = watches.filter { !it.gone && it.titleId in liveIds }
        // Watch order per title (1 = first time), by when it was watched, then when it was logged. Undated watches
        // sort first: "sometime before" is the usual meaning.
        val number = HashMap<String, Int>()
        ws.groupBy { it.titleId }.values.forEach { list ->
            list.sortedWith(compareBy<Watch> { if (it.precision == Precision.UNKNOWN) Long.MIN_VALUE else it.day }.thenBy { it.createdAt })
                .forEachIndexed { i, w -> number[w.id] = i + 1 }
        }
        return JSONObject()
            .put("schema", "rivedi-export").put("schemaVersion", SCHEMA)
            .put("exportedAt", iso(now)).put("app", app)
            .put("scoreScale", JSONObject().put("version", Scores.SCALE_VERSION).put("unit", "tenths").put("min", 0).put("max", 100))
            .put("axes", JSONArray(settings.axes.map { JSONObject().put("id", it.id).put("label", it.label).put("on", it.on).put("custom", it.custom) }))
            .put("titles", JSONArray(live.sortedBy { it.name.lowercase() }.map { t ->
                JSONObject()
                    .put("id", t.id).put("kind", t.kind.name).put("name", t.name)
                    .put("year", t.year ?: JSONObject.NULL).put("released", t.released.ifBlank { null } ?: JSONObject.NULL)
                    .put("wikidataQid", t.qid.ifBlank { null } ?: JSONObject.NULL)
                    .put("imdbId", t.imdb.ifBlank { null } ?: JSONObject.NULL)
                    .put("wikipedia", t.wiki.ifBlank { null } ?: JSONObject.NULL)
                    .put("credit", t.credit.ifBlank { null } ?: JSONObject.NULL)
                    .put("peopleQids", JSONArray(t.people))
                    .put("genres", JSONArray(t.genres)).put("countries", JSONArray(t.countries)).put("languages", JSONArray(t.languages))
                    .put("lines", JSONArray(t.lines.map { JSONObject().put("text", it.text).put("who", it.who).put("note", it.note).put("savedAt", iso(it.createdAt)).put("watchId", it.watchId.ifBlank { null } ?: JSONObject.NULL).put("starredAt", it.starredAt?.let { s -> iso(s) } ?: JSONObject.NULL) }))
                    .put("runtimeMin", t.runtime ?: JSONObject.NULL).put("seasons", t.seasons ?: JSONObject.NULL)
                    .put("onWatchlistSince", t.watchlistAt?.let(::iso) ?: JSONObject.NULL)
                    .put("updatedAt", iso(t.updatedAt))
            }))
            .put("watches", JSONArray(ws.sortedWith(compareBy<Watch> { it.day }.thenBy { it.createdAt }).map { w ->
                val n = number[w.id] ?: 1
                JSONObject()
                    .put("id", w.id).put("titleId", w.titleId)
                    .put("watchedAt", when (w.precision) {
                        Precision.DAY -> w.date.toString()
                        Precision.YEAR -> w.date.year.toString()
                        Precision.UNKNOWN -> JSONObject.NULL
                    })
                    .put("datePrecision", w.precision.name)
                    .put("loggedAt", iso(w.createdAt)).put("updatedAt", iso(w.updatedAt))
                    .put("watchNumber", n).put("isRewatch", n > 1)
                    .put("isBackfill", w.backfill).put("scaleVersion", w.scaleVersion)
                    .put("listedAt", w.listedAt?.let(::iso) ?: JSONObject.NULL)
                    .put("stillWatching", w.watching)
                    .put("overall", w.scores["overall"] ?: JSONObject.NULL)
                    .put("engagement", w.scores["engagement"] ?: JSONObject.NULL)
                    .put("memorable", w.scores["memorable"] ?: JSONObject.NULL)
                    .put("overallRatedAt", w.scoredAt["overall"]?.let(::iso) ?: JSONObject.NULL)
                    .put("engagementRatedAt", w.scoredAt["engagement"]?.let(::iso) ?: JSONObject.NULL)
                    .put("memorableRatedAt", w.scoredAt["memorable"]?.let(::iso) ?: JSONObject.NULL)
                    .put("scores", JSONObject(w.scores as Map<*, *>))
                    .put("scoredAt", JSONObject().apply { w.scoredAt.forEach { (k, v) -> put(k, iso(v)) } })
                    .put("context", JSONObject(w.context as Map<*, *>))
                    .put("wanted", w.wanted.ifBlank { null } ?: JSONObject.NULL)
                    .put("energy", w.energy.ifBlank { null } ?: JSONObject.NULL)
                    .put("effort", w.effort.ifBlank { null } ?: JSONObject.NULL)
                    .put("bestWith", w.bestWith.ifBlank { null } ?: JSONObject.NULL)
                    .put("seasons", JSONArray(w.seasons)).put("wholeShow", w.whole)
                    .put("episodes", w.episodes.ifBlank { null } ?: JSONObject.NULL)
                    .put("mood", w.mood).put("thoughts", w.thoughts).put("why", w.why).put("storyLine", w.line)
                    .put("memos", JSONArray(w.memos.map { JSONObject().put("file", it.file).put("durationMs", it.durationMs).put("recordedAt", iso(it.createdAt)) }))
            }))
    }
}
