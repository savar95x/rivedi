package dev.savar.rivedi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer

/**
 * Film and show data from Wikipedia + Wikidata: no key, no account, open data (Wikidata is CC0), and served from
 * Wikimedia's servers, which work in India.
 *
 * - Search: several asks at once, merged and ranked by how well the title matches what you typed (see [search]):
 *   full-text search limited to film and TV pages, Wikipedia's as-you-type title search (forgiving about typos and
 *   words in the middle), the query re-spaced ("spiderverse" → "spider verse"), and TVmaze for shows. Each comes
 *   back with short descriptions ("2014 film by Christopher Nolan"), which decide film vs show.
 * - Details: Wikidata claims (year, director / creator, runtime, genres, seasons), the names behind them, and the
 *   article's opening sentences.
 * - Posters: the article's lead image. Wikipedia's image API hides non-free files unless asked (`pilicense=any`),
 *   and film posters are non-free, so they're also low resolution (usually 200 to 300 px wide).
 */
object Wiki {
    private const val WP = "https://en.wikipedia.org/w/api.php"
    private const val WD = "https://www.wikidata.org/w/api.php"

    data class Hit(
        val kind: Kind,
        val qid: String,
        val wiki: String,
        val name: String,
        val year: Int?,
        val poster: String,
        val description: String,
        val maze: Int? = null, // TVmaze id, for shows
        val imdb: String = "",
        val genres: List<String> = emptyList(),
        val endYear: Int? = null,
        val ongoing: Boolean = false,
        val runtime: Int? = null, // a show's average episode, from TVmaze (0.93.3)
    ) {
        // A show only TVmaze knows has no Wikidata id: it's kept as a hand-added title (linkable later).
        val id get() = if (qid.isNotBlank()) idFor(qid) else "custom:tvmaze-$maze"
    }

    fun idFor(qid: String) = "wd:$qid"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------- search ----------

    private const val PAGE_PROPS = "&prop=pageimages%7Cpageprops%7Cdescription&ppprop=wikibase_item" +
        "&piprop=thumbnail&pithumbsize=1000&pilicense=any&pilimit=20"

    /**
     * Films and shows for what you typed, best first. Asks in parallel and merges:
     * - full-text search on pages with a film or a TV infobox ("pianist" → The Pianist, not the people);
     * - Wikipedia's title completion with typo tolerance and mid-title matches ("eternal sun", "pianst");
     * - for one long word, the same with a space at each point ("spiderverse" → "spider verse");
     * - TVmaze for shows: its posters replace Wikipedia's title cards, and it adds series Wikipedia lacks.
     * If that finds little, a typo-tolerant full-text round follows. Ranked by how the title matches the query
     * (exact, then starts with, then contains, ignoring case, punctuation, accents and a leading "the"), then by how
     * high the sources put it.
     */
    suspend fun search(query: String): List<Hit> = coroutineScope {
        val q = query.trim()
        fun <T> ask(block: () -> List<T>) = async(Dispatchers.IO) { runCatching(block) }
        val film = ask { fullText("$q hastemplate:\"Infobox film\"", Kind.MOVIE) }
        val tv = ask { fullText("$q hastemplate:\"Infobox television\"", Kind.TV) }
        val titles = ask { completion(q) }
        val respaced = respaced(q)?.let { r -> ask { fullText(r, null) } }
        val maze = ask { Maze.search(q) }
        var wiki = listOfNotNull(film, tv, titles, respaced).map { it.await() }
        val shows = maze.await()
        if (wiki.all { it.isFailure } && shows.isFailure) throw wiki.first().exceptionOrNull()!!
        var merged = merge(q, wiki.map { it.getOrDefault(emptyList()) }, shows.getOrDefault(emptyList()))
        if (merged.size < 3) {
            // Few hits: try again forgiving typos in each word ("interstelar", "shawshenk").
            fuzzy(q)?.let { f ->
                val more = listOf(ask { fullText("$f hastemplate:\"Infobox film\"", Kind.MOVIE) }, ask { fullText("$f hastemplate:\"Infobox television\"", Kind.TV) })
                wiki = wiki + more.map { it.await() }
                merged = merge(q, wiki.map { it.getOrDefault(emptyList()) }, shows.getOrDefault(emptyList()))
            }
        }
        merged
    }

    private fun fullText(search: String, kind: Kind?): List<Hit> = parseSearch(
        JSONObject(Http.get("$WP?action=query&format=json&formatversion=2&redirects=1&generator=search&gsrnamespace=0&gsrlimit=20&gsrsearch=${enc(search)}$PAGE_PROPS")),
        kind,
    )

    // "fuzzy-subphrases": typo-tolerant, and matches from any word of a title, not only the first.
    private fun completion(q: String): List<Hit> = parseSearch(
        JSONObject(Http.get("$WP?action=query&format=json&formatversion=2&redirects=1&generator=prefixsearch&gpsnamespace=0&gpslimit=20&gpsprofile=fuzzy-subphrases&gpssearch=${enc(q)}$PAGE_PROPS")),
        null,
    )

    /** One long word with a space tried at each point, as one OR search: "spiderverse" → "spider verse" (and the rest, which find nothing). */
    internal fun respaced(q: String): String? {
        if (q.contains(' ') || q.length < 6 || !q.all { it.isLetterOrDigit() }) return null
        return (3..q.length - 3).joinToString(" OR ") { "\"${q.take(it)} ${q.drop(it)}\"" }
    }

    /** Each word of four or more letters with Lucene's "~" (one or two typos), or null when that changes nothing. */
    internal fun fuzzy(q: String): String? {
        val words = q.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.none { it.length >= 4 && it.all(Char::isLetterOrDigit) }) return null
        return words.joinToString(" ") { if (it.length >= 4 && it.all(Char::isLetterOrDigit)) "$it~" else it }
    }

    /** Lowercase, no accents or punctuation or spaces, "&" as "and": "Spider-Man: Into the Spider-Verse" → "spidermanintothespiderverse". */
    internal fun squash(s: String): String =
        Normalizer.normalize(s.lowercase().replace("&", " and "), Normalizer.Form.NFD).filter { it in 'a'..'z' || it in '0'..'9' }

    private val ARTICLE = Regex("""^\s*(the|a|an)\s+""", RegexOption.IGNORE_CASE)

    /** 3 exact, 2 starts with, 1 contains, 0 neither; a leading "the", "a" or "an" on either side doesn't count. */
    internal fun matchScore(name: String, q: String): Int {
        val n = listOf(squash(name), squash(name.replace(ARTICLE, "")))
        val w = listOf(squash(q), squash(q.replace(ARTICLE, ""))).filter { it.isNotEmpty() }
        if (w.isEmpty()) return 0
        return when {
            n.any { a -> w.any { a == it } } -> 3
            n.any { a -> w.any { a.startsWith(it) } } -> 2
            n.any { a -> w.any { a.contains(it) } } -> 1
            else -> 0
        }
    }

    /**
     * One list from all the answers: the same page once (by Wikidata id), TVmaze's poster on the matching Wikipedia
     * show (same name, years within one), TVmaze-only shows added after, then ranked by [matchScore] and by the best
     * place any source gave it.
     */
    internal fun merge(q: String, lists: List<List<Hit>>, shows: List<Maze.Show>): List<Hit> {
        val best = LinkedHashMap<String, Pair<Hit, Int>>()
        lists.forEach { list ->
            list.forEachIndexed { i, h ->
                val old = best[h.qid]
                if (old == null || i < old.second) best[h.qid] = (old?.first ?: h) to i
            }
        }
        val used = HashSet<Int>()
        val out = best.values.map { (h, i) ->
            val show = if (h.kind == Kind.TV) {
                shows.firstOrNull { s -> s.id !in used && squash(s.name) == squash(h.name) && (h.year == null || s.year == null || kotlin.math.abs(h.year - s.year) <= 1) }
            } else {
                null
            }
            if (show != null) {
                used += show.id
                h.copy(poster = show.poster.ifBlank { h.poster }, maze = show.id, imdb = show.imdb, endYear = show.endYear, ongoing = show.ongoing, runtime = show.runtime) to i
            } else {
                h to i
            }
        }.toMutableList()
        // Shows Wikipedia doesn't have, a little below its own at the same place.
        shows.filter { it.id !in used }.take(6).forEachIndexed { i, s ->
            out += Hit(Kind.TV, "", "", s.name, s.year, s.poster, s.description, maze = s.id, imdb = s.imdb, genres = s.genres, endYear = s.endYear, ongoing = s.ongoing, runtime = s.runtime) to i + 2
        }
        return out.sortedWith(compareByDescending<Pair<Hit, Int>> { matchScore(it.first.name, q) }.thenBy { it.second })
            .map { it.first }.take(20)
    }

    /** [limited]: what the search was limited to (a film or TV infobox), used when the description doesn't say. */
    internal fun parseSearch(o: JSONObject, limited: Kind? = null): List<Hit> {
        val pages = o.optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        return (0 until pages.length()).map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index", Int.MAX_VALUE) }
            .mapNotNull { p ->
                val desc = p.optString("description")
                val kind = kindOf(desc) ?: limited?.takeUnless { notATitle(desc) } ?: return@mapNotNull null
                val qid = p.optJSONObject("pageprops")?.optString("wikibase_item").orEmpty()
                if (qid.isBlank()) return@mapNotNull null
                val wiki = p.optString("title")
                Hit(
                    kind = kind,
                    qid = qid,
                    wiki = wiki,
                    name = cleanName(wiki),
                    year = yearOf(desc),
                    poster = original(p.optJSONObject("thumbnail")?.optString("source").orEmpty()),
                    description = desc,
                )
            }
    }

    private val TV = Regex("""\b(television|tv|web|streaming|anime|animated)\b.*\b(series|show|serial|programme|program|miniseries|sitcom)\b|\bminiseries\b|\bweb series\b|\bsitcom\b|\bsoap opera\b|\btelevision film\b|\bdocu-?series\b|\bdocumentary (mini)?series\b""", RegexOption.IGNORE_CASE)
    private val FILM = Regex("""\b(film|movie)\b""", RegexOption.IGNORE_CASE)
    private val NOT_A_TITLE = Regex("""\b(score|soundtrack|album|song|single|director|actor|actress|producer|studio|company|festival|award|franchise|character|series of films|film series|novel|book|episode|season|video game|filmography|list of)\b""", RegexOption.IGNORE_CASE)

    /**
     * Whether a description names something other than a film or show (a score, a person, an episode…). Only the part
     * before " by " counts: what follows is a credit, a name, and a name can be a word on the list ("2023 film by
     * Celine Song" is a film, not a song; "2014 film score by Hans Zimmer" still isn't one).
     */
    internal fun notATitle(description: String): Boolean =
        NOT_A_TITLE.containsMatchIn(description.split(Regex("""\s+by\s+""", RegexOption.IGNORE_CASE), limit = 2)[0])

    /** "2014 film by Christopher Nolan" → MOVIE, "2021 animated television series" → TV, anything else → null. */
    internal fun kindOf(description: String): Kind? = when {
        description.isBlank() -> null
        notATitle(description) -> null
        description.contains("television film", true) -> Kind.MOVIE
        TV.containsMatchIn(description) -> Kind.TV
        FILM.containsMatchIn(description) -> Kind.MOVIE
        else -> null
    }

    /** The first plausible year in a description: "2014 film…" → 2014. */
    internal fun yearOf(description: String): Int? =
        Regex("""\b(18[89]\d|19\d\d|20\d\d)\b""").find(description)?.value?.toIntOrNull()

    /** "Interstellar (film)" → "Interstellar", "Arcane (TV series)" → "Arcane". */
    internal fun cleanName(title: String): String = title.replace(Regex("""\s*\([^)]*\)\s*$"""), "").trim()

    private val SENTENCE = Regex("""(?<=[.!?])\s+(?=["“'A-Z])""")
    // Strong signals of a set-up sentence first; casting lines ("X stars as Detective Park…") only if none.
    private val PREMISE = Regex(
        """^(in the (film|series|show|story)|the (film|series|show|story|plot) (follows|centers|centres|revolves|focuses|tells))|\b(follows|tells the story|story of|centers on|centres on|revolves around|focuses on|is about|chronicles|set in|set during|set against)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PREMISE_WEAK = Regex(
        """\b(depicts|portrays|presents|explores|imagines|plays an?|stars? as|starring .{1,80}? as|as an? [a-z]+ (who|whose))\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * One sentence of set-up from a Wikipedia lead, or "" if none reads like one: "Set in a dystopian future…, the
     * film follows a group of astronauts who travel through a wormhole…". Never the plot summary, never cast lists.
     */
    internal fun premise(intro: String): String {
        val sentences = intro.replace(Regex("""\s*\n+\s*"""), " ").split(SENTENCE).map { it.trim() }
        val candidates = sentences.drop(1).filter { it.length in 40..400 }
        val s = candidates.firstOrNull { PREMISE.containsMatchIn(it) } ?: candidates.firstOrNull { PREMISE_WEAK.containsMatchIn(it) } ?: return ""
        return if (s.length <= 260) s else s.take(257).substringBeforeLast(' ').trimEnd(',', ';') + "…"
    }

    // ---------- details ----------

    /** Full details for a search hit. Missing pieces stay empty; the hit's own data fills the gaps. */
    fun details(hit: Hit): Title {
        if (hit.qid.isBlank()) {
            // Only on TVmaze: what it gave is all there is ("Link to Wikidata" can add the rest later).
            return Title(
                id = hit.id, kind = hit.kind, name = hit.name, year = hit.year, poster = hit.poster,
                cast = hit.maze?.let { runCatching { Maze.cast(it) }.getOrNull() }.orEmpty(),
                imdb = hit.imdb, genres = hit.genres.take(3), endYear = hit.endYear, ongoing = hit.ongoing, runtime = hit.runtime,
                detailsV = DETAILS_V, detailsAt = System.currentTimeMillis(),
            )
        }
        val entity = JSONObject(Http.get("$WD?action=wbgetentities&format=json&ids=${hit.qid}&props=claims%7Clabels%7Csitelinks&languages=en&sitefilter=enwiki"))
            .optJSONObject("entities")?.optJSONObject(hit.qid) ?: throw IllegalStateException("Not on Wikidata")
        val facts = parseEntity(entity)
        val extra = Extras.parse(entity)
        val labels = if (facts.refs.isEmpty()) emptyMap() else labels(facts.refs)
        val people = (if (hit.kind == Kind.TV) facts.creators.ifEmpty { facts.directors } else facts.directors).distinct().take(3)
        val wiki = entity.optJSONObject("sitelinks")?.optJSONObject("enwiki")?.optString("title")?.takeIf { it.isNotBlank() } ?: hit.wiki
        val page = runCatching { page(wiki) }.getOrNull()
        // Shows: TVmaze's portrait poster beats Wikipedia's lead image, which for a series is usually a wide title card.
        // Also its run: ended when, or still going.
        val show = if (hit.kind == Kind.TV) runCatching { Maze.byImdb(extra.imdb) }.getOrNull() else null
        // Top-billed cast (0.94): a show's from TVmaze; a film's from the infobox's Starring (billing order), else P161.
        val cast = if (hit.kind == Kind.TV) {
            show?.let { runCatching { Maze.cast(it.id) }.getOrNull() }.orEmpty().ifEmpty { facts.cast.mapNotNull { labels[it] } }
        } else {
            runCatching { starring(lead(wiki)) }.getOrNull().orEmpty().ifEmpty { facts.cast.mapNotNull { labels[it] } }
        }.take(5)
        val showPoster = show?.poster?.takeIf { it.isNotBlank() }
        return Title(
            id = hit.id,
            kind = hit.kind,
            name = facts.label?.takeIf { it.isNotBlank() } ?: hit.name,
            year = facts.year ?: hit.year,
            qid = hit.qid,
            wiki = wiki,
            poster = showPoster ?: page?.second?.takeIf { it.isNotBlank() } ?: hit.poster,
            endYear = if (hit.kind == Kind.TV) (show?.endYear ?: facts.endYear)?.takeIf { show?.ongoing != true } else null,
            ongoing = show?.ongoing == true,
            credit = people.mapNotNull { labels[it] }.joinToString(", "),
            cast = cast,
            people = people,
            countries = facts.countries.mapNotNull { labels[it] }.distinct(),
            languages = facts.languages.mapNotNull { labels[it] }.distinct(),
            // A show's length is its average episode: TVmaze's, else Wikidata's (0.93.3).
            runtime = if (hit.kind == Kind.TV) show?.runtime ?: hit.runtime ?: facts.runtime else facts.runtime,
            seasons = facts.seasons,
            genres = facts.genres.mapNotNull { labels[it]?.let(::cleanGenre) }.filter { it.isNotBlank() }.distinct().take(3),
            overview = page?.first.orEmpty(),
            detailsV = DETAILS_V,
            scores = extra.scores,
            trailer = extra.trailer,
            imdb = extra.imdb,
            released = extra.released,
            detailsAt = System.currentTimeMillis(),
        )
    }

    /** Refresh a saved title (keeps its id, kind and watchlist state). */
    fun refresh(t: Title): Title? {
        if (t.qid.isBlank()) return null
        return details(Hit(t.kind, t.qid, t.wiki, t.name, t.year, t.poster, "")).copy(id = t.id)
    }

    internal data class Facts(
        val label: String?,
        val year: Int?,
        val endYear: Int? = null,
        val directors: List<String>,
        val creators: List<String>,
        val genres: List<String>,
        val runtime: Int?,
        val seasons: Int?,
        val countries: List<String> = emptyList(),
        val languages: List<String> = emptyList(),
        val cast: List<String> = emptyList(), // P161, statement order, the first few
    ) {
        val refs get() = (directors + creators + genres + countries + languages + cast).distinct()
    }

    internal fun parseEntity(e: JSONObject): Facts {
        val claims = e.optJSONObject("claims") ?: JSONObject()
        fun values(p: String): List<JSONObject> {
            val arr = claims.optJSONArray(p) ?: return emptyList()
            val all = (0 until arr.length()).map { arr.getJSONObject(it) }
            // Preferred-rank statements first, deprecated ones never.
            return all.filter { it.optString("rank") != "deprecated" }
                .sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }
                .mapNotNull { it.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.opt("value") as? JSONObject }
        }
        fun ids(p: String) = values(p).mapNotNull { it.optString("id").takeIf { id -> id.startsWith("Q") } }
        fun years(p: String) = values(p).mapNotNull { it.optString("time").let { t -> t.drop(1).take(4).toIntOrNull() } }

        val year = (years("P577") + years("P580")).minOrNull()
        val endYear = years("P582").maxOrNull()
        val runtime = values("P2047").firstNotNullOfOrNull { q ->
            val amount = q.optString("amount").removePrefix("+").toDoubleOrNull() ?: return@firstNotNullOfOrNull null
            when (q.optString("unit").substringAfterLast('/')) {
                "Q7727" -> amount // minute
                "Q25235" -> amount * 60 // hour
                "Q11574" -> amount / 60 // second
                else -> null
            }?.toInt()?.takeIf { it > 0 }
        }
        val seasons = values("P2437").firstNotNullOfOrNull { it.optString("amount").removePrefix("+").toDoubleOrNull()?.toInt() }
        return Facts(
            label = e.optJSONObject("labels")?.optJSONObject("en")?.optString("value"),
            year = year,
            endYear = endYear,
            directors = ids("P57"),
            creators = ids("P170"),
            genres = ids("P136"),
            runtime = runtime,
            seasons = seasons?.takeIf { it > 0 },
            countries = ids("P495"),
            languages = ids("P364"),
            cast = ids("P161").distinct().take(5),
        )
    }

    private fun labels(ids: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        ids.chunked(50).forEach { chunk ->
            val o = JSONObject(Http.get("$WD?action=wbgetentities&format=json&props=labels&languages=en&ids=${chunk.joinToString("%7C")}"))
            val entities = o.optJSONObject("entities") ?: return@forEach
            entities.keys().forEach { k ->
                entities.optJSONObject(k)?.optJSONObject("labels")?.optJSONObject("en")?.optString("value")?.let { out[k] = it }
            }
        }
        return out
    }

    /** "science fiction film" → "Science fiction", "drama television series" → "Drama". */
    internal fun cleanGenre(label: String): String =
        label.replace(Regex("""\s+(film|movie|television series|tv series|series|television program|anime)$""", RegexOption.IGNORE_CASE), "")
            .trim().replaceFirstChar { it.uppercase() }

    /** Bumped when [details] starts fetching something new, so saved titles refresh once. */
    const val DETAILS_V = 8 // 5: countries, languages, people ids (0.16); 6: TVmaze posters for shows (0.18); 7: show runs (0.18.2); 8: cast (0.94)

    /** The article's lead section as wikitext (it holds the infobox), for [starring]. */
    private fun lead(title: String): String {
        if (title.isBlank()) return ""
        val o = JSONObject(Http.get("$WP?action=parse&format=json&formatversion=2&redirects=1&prop=wikitext&section=0&page=${enc(title)}"))
        return o.optJSONObject("parse")?.optString("wikitext").orEmpty()
    }

    /**
     * The names in an infobox's `starring` field, in billing order (0.94): links read as their text, list templates
     * (Plainlist, ubl, hlist…), `<br>`s and bullets split it, references and comments dropped. Empty when there's none.
     */
    internal fun starring(wikitext: String): List<String> {
        val m = Regex("""\|\s*starring\s*=""", RegexOption.IGNORE_CASE).find(wikitext) ?: return emptyList()
        // The value runs to the next "|" outside templates and links, or to the end of the infobox.
        var i = m.range.last + 1
        var braces = 0
        var brackets = 0
        val start = i
        while (i < wikitext.length) {
            val two = wikitext.substring(i, minOf(i + 2, wikitext.length))
            when {
                two == "{{" -> { braces++; i += 2; continue }
                two == "}}" -> { if (braces == 0) break; braces--; i += 2; continue }
                two == "[[" -> { brackets++; i += 2; continue }
                two == "]]" -> { if (brackets > 0) brackets--; i += 2; continue }
                wikitext[i] == '|' && braces == 0 && brackets == 0 -> break
            }
            i++
        }
        var v = wikitext.substring(start, i)
        v = v.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""<ref[^>]*/>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<ref[^>]*>.*?</ref>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""\{\{\s*(?:efn|refn|sfn|r)\b[^{}]*\}\}""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[(?:[^\]|]*\|)?([^\]]*)\]\]"""), "$1")
            // Any template's name goes (Plainlist, ubl, nowrap…); what it wraps stays.
            .replace(Regex("""\{\{[^|{}]*\|"""), "\n")
            .replace("}}", "\n").replace("{{", "\n")
            .replace(Regex("""'{2,}"""), "")
            .replace(Regex("""<[^>]+>"""), "\n")
        return v.split(Regex("""[\n*|]"""))
            .map { it.replace("&nbsp;", " ").replace(Regex("""\s+"""), " ").trim().trim(',', ';') }
            .filter { it.isNotBlank() && it.length <= 60 && !it.contains('=') && !it.startsWith("(") && it.any(Char::isLetter) }
            .distinct().take(5)
    }

    /**
     * Brings saved shows up to date in the background, one at a time (a run, a better poster): otherwise they'd wait
     * until you opened each one. Films wait for their page as before.
     */
    suspend fun refreshStaleShows(titles: List<Title>, put: suspend (Title) -> Unit) {
        titles.filter { it.kind == Kind.TV && !it.deleted && it.qid.isNotBlank() && it.detailsV < DETAILS_V }.forEach { t ->
            runCatching { refresh(t) }.getOrNull()?.let { put(it) }
            kotlinx.coroutines.delay(600) // TVmaze allows about 20 calls per 10 s
        }
    }

    /**
     * The Wikidata id for what you pasted to link a title you added by hand: a Q-id, a Wikidata link, or an IMDb id
     * or link (found through Wikidata's P345). Null when there's no match.
     */
    fun resolveId(input: String): String? {
        val s = input.trim()
        Regex("""\bQ\d+\b""").find(s)?.let { return it.value }
        val tt = Regex("""\btt\d{5,}\b""").find(s)?.value ?: return null
        val o = JSONObject(Http.get("$WD?action=query&format=json&list=search&srlimit=1&srsearch=" + enc("haswbstatement:P345=$tt")))
        return o.optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")?.takeIf { it.startsWith("Q") }
    }

    /**
     * The article's lead section (kept, never shown whole: it can give the plot away) and its lead image. The page
     * shows only [premise], one sentence of set-up.
     */
    private fun page(title: String): Pair<String, String> {
        val o = JSONObject(
            Http.get(
                "$WP?action=query&format=json&formatversion=2&redirects=1&titles=${enc(title)}" +
                    "&prop=extracts%7Cpageimages&exintro=1&explaintext=1" +
                    "&piprop=thumbnail&pithumbsize=1000&pilicense=any",
            ),
        )
        val p = o.optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0) ?: return "" to ""
        return p.optString("extract").trim() to original(p.optJSONObject("thumbnail")?.optString("source").orEmpty())
    }

    private val EN_THUMB = Regex("""^(https?://upload\.wikimedia\.org/wikipedia/en/)thumb/([0-9a-f]/[0-9a-f]{2}/)([^/]+)/\d+px-\3$""")

    /**
     * The sharpest poster (0.90): a film's poster is usually a non-free file on English Wikipedia, kept small by
     * policy (about 220–300 px wide), so ask for the file itself rather than a scaled thumbnail of it. Commons files
     * (free, sometimes thousands of pixels) and thumbnails in another format (an SVG's PNG) stay as given: their
     * thumbnail is asked for at 1000 px. Pure, tested.
     */
    fun original(url: String): String {
        val m = EN_THUMB.find(url) ?: return url
        return m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
    }
}
