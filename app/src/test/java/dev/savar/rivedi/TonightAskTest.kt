package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** When the Watchlist asks about tonight, and what (1.1.0). 22 December 2026 is a Tuesday. */
class TonightAskTest {
    private val tue = LocalDate.of(2026, 12, 22)
    private val fri = LocalDate.of(2026, 12, 25)
    private fun ms(at: LocalDateTime) = at.toInstant(ZoneOffset.UTC).toEpochMilli()
    private val office = Title(id = "s", kind = Kind.TV, name = "The Office")
    private val long = Title(id = "l", kind = Kind.MOVIE, name = "Heat", runtime = 170)
    private val short = Title(id = "k", kind = Kind.MOVIE, name = "Whiplash", runtime = 107)
    private fun on(t: Title, at: LocalDateTime) = t to Watch(titleId = t.id, watching = true, updatedAt = ms(at))
    private val shelf = listOf(on(office, tue.minusDays(1).atTime(21, 0)))
    private fun ask(at: LocalDateTime, shelf: List<Pair<Title, Watch>> = this.shelf, films: List<Title> = listOf(long, short), asked: LocalDate? = null, last: Long? = null) =
        TonightAsk.pick(at, asked, last, shelf, films, ZoneOffset.UTC)

    @Test fun onlyInTheEvening() {
        assertNull(ask(tue.atTime(9, 0))); assertNull(ask(tue.atTime(16, 59))); assertNull(ask(tue.atTime(3, 0)))
        assertEquals("More of The Office?", ask(tue.atTime(17, 0))?.text)
        // After midnight it's still last night's.
        assertEquals(tue, TonightAsk.evening(tue.plusDays(1).atTime(1, 30)))
    }

    @Test fun onceAnEvening() {
        assertNull(ask(tue.atTime(21, 0), asked = tue))
        assertNull(ask(tue.plusDays(1).atTime(1, 0), asked = tue))
        assertEquals("More of The Office?", ask(tue.atTime(21, 0), asked = tue.minusDays(1))?.text)
    }

    @Test fun quietOnceYouveWatched() {
        assertNull(ask(tue.atTime(22, 30), last = ms(tue.atTime(20, 0))))
        assertNull(ask(tue.plusDays(1).atTime(0, 30), last = ms(tue.atTime(23, 0))))
        assertEquals("More of The Office?", ask(tue.atTime(20, 0), last = ms(tue.atTime(11, 0)))?.text)
    }

    @Test fun whatItOffers() {
        val old = listOf(on(office, tue.minusDays(30).atTime(21, 0)))
        // Friday and Saturday are for films, until it's late.
        assertEquals(TonightAsk.Ask("A film tonight?", Kind.MOVIE), ask(fri.atTime(20, 0)))
        assertEquals("More of The Office?", ask(fri.atTime(23, 0))?.text)
        // Nothing on the go: something short late, else the open question.
        assertEquals(TonightAsk.Ask("Something short tonight?", Kind.MOVIE, TimeFit.UNDER_2H), ask(tue.atTime(22, 30), old))
        assertEquals(TonightAsk.Ask("Something for tonight?", Kind.MOVIE), ask(tue.atTime(20, 0), old))
        assertEquals("Something for tonight?", ask(tue.atTime(23, 0), old, listOf(long))?.text)
        assertEquals(Kind.TV, ask(tue.atTime(20, 0), old, emptyList())?.kind)
        // A name too long for the button.
        val name = office.copy(name = "It's Always Sunny in Philadelphia")
        assertEquals("Another episode?", ask(tue.atTime(20, 0), listOf(on(name, tue.minusDays(1).atTime(21, 0))))?.text)
    }

    /** The length it asked about is undone when Tonight next opens by itself; one you chose is kept. */
    @Test fun lentLength() {
        ExplorePrefs.opened(Kind.MOVIE, TimeFit.UNDER_2H); assertEquals(TimeFit.UNDER_2H, ExplorePrefs.time)
        ExplorePrefs.opened(Kind.MOVIE); assertEquals(TimeFit.ANY, ExplorePrefs.time)
        ExplorePrefs.time = TimeFit.OVER_3H; ExplorePrefs.opened(Kind.MOVIE); assertEquals(TimeFit.OVER_3H, ExplorePrefs.time)
        ExplorePrefs.time = TimeFit.ANY
    }

    /** A Shuffle is always [Reel.SPIN] posters long, lands on what was dealt, and changes nothing you can see as it starts. */
    @Test
    fun shuffleSpin() {
        for (n in listOf(3, 5, 16, 17, 140)) {
            val r = Reel(n)
            var page = (Int.MAX_VALUE / 2).let { it - it % n }
            assertEquals(0, r.index(page))
            val rnd = kotlin.random.Random(n)
            repeat(50) {
                val to = rnd.nextInt(n)
                val from = r.index(page)
                val seen = (-2..2).map { r.index(page + it) }
                val ahead = r.ahead(page, to)
                val target = r.turn(page, to)
                assertEquals(Reel.SPIN, target - page)
                assertEquals(seen, (-2..2).map { r.index(page + it) })
                assertEquals(if (to == from) (to + 1) % n else to, r.index(target))
                // Every poster on the way, and beside the one it lands on, was loaded ahead.
                assertTrue((page..target + 2).all { r.index(it) in ahead })
                page = target
            }
        }
    }
}
