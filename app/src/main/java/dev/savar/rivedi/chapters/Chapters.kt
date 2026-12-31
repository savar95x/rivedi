package dev.savar.rivedi

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/*
 * CHAPTERS V1: the owner's trial, built so it can be taken out in one go when he says "remove chapters v1".
 * To remove it: delete this folder, then every line or block marked "chapters v1" elsewhere (grep finds them all: app
 * and tests, CLAUDE.md and DESIGN.md too). Nothing of it is in the journal: chapters live in their own chapters.json, on
 * the phone, in Drive and in a backup, and entries only fall in one by their date. A left-over file is ignored.
 */

/**
 * A stretch of your life with a name, "Waiting on TransUnion": what you watch in those days belongs to it, with nothing
 * to tag. [to] is null while it's going on. Days are epoch days, both ends included.
 */
data class Chapter(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val from: Long,
    val to: Long? = null,
    /** What was going on, in your words. */
    val about: String = "",
    /** How it ended. */
    val ending: String = "",
    /** When you last said it's still going ([Chapters.due]). */
    val askedAt: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
) {
    val open get() = to == null
    fun covers(w: Watch): Boolean = w.dated && w.day >= from && (to == null || w.day <= to)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("from", from).putOpt("to", to).put("about", about)
        .put("ending", ending).put("askedAt", askedAt).put("createdAt", createdAt).put("updatedAt", updatedAt).put("deleted", deleted)

    companion object {
        fun fromJson(o: JSONObject) = Chapter(
            o.getString("id"), o.optString("name"), o.getLong("from"), if (o.has("to") && !o.isNull("to")) o.getLong("to") else null,
            o.optString("about"), o.optString("ending"), o.optLong("askedAt"), o.optLong("createdAt"), o.optLong("updatedAt"), o.optBoolean("deleted"),
        )
    }
}

object Chapters {
    const val FILE = "chapters.json"
    private const val MONTH = 30L * 24 * 3600 * 1000

    /** Every chapter, deleted ones too (they have to reach your other phone). Screens use [list]. */
    var all by mutableStateOf<List<Chapter>>(emptyList())
        private set
    private var app: Context? = null
    /** The copy in Drive this phone has already read, by its stamp; and whether this phone has something Drive hasn't. */
    private var seen = -1L
    private var dirty = false

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun load(ctx: Context) {
        app = ctx.applicationContext
        val f = file(ctx)
        if (!f.exists()) return
        runCatching {
            val o = JSONObject(f.readText())
            all = read(o.toString())
            seen = o.optLong("seen", -1)
            dirty = o.optBoolean("dirty")
        }
    }

    private fun write() {
        val f = file(app ?: return)
        val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(JSONObject(text(all)).put("seen", seen).put("dirty", dirty).toString())
        tmp.renameTo(f)
    }

    fun text(cs: List<Chapter>): String = JSONObject().put("v", 1).put("chapters", JSONArray(cs.map { it.toJson() })).toString()
    fun read(text: String): List<Chapter> = JSONObject(text).optJSONArray("chapters").mapObjects { o -> runCatching { Chapter.fromJson(o) }.getOrNull() }.filterNotNull()

    // ---------- reading ----------

    /** The ones going on first, then the latest. */
    fun list(): List<Chapter> = all.filter { !it.deleted }.sortedWith(compareByDescending<Chapter> { it.open }.thenByDescending { it.from }.thenByDescending { it.createdAt })
    fun get(id: String): Chapter? = all.firstOrNull { it.id == id && !it.deleted }
    /** The chapters a watch falls in. Life overlaps, so there can be more than one. */
    fun of(w: Watch): List<Chapter> = list().filter { it.covers(w) }
    fun watches(c: Chapter, diary: List<Watch> = Store.diary()): List<Watch> =
        diary.filter { !it.watching && c.covers(it) }.sortedWith(compareByDescending<Watch> { it.day }.thenByDescending { it.createdAt })

    /** One that's been going on for a month since you started it or last said so: the Diary asks if it still is. */
    fun due(cs: List<Chapter> = list(), now: Long = System.currentTimeMillis()): Chapter? =
        cs.filter { it.open && now - maxOf(it.createdAt, it.askedAt) > MONTH }.minByOrNull { maxOf(it.createdAt, it.askedAt) }

    /** "10 Nov – 1 Dec 2026", "10 Nov 2026 – now". */
    fun dates(c: Chapter): String {
        val a = LocalDate.ofEpochDay(c.from)
        val b = c.to?.let(LocalDate::ofEpochDay) ?: return FULL.format(a) + " – now"
        if (a == b) return FULL.format(a)
        return (if (a.year == b.year) SHORT else FULL).format(a) + " – " + FULL.format(b)
    }

    private val FULL = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    fun day(d: Long): String = FULL.format(LocalDate.ofEpochDay(d))

    // ---------- changing ----------

    fun save(c: Chapter) {
        val new = c.copy(updatedAt = System.currentTimeMillis(), deleted = false)
        all = all.filter { it.id != c.id } + new
        changed()
    }

    fun delete(id: String) {
        all = all.map { if (it.id == id) it.copy(deleted = true, updatedAt = System.currentTimeMillis()) else it }
        changed()
    }

    /** "Yes, still going": asked again in a month. */
    fun stillGoing(id: String) { get(id)?.let { save(it.copy(askedAt = System.currentTimeMillis())) } }

    private fun changed() {
        dirty = true
        write()
        app?.let { Drive.soon(it) }
    }

    /** The newer copy of each chapter wins. */
    fun merged(a: List<Chapter>, b: List<Chapter>): List<Chapter> = (a + b).groupBy { it.id }.values.map { cs -> cs.maxBy { it.updatedAt } }

    /** From a backup. */
    fun import(text: String) {
        all = merged(all, read(text))
        changed()
    }

    /** One small file in Drive, read when it isn't the copy this phone knows, written when this phone has something new. */
    suspend fun sync(remote: Long?, download: suspend () -> String, upload: suspend (json: ByteArray, stamp: Long) -> Unit) {
        if (remote != null && remote != seen) {
            val theirs = read(download())
            withContext(Dispatchers.Main) {
                all = merged(all, theirs)
                dirty = all.toSet() != theirs.toSet()
                seen = remote
                write()
            }
        }
        if (!dirty && (remote != null || all.isEmpty())) return
        val mine = all
        val stamp = System.currentTimeMillis()
        upload(text(mine).toByteArray(), stamp)
        withContext(Dispatchers.Main) {
            seen = stamp
            dirty = all != mine // changed while it went up
            write()
        }
    }

    /** Tests and screenshots only. */
    internal fun seed(cs: List<Chapter>) { all = cs; seen = -1; dirty = false }
}
