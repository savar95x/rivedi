package dev.savar.rivedi

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * **Hires v1 (1.0.3, the owner's ask, "just for the time being"): sharper film posters from IMDb.**
 *
 * NOT FOR A PUBLIC RELEASE. Wikipedia keeps film posters at about 220 to 300 px (fair use), so films looked soft
 * next to shows (TVmaze). This takes a film's poster from IMDb instead, keyed by the film's IMDb id (`Title.imdb`):
 * IMDb's search-suggestion endpoint (`v3.sg.media-imdb.com/suggestion/x/<tconst>.json`, undocumented, no key) gives
 * the poster's image on Amazon's CDN (`m.media-amazon.com`, usually 2000+ px), asked for at the width needed with
 * the CDN's `._V1_SX<width>.jpg` suffix. Neither is licensed for use in an app: IMDb's terms allow personal,
 * non-commercial use only, and the art belongs to the studios. Fine for the owner's own build, not for a launch.
 *
 * Nothing in the journal changes: `Title.poster` stays the Wikipedia URL (synced, the cache's key, the glow's key).
 * Only the download behind it changes, in [Images] (`HiresV1.source`, `HiresV1.wants`, `HiresV1.fetched`), so the
 * disk copy of a film is IMDb's picture stored under the Wikipedia URL's name. Shows are untouched (TVmaze is crisp).
 * When IMDb has nothing, or can't be reached, the Wikipedia poster is used as before.
 *
 * **To drop it** (a public release): delete this file, the `HiresV1` lines in `ui/Posters.kt` (search "HiresV1"),
 * its test, its CLAUDE.md line, and bump `PosterDisk`'s one-time wipe (or leave the IMDb copies to age out of the
 * cache). Nothing else refers to it.
 */
object HiresV1 {
    /** The switch: false and Rivedi is back to Wikipedia's film posters (already-stored IMDb copies stay until evicted). */
    const val ON = true

    internal const val SUGGEST = "https://v3.sg.media-imdb.com/suggestion/x/"
    private const val PREFS = "posters"
    private const val DONE = "hires_v1" // file names already fetched through hires v1 (or found to have no IMDb poster)

    private val lock = Mutex()
    private var loaded = false

    /** tconst → IMDb's full-size image URL, or "" when IMDb has no poster for it. Not synced: each phone asks once. */
    private val images = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun mapFile(ctx: Context) = File(ctx.filesDir, "hires-v1.json")

    /** The film behind a poster URL: Wikipedia poster URL → tconst, for films in the journal with an IMDb id. */
    @Volatile private var index: Pair<Map<String, Title>, Map<String, String>>? = null

    internal fun tconstFor(url: String): String? {
        if (!ON || url.isBlank()) return null
        val titles = Store.titles
        val cached = index
        val map = if (cached != null && cached.first === titles) cached.second else
            titles.values.asSequence()
                .filter { !it.deleted && it.kind == Kind.MOVIE && it.imdb.startsWith("tt") && it.poster.isNotBlank() }
                .associate { it.poster to it.imdb }
                .also { index = titles to it }
        return map[url]
    }

    /**
     * Where to download [url] from at [width] px: IMDb's image when [url] is a film's poster and IMDb has one, else
     * null (use [url]). Asks IMDb once per film (network), then remembers the answer.
     */
    suspend fun source(ctx: Context, url: String, width: Int): String? {
        val id = tconstFor(url) ?: return null
        val image = imageFor(ctx.applicationContext, id) ?: return null
        return sized(image, width)
    }

    /** A stored copy of [url] that came from Wikipedia while IMDb may have a sharper one: download it again. */
    fun wants(ctx: Context, fileName: String, url: String): Boolean {
        if (tconstFor(url) == null) return false
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(DONE, null)?.contains(fileName) != true
    }

    /** IMDb was asked about [url]'s film and has no poster for it. */
    fun none(url: String): Boolean = tconstFor(url)?.let { images[it] == "" } == true

    /** [fileName] now holds the IMDb copy, or IMDb has none: don't download it again. */
    fun fetched(ctx: Context, fileName: String) = synchronized(this) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = HashSet(prefs.getStringSet(DONE, emptySet()).orEmpty())
        if (set.add(fileName)) prefs.edit().putStringSet(DONE, set).apply()
    }

    /** IMDb's image for [tconst]: from the saved map, else asked once. Null: none, or IMDb couldn't be reached. */
    private suspend fun imageFor(ctx: Context, tconst: String): String? {
        lock.withLock {
            if (!loaded) {
                loaded = true
                runCatching {
                    val o = JSONObject(mapFile(ctx).readText())
                    o.keys().forEach { images[it] = o.getString(it) }
                }
            }
        }
        images[tconst]?.let { return it.ifBlank { null } }
        val found = runCatching { parse(Http.get("$SUGGEST$tconst.json"), tconst) }.getOrElse { return null } // offline: try again later
        images[tconst] = found.orEmpty()
        lock.withLock {
            runCatching {
                val o = JSONObject()
                images.forEach { (k, v) -> o.put(k, v) }
                mapFile(ctx).writeText(o.toString())
            }
        }
        return found
    }

    /** Pure (tested): the poster image of [tconst] in IMDb's suggestion answer, or null. */
    internal fun parse(json: String, tconst: String): String? {
        val d = JSONObject(json).optJSONArray("d") ?: return null
        for (i in 0 until d.length()) {
            val e = d.optJSONObject(i) ?: continue
            if (e.optString("id") != tconst) continue
            val url = e.optJSONObject("i")?.optString("imageUrl").orEmpty()
            return url.takeIf { it.startsWith("https://") }
        }
        return null
    }

    /**
     * Pure (tested): Amazon's image at [width] px wide: the part after `._V1_` swapped for `SX<width>`
     * (`…@._V1_.jpg` → `…@._V1_SX600.jpg`). A URL without `._V1_` is returned as it is.
     */
    internal fun sized(url: String, width: Int): String {
        val at = url.lastIndexOf("._V1_")
        if (at < 0 || width <= 0) return url
        return url.substring(0, at) + "._V1_SX$width.jpg"
    }
}
