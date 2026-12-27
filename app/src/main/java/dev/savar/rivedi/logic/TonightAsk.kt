package dev.savar.rivedi

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * When the Watchlist's Tonight button speaks up, and what it says (1.1.0, the owner: "a bit more intelligently"). Once an
 * evening, only while you might still be choosing: not by day, not once you've logged something or moved a show on that
 * evening, not once you've been in Tonight. What it offers follows from what you have, and Tonight opens on just that.
 */
object TonightAsk {
    /** [text] on the button; Tonight opens on [kind], with [time] chosen. */
    data class Ask(val text: String, val kind: Kind, val time: TimeFit = TimeFit.ANY)

    /** The clock; tests set it. */
    internal var now: () -> LocalDateTime = { LocalDateTime.now() }

    /** The evening [at] belongs to, from 5 pm to 3 am (after midnight it's still last night's); null by day. */
    fun evening(at: LocalDateTime): LocalDate? = when {
        at.hour >= 17 -> at.toLocalDate()
        at.hour < 3 -> at.toLocalDate().minusDays(1)
        else -> null
    }

    /**
     * What to ask, or null for nothing. [asked] is the last evening it asked (or you opened Tonight), [last] when you
     * last logged a watch or moved a show on, [shelf] the shows you're watching, latest first, [films] the ones waiting
     * that are out.
     */
    fun pick(at: LocalDateTime, asked: LocalDate?, last: Long?, shelf: List<Pair<Title, Watch>>, films: List<Title>, zone: ZoneId = ZoneId.systemDefault()): Ask? {
        val evening = evening(at) ?: return null
        if (asked == evening) return null
        if (last != null && last >= evening.atTime(17, 0).atZone(zone).toInstant().toEpochMilli()) return null
        val recent = at.minusDays(RECENT_DAYS).atZone(zone).toInstant().toEpochMilli()
        val show = shelf.firstOrNull { it.second.updatedAt >= recent }?.first
        val more = show?.let { Ask(if (it.name.length <= NAME_MAX) "More of ${it.name}?" else "Another episode?", Kind.TV) }
        val late = at.hour >= 22 || at.hour < 3
        val filmNight = evening.dayOfWeek == DayOfWeek.FRIDAY || evening.dayOfWeek == DayOfWeek.SATURDAY
        return when {
            // Late, an episode or a short film is what still fits.
            late && more != null -> more
            late && films.any { TimeFit.UNDER_2H.fits(it.runtime) } -> Ask("Something short tonight?", Kind.MOVIE, TimeFit.UNDER_2H)
            filmNight && films.isNotEmpty() -> Ask("A film tonight?", Kind.MOVIE)
            more != null -> more
            films.isNotEmpty() -> Ask("Something for tonight?", Kind.MOVIE)
            else -> Ask("Something for tonight?", Kind.TV)
        }
    }

    /** [pick] from everything waiting, films and shows alike: it's about your evening, whichever list is open. */
    fun current(ctx: Context): Ask? {
        val watches = Store.diary()
        val today = now().toLocalDate()
        return pick(
            now(),
            prefs(ctx).getLong("tonight_asked", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay),
            // A watch logged from memory isn't tonight's; a show on the shelf counts from when it last moved on.
            watches.filter { !it.backfill }.maxOfOrNull { if (Shows.onShelf(it)) it.updatedAt else it.createdAt },
            Store.shelf().mapNotNull { w -> Store.title(w.titleId)?.let { it to w } },
            Store.watchlist().filter { it.kind == Kind.MOVIE && it.isOut(today) },
        )
    }

    /** It has asked, or you went to Tonight yourself: quiet until tomorrow evening. */
    fun done(ctx: Context) {
        val e = evening(now()) ?: return
        prefs(ctx).edit().putLong("tonight_asked", e.toEpochDay()).apply()
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE)

    /** A show counts as one you're in the middle of if it moved on within this many days. */
    private const val RECENT_DAYS = 10L

    /** The longest name that fits on the button. */
    private const val NAME_MAX = 20
}
