package dev.savar.rivedi

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object Fmt {
    fun day(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(d, today)) {
        0L -> "Today"
        1L -> "Yesterday"
        in 2L..6L -> DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()).format(d)
        else -> DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE d MMM" else "d MMM yyyy", Locale.getDefault()).format(d)
    }

    /** When a watch happened, as precisely as it's known. */
    fun watched(w: Watch, long: Boolean = true): String = when (w.precision) {
        Precision.DAY -> if (long) longDay(w.date) else day(w.date)
        Precision.YEAR -> if (long) "Sometime in ${w.date.year}" else w.date.year.toString()
        Precision.UNKNOWN -> "Date unknown"
    }

    /** What part of a show a watch covers: "Season 2", "Seasons 1–3", "Whole show", plus the episode note. */
    fun scope(w: Watch, withEpisodes: Boolean = true): String {
        val s = when {
            w.whole -> "Whole show"
            w.seasons.isEmpty() -> ""
            w.seasons.size == 1 -> "Season ${w.seasons[0]}"
            w.seasons.zipWithNext().all { (a, b) -> b == a + 1 } -> "Seasons ${w.seasons.first()}–${w.seasons.last()}"
            else -> "Seasons " + w.seasons.joinToString(", ")
        }
        return listOf(s, if (withEpisodes) w.episodes.trim() else "").filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun longDay(d: LocalDate): String = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()).format(d)

    fun month(d: LocalDate, today: LocalDate = LocalDate.now()): String =
        DateTimeFormatter.ofPattern(if (d.year == today.year) "MMMM" else "MMMM yyyy", Locale.getDefault()).format(d)

    fun runtime(min: Int?): String? = min?.takeIf { it > 0 }?.let { if (it < 60) "${it}m" else if (it % 60 == 0) "${it / 60}h" else "${it / 60}h ${it % 60}m" }

    /** How long you talked, in words (0.94.51): "40 sec", "6 min", "1h 12m". */
    fun talk(ms: Long): String {
        val s = Math.round(ms / 1000.0)
        if (s < 60) return "$s sec"
        val m = Math.round(s / 60.0)
        return if (m < 60) "$m min" else if (m % 60 == 0L) "${m / 60}h" else "${m / 60}h ${m % 60}m"
    }

    fun duration(ms: Long): String {
        val s = (ms / 1000).toInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    fun ago(t: Long, now: Long = System.currentTimeMillis()): String {
        if (t <= 0) return "never"
        val m = (now - t) / 60_000
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 24 * 60 -> "${m / 60} h ago"
            else -> "${m / (24 * 60)} d ago"
        }
    }


    /** Between the ends of a run: an en dash with no-break spaces, so "2025 – now" reads cleanly and never wraps. */
    const val RANGE = "\u00A0–\u00A0"

    /**
     * A show's run instead of just its first year: "2022 – Present", "2008 – 2013", or the one year. Always both
     * years in full (the owner found "2008 – 13" and "now" clipped). Films, and shows whose end isn't known, are
     * just the year. [short] is kept for callers and means the same.
     */
    @Suppress("UNUSED_PARAMETER")
    fun years(t: Title, short: Boolean = false): String? {
        val y = t.year ?: return null
        val end = t.endYear
        return when {
            t.kind != Kind.TV -> "$y"
            t.ongoing -> "$y${RANGE}Present"
            end != null && end > y -> "$y$RANGE$end"
            else -> "$y"
        }
    }

    /**
     * The one fact on a compact row: a film's year; a show's seasons ("4 seasons"), or, when that isn't known,
     * "Running" for a show still on air and its run once it has ended.
     */
    /**
     * The Watchlist's Compact column: the release year, for films and shows alike (0.26: seasons or "Running" made
     * shows read differently from every film around them, and only when the data had them). Seasons and the run
     * are on the List row and the title page.
     */
    fun compactFacts(t: Title): String = t.year?.toString().orEmpty()

    /** "On your watchlist since 3 Dec 2026 · 7 months": the date it was added, and how long it has waited. */
    fun waiting(at: Long, today: LocalDate = LocalDate.now()): String {
        val d = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val since = when (d) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.getDefault()).format(d)
        }
        val months = ChronoUnit.MONTHS.between(d, today)
        val wait = when {
            months >= 24 -> " · ${months / 12} years"
            months >= 12 -> " · a year" + if (months >= 18) " and a half" else ""
            months >= 2 -> " · $months months"
            months == 1L -> " · a month"
            else -> ""
        }
        return "On your watchlist since $since$wait"
    }

    /** "2014 · Christopher Nolan · 2h 49m" or "2021 – 24 · Christian Linke, Alex Yee · 2 seasons": the same shape for both. */
    fun meta(t: Title, short: Boolean = false): String = listOfNotNull(
        years(t, short),
        t.credit.takeIf { it.isNotBlank() },
        length(t),
    ).joinToString(" · ")

    /**
     * How long it is: a film's runtime ("2h 49m"); a show's seasons and its average episode (0.93.3, the owner's ask:
     * "4 seasons · 50m episodes", TVmaze's average). Null when nothing is known.
     */
    /** [short] (0.93.9, the lifted card): a show's episode length without " episodes" ("8 seasons · 22m"). */
    fun length(t: Title, short: Boolean = false): String? = if (t.kind == Kind.TV) {
        listOfNotNull(
            t.seasons?.let { "$it season" + if (it == 1) "" else "s" },
            runtime(t.runtime)?.let { if (short) it else "$it episodes" },
        ).joinToString(" · ").ifBlank { null }
    } else runtime(t.runtime)
}
