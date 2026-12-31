package dev.savar.rivedi

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class Score(val source: String, val value: String)

/**
 * A line from a film you want to keep (0.38): the words, who said them (optional), a note on where (optional).
 * Kept on the [Title], so they sync with it; typed by you, never fetched (lines from the web would spoil).
 */
data class Line(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val who: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /** The watch it was kept with (0.40: lines are a field of the log); "" for lines added on their own. */
    val watchId: String = "",
    /** When you starred it (0.94.63): starred lines pin to the top of Lines and come up more often on the Diary's card. */
    val starredAt: Long? = null,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("text", text).put("who", who).put("note", note).put("createdAt", createdAt)
        .apply { if (watchId.isNotBlank()) put("watchId", watchId) }
        .apply { if (starredAt != null) put("starredAt", starredAt) }

    companion object {
        fun fromJson(o: JSONObject) = Line(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            text = o.optString("text"),
            who = o.optString("who"),
            note = o.optString("note"),
            createdAt = o.optLong("createdAt"),
            watchId = o.optString("watchId"),
            starredAt = if (o.has("starredAt") && !o.isNull("starredAt")) o.optLong("starredAt") else null,
        )
    }
}

/** Critics' numbers as numbers, for sorting (0.38): IMDb 0–10, Metascore and the Tomatometer 0–100. */
object Critics {
    fun imdb(t: Title): Double? = Imdb.rating(t.imdb)?.toDoubleOrNull()
    fun meta(t: Title): Int? = t.scores.firstOrNull { it.source == "Metacritic" }?.value?.substringBefore("/")?.trim()?.toIntOrNull()
    fun tomatoes(t: Title): Int? = t.scores.firstOrNull { it.source == "Rotten Tomatoes" }?.value?.trim()?.removeSuffix("%")?.toIntOrNull()
}

enum class Kind(val label: String, val plural: String) { MOVIE("Film", "Films"), TV("Show", "Shows") }

/**
 * A score you rate films on (Settings → Scores), 1–10. Built-ins have fixed ids; ones you add are "c:<uuid>".
 * Engagement leads by default: it's the one the owner values most.
 */
data class AxisDef(val id: String, val label: String, val on: Boolean = true, val custom: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("label", label).put("on", on).put("custom", custom)

    companion object {
        fun fromJson(o: JSONObject) = AxisDef(o.getString("id"), o.optString("label"), o.optBoolean("on", true), o.optBoolean("custom"))
    }
}

/**
 * Your scores, kept as whole tenths: 77 is 7.7, 0..100 is 0.0..10.0. No floats in the data, and a score that isn't
 * there is not rated (never 0 as a stand-in).
 */
object Scores {
    /** What the numbers mean. 1 = tenths, 0.0 to 10.0. Bump it if the scale ever changes; old watches keep theirs. */
    const val SCALE_VERSION = 1
    fun clamp(t: Int): Int = t.coerceIn(0, 100)
    /** 7.7 (or 7.700001) → 77. Pre-0.16 data stored floats. */
    fun fromDecimal(v: Double): Int = clamp(Math.round(v * 10).toInt())
    /**
     * THE score formatter (0.81: every score on screen and on the cards goes through here). One decimal, "7.0",
     * "8.5" (no locale commas), except a perfect score, which reads "10": the owner's choice, not a bug to fix.
     */
    fun text(t: Int): String = if (t >= 100) "10" else "${t / 10}.${t % 10}"

    /** The same rule for a worked-out figure (an average, a gap): one decimal, "10" for a perfect ten. */
    fun text(d: Double): String = String.format(java.util.Locale.US, "%.1f", d).let { if (it == "10.0") "10" else it }
}

/**
 * Stable keys for the fixed options (How you watched, Going in, What it asks), so a label can be reworded without
 * orphaning old watches. Before 0.16 the label itself was saved; [key] turns those into keys on read. Options you
 * add yourself are kept as you typed them (that text is their key).
 */
object Opts {
    private val PAIRS = listOf(
        "4k_oled_tv" to "4K OLED TV", "laptop" to "Laptop", "phone" to "Phone", "projector" to "Projector", "cinema" to "Cinema", "imax" to "IMAX",
        "tv_speakers" to "TV speakers", "speaker" to "Speaker", "soundbar" to "Soundbar", "surround" to "Surround", "headphones" to "Headphones",
        "earbuds" to "Earbuds", "laptop_speakers" to "Laptop speakers",
        "dark" to "Dark", "dim_warm" to "Dim, warm", "lights_on" to "Lights on",
        "alone" to "Alone", "partner" to "Partner", "friends" to "Friends", "family" to "Family", "crowd" to "A crowd",
        "uninterrupted" to "Uninterrupted", "few_interruptions" to "A few interruptions", "people_around" to "People coming and going", "half_watching" to "Half-watching",
        "my_room" to "My room", "friends_room" to "Friend's room", "living_room" to "Living room", "travelling" to "Travelling",
        "something_easy" to "Something easy", "to_think" to "To think", "blown_away" to "To be blown away", "with_people" to "To watch with people", "comfort_rewatch" to "A comfort rewatch",
        "fresh" to "Fresh", "tired" to "Tired", "distracted" to "Distracted",
        "good" to "Good", "worried" to "Worried", "low" to "Low",
        "easy_watch" to "Easy watch", "needs_attention" to "Needs attention", "demanding" to "Demanding, worth it",
        "one_person" to "One person", "a_group" to "A group", "a_cinema" to "A cinema",
    )
    private val LABELS = PAIRS.toMap()
    private val KEYS = PAIRS.associate { (k, l) -> l to k }
    /** What to show for a saved value. */
    fun label(v: String): String = LABELS[v] ?: v
    /** What to save for a value: a known label (old data, or typed again by hand) becomes its key. */
    fun key(v: String): String = KEYS[v] ?: v
    /** Every built-in key: for tests. */
    internal val ALL: Set<String> get() = LABELS.keys
}

object Axes {
    val BUILT_IN = listOf(
        AxisDef("overall", "Overall"),
        AxisDef("engagement", "Engaging"),
        AxisDef("memorable", "Memorable"),
        AxisDef("direction", "Direction"),
        AxisDef("screenplay", "Screenplay"),
        AxisDef("performances", "Performances"),
        AxisDef("score", "Music & score"),
        AxisDef("visuals", "Visuals"),
        AxisDef("dialogue", "Dialogue", on = false),
        AxisDef("meaning", "Meaning", on = false),
        AxisDef("impact", "Emotional impact", on = false),
        AxisDef("rewatch", "Rewatchability", on = false),
    )

    /** Score names before 0.6 → their ids now ("Story" became part of Screenplay). */
    internal val LEGACY = mapOf(
        "STORY" to "screenplay", "DIRECTION" to "direction", "PERFORMANCES" to "performances",
        "SOUND" to "score", "VISUALS" to "visuals", "ENGAGEMENT" to "engagement",
    )

    /**
     * Saved order and switches, plus any built-in added since (off), plus your own. Overall and Memorable (0.15)
     * arrive on, in their places: Overall first (the headline), Memorable right after Engagement.
     */
    fun merge(saved: List<AxisDef>): List<AxisDef> {
        if (saved.isEmpty()) return BUILT_IN
        // "Engagement" became "Engaging" in 0.18.2 (only if you hadn't renamed it yourself).
        @Suppress("NAME_SHADOWING")
        val saved = saved.map { if (it.id == "engagement" && it.label == "Engagement") it.copy(label = "Engaging") else it }
        val ids = saved.map { it.id }.toSet()
        val out = (saved + BUILT_IN.filter { it.id !in ids && it.id != "overall" && it.id != "memorable" }.map { it.copy(on = false) }).toMutableList()
        if ("memorable" !in ids) out.add(out.indexOfFirst { it.id == "engagement" } + 1, BUILT_IN.first { it.id == "memorable" })
        if ("overall" !in ids) out.add(0, BUILT_IN.first { it.id == "overall" })
        return out
    }
}

/** One part of how you watched, e.g. Light: Dark / Dim, warm / Lights on. You can add your own options. */
data class Dimension(val id: String, val label: String, val options: List<String>)

/** A saved combination for one tap: "My room": Laptop · Speaker · Dark · Alone. */
data class Preset(val name: String, val values: Map<String, String>) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("values", JSONObject(values as Map<*, *>))

    companion object {
        fun fromJson(o: JSONObject) = Preset(
            o.optString("name"),
            o.optJSONObject("values")?.let { v -> v.keys().asSequence().associateWith { Opts.key(v.getString(it)) } } ?: emptyMap(),
        )
    }
}

/**
 * How you watched, since 0.93.16 (the owner's "lighter logging"): two optional one-tap choices, Where and With. New
 * choices are stored in [Watch.context] under [HowWatched.SETUP] / [HowWatched.FOCUS] / [HowWatched.WITH]; older watches keep their detailed
 * context ([Watching.DIMENSIONS]) untouched, and it's read into these for display and analytics (files never rewritten).
 */
/**
 * Setup (0.93.19, the owner's call; Where in 0.93.16–0.93.18): what you watched it on, each one implying how immersive
 * it was. Stored under [HowWatched.SETUP]. Keys are frozen.
 */
enum class WatchPlace(val key: String, val label: String) {
    CINEMA("cinema", "Cinema"), HOME_THEATRE("home_theatre", "Home theatre"), TV_LAPTOP("tv_laptop", "TV / laptop"), PHONE("phone", "Phone"),
}

enum class WatchCompany(val key: String, val label: String, val phrase: String) {
    ALONE("alone", "Alone", "Alone"), SOMEONE("someone", "Someone", "With someone"), GROUP("group", "Group", "With a group"),
}

/** Attention (0.93.19): how much of you the film got. Stored under [HowWatched.FOCUS]. Keys are frozen. */
enum class WatchAttention(val key: String, val label: String) {
    LOCKED_IN("locked_in", "Locked in"), MOSTLY("mostly", "Mostly"), HALF("half", "Half-watching"),
}

object HowWatched {
    const val SETUP = "setup"
    const val FOCUS = "focus"
    const val WITH = "with"
    /** How you felt, apart from how much energy you had: you can be fresh and worried. */
    const val MOOD = "mind"
    /** 0.93.16–0.93.18's Where (cinema / home / on_the_go): read, never written again. */
    const val WHERE = "where"
    /** Stored when you clear a choice on an older watch, so its old detail doesn't show through again. */
    const val NONE = "none"

    /**
     * Setup: the choice if made, else read from older data. 0.93.16's Where: cinema → Cinema, home → TV / laptop, on the
     * go → Phone. The detailed dimensions: screen cinema/IMAX (or place cinema) → Cinema; a projector → Home theatre; a
     * phone or travelling → Phone; any other screen or a room → TV / laptop; nothing recorded → null.
     */
    fun place(w: Watch): WatchPlace? {
        w.context[SETUP]?.let { v -> return WatchPlace.entries.firstOrNull { it.key == v } }
        when (w.context[WHERE]) {
            null -> Unit
            "cinema" -> return WatchPlace.CINEMA
            "home" -> return WatchPlace.TV_LAPTOP
            "on_the_go" -> return WatchPlace.PHONE
            else -> return null
        }
        val screen = w.context["screen"]
        val where = w.context["place"]
        return when {
            screen == "cinema" || screen == "imax" || where == "cinema" -> WatchPlace.CINEMA
            screen == "phone" || where == "travelling" -> WatchPlace.PHONE
            screen == "projector" -> WatchPlace.HOME_THEATRE
            screen != null || where in setOf("my_room", "friends_room", "living_room") -> WatchPlace.TV_LAPTOP
            else -> null
        }
    }

    /** With: the new choice if made, else old company. Alone → Alone; partner → Someone; friends, family, a crowd → Group. */
    fun company(w: Watch): WatchCompany? {
        w.context[WITH]?.let { v -> return WatchCompany.entries.firstOrNull { it.key == v } }
        return when (w.context["company"]) {
            "alone" -> WatchCompany.ALONE
            "partner" -> WatchCompany.SOMEONE
            "friends", "family", "crowd" -> WatchCompany.GROUP
            else -> null
        }
    }

    /** Attention: the choice if made, else the old dimension (uninterrupted → Locked in; interruptions or people around → Mostly; half-watching → Half). */
    fun attention(w: Watch): WatchAttention? {
        w.context[FOCUS]?.let { v -> return WatchAttention.entries.firstOrNull { it.key == v } }
        return when (w.context["attention"]) {
            "uninterrupted" -> WatchAttention.LOCKED_IN
            "few_interruptions", "people_around" -> WatchAttention.MOSTLY
            "half_watching" -> WatchAttention.HALF
            else -> null
        }
    }

    fun withPlace(w: Watch, p: WatchPlace?): Watch = w.copy(context = w.context + (SETUP to (p?.key ?: NONE)))
    fun withCompany(w: Watch, c: WatchCompany?): Watch = w.copy(context = w.context + (WITH to (c?.key ?: NONE)))
    fun withAttention(w: Watch, a: WatchAttention?): Watch = w.copy(context = w.context + (FOCUS to (a?.key ?: NONE)))

    /** One of [Watching.MOOD], or null. Before 1.1.7 "distracted" was an energy. */
    fun mood(w: Watch): String? = when (val v = w.context[MOOD]) {
        null -> "distracted".takeIf { w.energy == it }
        NONE -> null
        else -> v
    }

    fun withMood(w: Watch, m: String?): Watch =
        w.copy(context = w.context + (MOOD to (m ?: NONE)), energy = if (w.energy == "distracted") "" else w.energy)

    /** The setup you chose most recently on a new log, the default for the next one (0.93.19), or null. */
    fun lastSetup(watches: List<Watch>): WatchPlace? = watches
        .filter { it.context[SETUP] != null && it.context[SETUP] != NONE }
        .maxByOrNull { it.createdAt }
        ?.let { place(it) }

    /** "Cinema · Locked in · With someone", or null when nothing is known. */
    fun line(w: Watch): String? = listOfNotNull(place(w)?.label, attention(w)?.label, company(w)?.phrase).joinToString(" · ").ifBlank { null }
}

object Watching {
    val DIMENSIONS = listOf(
        // Options are [Opts] keys; the screen shows [Opts.label].
        Dimension("screen", "Screen", listOf("4k_oled_tv", "laptop", "phone", "projector", "cinema", "imax")),
        Dimension("sound", "Sound", listOf("tv_speakers", "speaker", "soundbar", "surround", "headphones", "earbuds", "laptop_speakers", "cinema")),
        Dimension("light", "Light", listOf("dark", "dim_warm", "lights_on")),
        Dimension("company", "Company", listOf("alone", "partner", "friends", "family", "crowd")),
        Dimension("attention", "Attention", listOf("uninterrupted", "few_interruptions", "people_around", "half_watching")),
        Dimension("place", "Place", listOf("my_room", "friends_room", "living_room", "cinema", "travelling")),
    )

    // Going in (you), and what the film asks (the film). Keys, like the dimensions.
    val WANTED = listOf("something_easy", "to_think", "blown_away", "with_people", "comfort_rewatch")
    val ENERGY = listOf("fresh", "tired", "distracted")
    /** What the log asks now: energy is only fresh or tired, and the mood is its own answer. */
    val ENERGY_ASKED = listOf("fresh", "tired")
    val MOOD = listOf("good", "worried", "low", "distracted")
    val EFFORT = listOf("easy_watch", "needs_attention", "demanding")
    val BEST_WITH = listOf("alone", "one_person", "a_group", "a_cinema")

    /** The old fixed chips (before 0.6) as dimension values. */
    internal fun fromLegacy(names: List<String>): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        names.forEach { n ->
            when (n) {
                "UHD", "HDR" -> m.putIfAbsent("screen", "4k_oled_tv")
                "SURROUND" -> m["sound"] = "surround"
                "HEADPHONES" -> m["sound"] = "headphones"
                "DARK" -> m["light"] = "dark"
                "CINEMA" -> { m["screen"] = "cinema"; m["sound"] = "cinema"; m["place"] = "cinema" }
                "ALONE" -> m["company"] = "alone"
                "COMPANY" -> m["company"] = "friends"
            }
        }
        return m
    }
}

data class Title(
    val id: String, // "wd:Q13417189" (Wikidata) or "custom:<uuid>"
    val kind: Kind,
    val name: String,
    val year: Int? = null,
    val qid: String = "", // Wikidata id, "Q13417189"
    val wiki: String = "", // English Wikipedia article, "Interstellar (film)"
    val poster: String = "", // image URL (Wikipedia lead image)
    val credit: String = "", // director(s) for films, creator(s) for shows
    /** Top-billed cast in billing order (0.94, up to 5 stored, 3 shown): Wikipedia's infobox, else Wikidata P161; shows from TVmaze. */
    val cast: List<String> = emptyList(),
    val runtime: Int? = null, // minutes; for shows, per episode
    val seasons: Int? = null,
    /** Shows: episodes in each season, season 1 first (0.76, from TVmaze; 0 = unknown). Empty until fetched. */
    val seasonEpisodes: List<Int> = emptyList(),
    val genres: List<String> = emptyList(),
    val overview: String = "",
    val watchlistAt: Long? = null, // on the watchlist since
    val endYear: Int? = null, // shows: the year it ended (TVmaze, else Wikidata P582); see Fmt.years
    val ongoing: Boolean = false, // shows: still running, per TVmaze ("2022–present")
    val pinnedAt: Long? = null, // pinned to the top of the watchlist since (0.18.1); cleared when it leaves the list
    val note: String = "", // unused since 0.4.2 (the note was dropped); kept so old data still reads
    val scores: List<Score> = emptyList(), // Rotten Tomatoes, Metacritic (from Wikidata)
    val trailer: String = "", // YouTube video id
    val imdb: String = "", // IMDb id, for the rating from [Imdb]
    val released: String = "", // "2026-11-26", "2026-11" or "2026": India's release if known, else the US's, else the first
    // For later analysis, never shown (0.16): Wikidata's country of origin (P495), original language (P364), and the
    // director/creator ids behind [credit], so "by director" doesn't hinge on how a name is spelled.
    val countries: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val people: List<String> = emptyList(), // Wikidata ids, "Q25191"
    val lines: List<Line> = emptyList(), // lines you kept from it (0.38), oldest first
    val detailsAt: Long = 0, // when details were last fetched; 0 = before 0.4.2, refresh once
    val detailsV: Int = 0, // which Wiki.DETAILS_V fetched them; older ones refresh once
    // The poster's colours (0.50, `Glow.of`): up to two ARGB ints, and the poster URL they came from (a new poster
    // means new colours). Worked out on each phone; setting them never bumps updatedAt, so they don't re-upload.
    val glow: List<Int> = emptyList(),
    val glowOf: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    /** In the bin since (0.94.39): the title and every watch of it are hidden; restorable for [Bin.DAYS] days. */
    val binnedAt: Long? = null,
    /**
     * Taken off the watchlist into the bin since (0.94.39), with when it had been added and pinned, so a restore puts
     * it back where it was. Cleared when it's back on the watchlist or logged; null for a plain removal (logging).
     */
    val unlistedAt: Long? = null,
    val unlistedWas: Long? = null,
    val unlistedPin: Long? = null,
) {
    val onWatchlist get() = watchlistAt != null
    /** Gone from every screen: deleted for good, or in the bin. */
    val gone get() = deleted || binnedAt != null

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind.name).put("name", name).putOpt("year", year).put("qid", qid).put("wiki", wiki)
        .put("poster", poster).put("credit", credit).put("cast", JSONArray(cast)).putOpt("runtime", runtime)
        .putOpt("seasons", seasons).put("genres", JSONArray(genres)).put("overview", overview)
        .apply { if (seasonEpisodes.isNotEmpty()) put("seasonEpisodes", JSONArray(seasonEpisodes)) }
        .putOpt("watchlistAt", watchlistAt).putOpt("pinnedAt", pinnedAt).putOpt("endYear", endYear).put("ongoing", ongoing).put("note", note)
        .put("scores", JSONArray(scores.map { JSONObject().put("source", it.source).put("value", it.value) }))
        .put("trailer", trailer).put("imdb", imdb).put("released", released).put("detailsAt", detailsAt).put("detailsV", detailsV)
        .put("countries", JSONArray(countries)).put("languages", JSONArray(languages)).put("people", JSONArray(people))
        .put("lines", JSONArray(lines.map { it.toJson() }))
        .apply { if (glow.isNotEmpty()) put("glow", JSONArray(glow)).put("glowOf", glowOf) }
        .put("v", FORMAT).put("updatedAt", updatedAt).put("deleted", deleted)
        .putOpt("binnedAt", binnedAt).putOpt("unlistedAt", unlistedAt).putOpt("unlistedWas", unlistedWas).putOpt("unlistedPin", unlistedPin)

    companion object {
        fun fromJson(o: JSONObject) = Title(
            id = o.getString("id"),
            kind = runCatching { Kind.valueOf(o.getString("kind")) }.getOrDefault(Kind.MOVIE),
            name = o.optString("name"),
            year = o.optIntOrNull("year"),
            qid = o.optString("qid"),
            wiki = o.optString("wiki"),
            poster = o.optString("poster"),
            credit = o.optString("credit"),
            cast = o.optJSONArray("cast")?.strings() ?: emptyList(),
            runtime = o.optIntOrNull("runtime"),
            seasons = o.optIntOrNull("seasons"),
            seasonEpisodes = o.optJSONArray("seasonEpisodes")?.let { a -> (0 until a.length()).map { a.optInt(it).coerceAtLeast(0) } } ?: emptyList(),
            genres = o.optJSONArray("genres")?.strings() ?: emptyList(),
            overview = o.optString("overview"),
            watchlistAt = if (o.has("watchlistAt") && !o.isNull("watchlistAt")) o.getLong("watchlistAt") else null,
            pinnedAt = if (o.has("pinnedAt") && !o.isNull("pinnedAt")) o.getLong("pinnedAt") else null,
            endYear = if (o.has("endYear") && !o.isNull("endYear")) o.getInt("endYear") else null,
            ongoing = o.optBoolean("ongoing"),
            note = o.optString("note"),
            scores = o.optJSONArray("scores").mapObjects { Score(it.optString("source"), it.optString("value")) },
            trailer = o.optString("trailer"),
            imdb = o.optString("imdb"),
            released = o.optString("released"),
            countries = o.optJSONArray("countries")?.strings() ?: emptyList(),
            languages = o.optJSONArray("languages")?.strings() ?: emptyList(),
            people = o.optJSONArray("people")?.strings() ?: emptyList(),
            lines = o.optJSONArray("lines").mapObjects { Line.fromJson(it) }.filter { it.text.isNotBlank() },
            detailsAt = o.optLong("detailsAt"),
            detailsV = o.optInt("detailsV"),
            glow = o.optJSONArray("glow")?.let { a -> (0 until a.length()).map { a.getLong(it).toInt() } } ?: emptyList(),
            glowOf = o.optString("glowOf"),
            updatedAt = o.optLong("updatedAt"),
            deleted = o.optBoolean("deleted"),
            binnedAt = if (o.has("binnedAt") && !o.isNull("binnedAt")) o.getLong("binnedAt") else null,
            unlistedAt = if (o.has("unlistedAt") && !o.isNull("unlistedAt")) o.getLong("unlistedAt") else null,
            unlistedWas = if (o.has("unlistedWas") && !o.isNull("unlistedWas")) o.getLong("unlistedWas") else null,
            unlistedPin = if (o.has("unlistedPin") && !o.isNull("unlistedPin")) o.getLong("unlistedPin") else null,
        )

        fun customId() = "custom:" + UUID.randomUUID().toString()

        /** The record format, written as "v" on every title and watch. 2 = 0.16 (tenths, keys, timestamps). */
        const val FORMAT = 2
    }
}

/** How well the date of a watch is known. Past watches are often "sometime in 2019" or not at all. */
enum class Precision { DAY, YEAR, UNKNOWN }

/** A voice memo: the audio is files/memos/[file] (.opus: Opus in Ogg, packed; .ogg before 0.94.64, .m4a before 0.8), and in Drive when that is on; this metadata syncs with the text. */
/**
 * A voice memo. Since 0.44 it keeps its own [wave] (bar heights 0–100, ~48 bars, from the mic while recording) and
 * [transcript] (what was transcribed while recording it, or by transcribing it later). Older memos have neither: the
 * wave is worked out from the audio when shown (`Waves.of`), and they simply show no transcript.
 */
data class Memo(
    val file: String,
    val durationMs: Long,
    val createdAt: Long,
    val wave: List<Int> = emptyList(),
    val transcript: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("file", file).put("durationMs", durationMs).put("createdAt", createdAt).apply {
        if (wave.isNotEmpty()) put("wave", JSONArray(wave))
        if (transcript.isNotBlank()) put("transcript", transcript)
    }

    companion object {
        fun fromJson(o: JSONObject) = Memo(
            o.getString("file"), o.optLong("durationMs"), o.optLong("createdAt"),
            wave = o.optJSONArray("wave")?.let { a -> (0 until a.length()).map { a.optInt(it).coerceIn(0, 100) } } ?: emptyList(),
            transcript = o.optString("transcript"),
        )
    }
}

/**
 * One sitting (or, for a show, one season or stretch of it). Watching again is a new Watch, so earlier thoughts are
 * never lost. A show still in progress is `watching`; finishing it updates the same Watch.
 */
data class Watch(
    val id: String = UUID.randomUUID().toString(),
    val titleId: String,
    val day: Long = LocalDate.now().toEpochDay(), // LocalDate.toEpochDay(); Jan 1 for YEAR, 0 for UNKNOWN
    val precision: Precision = Precision.DAY,
    val seasons: List<Int> = emptyList(), // shows: which seasons this covers, ascending
    val whole: Boolean = false, // shows: the whole thing
    val episodes: String = "", // shows: optional note, "Ep 1–4", "finale"
    val watching: Boolean = false, // shows: still in progress
    // Shows in progress (0.76): where you are, for the Watching shelf. Null in older files: then the season comes
    // from [seasons] and the episode from the [episodes] note when it names one (`Shows.progress`).
    val progressSeason: Int? = null,
    val progressEpisode: Int? = null,
    /** Shows (0.76): "Stop watching" off the shelf. The watch and everything in it stay; it's just not on the shelf. */
    val stoppedAt: Long? = null,
    val scores: Map<String, Int> = emptyMap(), // AxisDef id → tenths, 0..100 (77 = 7.7); missing = not rated
    val scoredAt: Map<String, Long> = emptyMap(), // AxisDef id → when that score was last set; missing for pre-0.16 scores
    val context: Map<String, String> = emptyMap(), // Dimension id → option key ("light" → "dark"), see [Opts]
    val wanted: String = "", // going in: what you wanted from it
    val energy: String = "", // going in: fresh / tired / distracted
    val effort: String = "", // what the film asks: easy watch … demanding
    val bestWith: String = "", // what the film asks: alone … a cinema
    val mood: String = "", // state of mind
    val thoughts: String = "", // typing, then every memo's words, as one text; taken apart by Said
    val why: String = "", // why the score is what it is (0.37); private like the thoughts
    val line: String = "", // optional public line for the story card
    val memos: List<Memo> = emptyList(),
    val backfill: Boolean = false, // logged from memory, well after watching ("isBackfill")
    /** When the title went on the watchlist, if it was on it when this was logged (0.45, for "how long titles wait"). */
    val listedAt: Long? = null,
    val scaleVersion: Int = Scores.SCALE_VERSION,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    /** In the bin since (0.94.39): hidden, memos kept on the phone and in Drive; restorable for [Bin.DAYS] days. */
    val binnedAt: Long? = null,
) {
    /** Gone from every screen: deleted for good, or in the bin. */
    val gone get() = deleted || binnedAt != null
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val dated get() = precision == Precision.DAY
    /** The year it was watched, if known. */
    val year: Int? get() = if (precision == Precision.UNKNOWN) null else date.year

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("titleId", titleId).put("day", day).put("precision", precision.name)
        .put("seasons", JSONArray(seasons)).put("whole", whole).put("episodes", episodes).put("watching", watching)
        .putOpt("progressSeason", progressSeason).putOpt("progressEpisode", progressEpisode).putOpt("stoppedAt", stoppedAt)
        .put("scores10", JSONObject().apply { scores.forEach { (k, v) -> put(k, v) } })
        // Decimals too, for a while (until 0.18): a phone still on 0.15 reads only these, and would take 77 for 10.
        .put("scores", JSONObject().apply { scores.forEach { (k, v) -> put(k, v / 10.0) } })
        .put("scoredAt", JSONObject().apply { scoredAt.forEach { (k, v) -> put(k, v) } })
        .put("isBackfill", backfill).put("scaleVersion", scaleVersion).put("v", Title.FORMAT)
        .putOpt("listedAt", listedAt)
        .put("context", JSONObject(context as Map<*, *>)).put("wanted", wanted).put("energy", energy)
        .put("effort", effort).put("bestWith", bestWith).put("mood", mood).put("thoughts", thoughts).put("why", why).put("line", line)
        .put("memos", JSONArray(memos.map { it.toJson() })).put("createdAt", createdAt).put("updatedAt", updatedAt)
        .put("deleted", deleted).putOpt("binnedAt", binnedAt)

    companion object {
        fun fromJson(o: JSONObject) = Watch(
            id = o.getString("id"),
            titleId = o.getString("titleId"),
            day = o.optLong("day", LocalDate.now().toEpochDay()),
            precision = Precision.entries.firstOrNull { it.name == o.optString("precision") } ?: Precision.DAY,
            seasons = o.optJSONArray("seasons")?.let { a -> (0 until a.length()).map { a.getInt(it) } }?.sorted() ?: emptyList(),
            whole = o.optBoolean("whole"),
            episodes = o.optString("episodes").ifBlank { o.optString("season") }, // 0.1–0.2 called it "season"
            watching = o.optBoolean("watching"),
            progressSeason = o.optIntOrNull("progressSeason"),
            progressEpisode = o.optIntOrNull("progressEpisode"),
            stoppedAt = if (o.has("stoppedAt") && !o.isNull("stoppedAt")) o.getLong("stoppedAt") else null,
            // "tier" (verdicts, retired in 0.22, deleted in 0.40) is ignored if an old file still has it.
            // Since 0.16, whole tenths in "scores10". Before: decimals in "scores", 1–10 (halves until 0.13, tenths
            // since), and before 0.6 the keys were enum names.
            scores = o.optJSONObject("scores10")?.let { s -> s.keys().asSequence().associateWith { Scores.clamp(s.getInt(it)) } }
                ?: o.optJSONObject("scores")?.let { s ->
                    // The old scale started at 1, so anything under it was never a real score.
                    s.keys().asSequence().filter { s.getDouble(it) >= 1.0 }.associate { k -> (Axes.LEGACY[k] ?: k) to Scores.fromDecimal(s.getDouble(k)) }
                } ?: emptyMap(),
            scoredAt = o.optJSONObject("scoredAt")?.let { s -> s.keys().asSequence().associateWith { s.getLong(it) } } ?: emptyMap(),
            context = (o.optJSONObject("context")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } }
                ?: Watching.fromLegacy(o.optJSONArray("setup")?.strings() ?: emptyList())).mapValues { Opts.key(it.value) },
            wanted = Opts.key(o.optString("wanted")),
            energy = Opts.key(o.optString("energy")),
            effort = Opts.key(o.optString("effort")),
            bestWith = Opts.key(o.optString("bestWith")),
            mood = o.optString("mood"),
            thoughts = o.optString("thoughts"),
            why = o.optString("why"),
            line = o.optString("line"),
            memos = o.optJSONArray("memos")?.let { a -> (0 until a.length()).map { Memo.fromJson(a.getJSONObject(it)) } }
                ?: emptyList(),
            listedAt = if (o.has("listedAt")) o.optLong("listedAt") else null,
            backfill = if (o.has("isBackfill")) o.optBoolean("isBackfill") else
                looksBackfilled(o.optLong("day", LocalDate.now().toEpochDay()), Precision.entries.firstOrNull { it.name == o.optString("precision") } ?: Precision.DAY, o.optLong("createdAt")),
            scaleVersion = o.optInt("scaleVersion", Scores.SCALE_VERSION),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt"),
            deleted = o.optBoolean("deleted"),
            binnedAt = if (o.has("binnedAt") && !o.isNull("binnedAt")) o.getLong("binnedAt") else null,
        )

        /** Days between watching and logging past which a log counts as from memory. */
        const val BACKFILL_DAYS = 14

        /**
         * From memory: only the year (or nothing) is known, or it was logged more than [BACKFILL_DAYS] after the
         * day. The log screen's "From memory" switch starts here; older watches (before 0.16) get it on read.
         */
        fun looksBackfilled(day: Long, precision: Precision, loggedAt: Long): Boolean {
            if (precision != Precision.DAY) return true
            if (loggedAt <= 0) return false
            val logged = Instant.ofEpochMilli(loggedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            return logged - day > BACKFILL_DAYS
        }
    }
}

internal fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
internal fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

internal fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }
