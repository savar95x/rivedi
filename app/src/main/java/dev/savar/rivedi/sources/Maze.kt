package dev.savar.rivedi

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * TVmaze, for shows only: proper portrait posters (Wikipedia's lead image for a series is usually a wide title card,
 * which crops badly) and the streaming and niche series Wikipedia hasn't written up yet. No key; the data is
 * CC BY-SA ("any purpose", credit TVmaze with a link: Settings → About does), images may be cached. Rate limit is
 * about 20 calls per 10 s per IP; search makes one, a show's details one.
 */
object Maze {
    private const val API = "https://api.tvmaze.com"

    data class Show(
        val id: Int,
        val name: String,
        val year: Int?,
        val poster: String,
        val imdb: String,
        val genres: List<String>,
        val type: String, // "Scripted", "Documentary", "Animation", "Reality"…
        val network: String, // "Netflix", "HBO"
        val endYear: Int? = null,
        val status: String = "", // "Running", "Ended", "To Be Determined", "In Development"
        /** Minutes in an average episode (0.93.3): TVmaze's averageRuntime, else its fixed runtime. */
        val runtime: Int? = null,
    ) {
        /** Still going (or not yet started): shown as "2022–present". */
        val ongoing get() = status == "Running" || status == "To Be Determined" || status == "In Development"

        /** "2026 documentary series · Netflix", for the search row. */
        val description: String
            get() = listOfNotNull(
                year?.toString(),
                when (type.lowercase()) {
                    "", "scripted" -> "series"
                    "documentary" -> "documentary series"
                    "animation" -> "animated series"
                    else -> "${type.lowercase()} series"
                },
            ).joinToString(" ") + if (network.isNotBlank()) " · $network" else ""
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** TVmaze's id for [t]: its own (TVmaze-only titles), else by IMDb id, else by name and year. */
    private fun showId(t: Title): Int? =
        t.id.removePrefix("custom:tvmaze-").takeIf { t.id.startsWith("custom:tvmaze-") }?.toIntOrNull()
            ?: byImdb(t.imdb)?.id
            ?: runCatching { search(t.name).firstOrNull { t.year == null || it.year == t.year }?.id }.getOrNull()

    /** The TVmaze show for a saved title (0.93.3, for its episode length), or null if TVmaze doesn't know it. */
    fun showFor(t: Title): Show? {
        val id = showId(t) ?: return null
        return runCatching { parseShow(JSONObject(Http.get("$API/shows/$id"))) }.getOrNull()
    }

    /** The show's cast in TVmaze's order (top-billed first), person names only, at most [max] (0.94). */
    fun cast(showId: Int, max: Int = 5): List<String> = parseCast(JSONArray(Http.get("$API/shows/$showId/cast")), max)

    /** [cast] for a saved title, finding its TVmaze id as [episodes] does. */
    fun castFor(t: Title): List<String> = showId(t)?.let { cast(it) } ?: emptyList()

    internal fun parseCast(a: JSONArray, max: Int = 5): List<String> =
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("person")?.optString("name")?.trim()?.takeIf { n -> n.isNotBlank() } }
            .distinct().take(max)

    /** Shows matching [q], best first (TVmaze's own search is forgiving about typos and spacing). */
    fun search(q: String): List<Show> = parseSearch(JSONArray(Http.get("$API/search/shows?q=${enc(q)}")))

    /** The show with this IMDb id, or null if TVmaze doesn't know it (it answers 404). */
    fun byImdb(imdb: String): Show? =
        if (imdb.isBlank()) null else runCatching { parseShow(JSONObject(Http.get("$API/lookup/shows?imdb=${enc(imdb)}"))) }.getOrNull()

    /**
     * Episodes in each season of [t], season 1 first (0.76, for the Watching shelf's progress). Finds the TVmaze show
     * by its id (TVmaze-only titles), else its IMDb id, else by name and year. Empty when TVmaze doesn't know it.
     */
    fun episodes(t: Title): List<Int> {
        val id = showId(t)
            ?: return emptyList()
        return parseSeasons(JSONArray(Http.get("$API/shows/$id/seasons")))
    }

    /** TVmaze's seasons list → episodes per season, in order; a season it hasn't counted yet is 0. */
    internal fun parseSeasons(a: JSONArray): List<Int> =
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .filter { it.optInt("number", 0) > 0 }
            .sortedBy { it.optInt("number") }
            .map { if (it.isNull("episodeOrder")) 0 else it.optInt("episodeOrder", 0).coerceAtLeast(0) }

    internal fun parseSearch(a: JSONArray): List<Show> =
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optJSONObject("show")?.let(::parseShow) }

    internal fun parseShow(o: JSONObject): Show? {
        val id = o.optInt("id", -1).takeIf { it > 0 } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        val image = o.optJSONObject("image")
        return Show(
            id = id,
            name = name,
            year = o.optString("premiered").take(4).toIntOrNull(),
            // "original" is the full poster (about 680 × 1000); fall back to "medium" (210 × 295).
            poster = (image?.optString("original")?.takeIf { it.startsWith("http") } ?: image?.optString("medium")?.takeIf { it.startsWith("http") })
                .orEmpty().replace("http://", "https://"),
            imdb = o.optJSONObject("externals")?.optString("imdb")?.takeIf { it.startsWith("tt") }.orEmpty(),
            genres = o.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.getString(it) } } ?: emptyList(),
            type = o.optString("type"),
            network = (o.optJSONObject("webChannel") ?: o.optJSONObject("network"))?.optString("name").orEmpty(),
            endYear = o.optString("ended").take(4).toIntOrNull(),
            status = o.optString("status").takeIf { it != "null" }.orEmpty(),
            runtime = listOf("averageRuntime", "runtime").firstNotNullOfOrNull { k -> o.optInt(k, 0).takeIf { !o.isNull(k) && it > 0 } },
        )
    }
}
