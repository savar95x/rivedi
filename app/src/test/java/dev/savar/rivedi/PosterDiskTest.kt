package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Test

/** The poster cache's trim order (0.94.48): files of no journal title first, then journal posters, oldest used first. */
class PosterDiskTest {
    private val mb = 1_000_000L
    private fun e(name: String, size: Long, used: Long) = PosterDisk.Entry(name, size * mb, used)

    private val files = listOf(
        e("j1", 30, used = 1), // journal, oldest
        e("j2", 30, used = 2),
        e("j3", 30, used = 5), // journal, newest
        e("s1", 10, used = 9), // a search leftover, used most recently of all
        e("s2", 10, used = 3),
    )
    private val journal = setOf("j1", "j2", "j3")

    @Test fun nothingWhenUnderTarget() {
        assertEquals(emptyList<String>(), PosterDisk.plan(files, journal, 110 * mb))
        assertEquals(emptyList<String>(), PosterDisk.plan(emptyList(), journal, PosterDisk.TARGET))
    }

    @Test fun nonJournalFilesGoFirstAndItStopsAtTarget() {
        // 110 MB: the two non-journal files (oldest first) bring it to 90 MB, even though s1 was used after every
        // journal poster; no journal poster goes.
        assertEquals(listOf("s2", "s1"), PosterDisk.plan(files, journal, 90 * mb))
    }

    @Test fun thenTheOldestJournalPosters() {
        assertEquals(listOf("s2", "s1", "j1", "j2"), PosterDisk.plan(files, journal, 50 * mb))
    }

    @Test fun capAndTarget() {
        assertEquals(100 * mb, PosterDisk.CAP)
        assertEquals(90 * mb, PosterDisk.TARGET)
    }

    @Test fun fileNamesMatchTheCache() {
        val url = "https://upload.wikimedia.org/wikipedia/en/b/bc/Interstellar_film_poster.jpg"
        assertEquals("${url.hashCode().toUInt()}.img", PosterDisk.name(url))
    }
}
