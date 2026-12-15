package dev.savar.rivedi

import org.json.JSONObject

/**
 * The little a title page shows beyond the basics: Rotten Tomatoes and Metacritic scores, the trailer and the
 * IMDb id (for [Imdb]'s rating). Read from the same Wikidata entity [Wiki.details] already fetches and saved on
 * the [Title], so the page never waits or shifts. Deliberately small: Rivedi is a logger, not an encyclopedia (the
 * owner turned down cast, crew, awards and the like as "just a browser").
 */
data class TitleExtras(val trailer: String = "", val scores: List<Score> = emptyList(), val imdb: String = "", val released: String = "")

object Extras {
    /** Reads a Wikidata entity's statements, preferred rank first, deprecated ones skipped. */
    internal class Claims(entity: JSONObject) {
        private val c = entity.optJSONObject("claims") ?: JSONObject()

        fun statements(p: String): List<JSONObject> {
            val arr = c.optJSONArray(p) ?: return emptyList()
            return (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.optString("rank") != "deprecated" }
                .sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }
        }

        fun value(st: JSONObject): Any? = st.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.opt("value")
        fun string(p: String): String = statements(p).firstNotNullOfOrNull { value(it) as? String }.orEmpty()

        fun qualifiers(st: JSONObject, q: String): List<Any> {
            val arr = st.optJSONObject("qualifiers")?.optJSONArray(q) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optJSONObject("datavalue")?.opt("value") }
        }

        fun qualifierId(st: JSONObject, q: String): String? = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("id") }
        fun qualifierTime(st: JSONObject, q: String): String = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("time") }.orEmpty()
    }

    // IMDb's own ratings come from [Imdb]; Wikidata rarely has them anyway.
    private val REVIEWERS = mapOf("Q105584" to "Rotten Tomatoes", "Q150248" to "Metacritic")
    private val ORDER = listOf("Rotten Tomatoes", "Metacritic")

    internal fun parse(entity: JSONObject): TitleExtras {
        val c = Claims(entity)
        // The newest score per site. Rotten Tomatoes can list an audience score too; the Tomatometer is the one
        // written as a plain percentage.
        val scores = c.statements("P444").mapNotNull { st ->
            val v = c.value(st) as? String ?: return@mapNotNull null
            val site = c.qualifierId(st, "P447")?.let { REVIEWERS[it] } ?: return@mapNotNull null
            Triple(site, v, c.qualifierTime(st, "P585"))
        }.groupBy { it.first }.mapNotNull { (site, list) ->
            val pick = list.filter { site != "Rotten Tomatoes" || Regex("""^\d+%$""").matches(it.second.trim()) }.ifEmpty { list }
                .maxByOrNull { it.third } ?: return@mapNotNull null
            Score(site, cleanScore(site, pick.second))
        }.sortedBy { ORDER.indexOf(it.source) }
        return TitleExtras(trailer = c.string("P1651"), scores = scores, imdb = c.string("P345"), released = released(c))
    }

    private const val INDIA = "Q668"
    private const val USA = "Q30"

    /**
     * The release date people here would go by: India's (P577 with place of publication P291 = India) if Wikidata has
     * it, else the US's, else the earliest listed (often a festival premiere); for shows, the first air date (P580).
     * As precise as Wikidata is: "2026-11-26", "2026-11" or "2026".
     */
    internal fun released(c: Claims): String {
        data class D(val iso: String, val place: String?)
        fun dates(p: String) = c.statements(p).mapNotNull { st ->
            val v = c.value(st) as? JSONObject ?: return@mapNotNull null
            val time = v.optString("time").removePrefix("+")
            val iso = when (v.optInt("precision", 11)) {
                in 11..14 -> time.take(10)
                10 -> time.take(7)
                9 -> time.take(4)
                else -> return@mapNotNull null
            }
            if (iso.length < 4 || iso.startsWith("0000")) null else D(iso, c.qualifierId(st, "P291"))
        }
        val all = dates("P577").ifEmpty { dates("P580") }
        return (all.filter { it.place == INDIA }.minByOrNull { it.iso }
            ?: all.filter { it.place == USA }.minByOrNull { it.iso }
            ?: all.minByOrNull { it.iso })?.iso.orEmpty()
    }

    internal fun cleanScore(site: String, v: String): String = when (site) {
        "Metacritic" -> v.substringBefore("/").trim()
        else -> v.trim()
    }
}
