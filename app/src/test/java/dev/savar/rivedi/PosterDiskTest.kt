package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The poster cache's trim order (0.94.48): files of no journal title first, then journal posters, oldest used first. */
@RunWith(RobolectricTestRunner::class) // Images (backoffMs) holds Android caches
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

    @Test fun smallDownloadsAreKeptAsTheyCame() {
        // 0.95.20: Wikipedia's film posters (about 220 to 300 px) skip the lossy WebP pass; wider ones still shrink.
        assertEquals(true, Images.keepAsIs(264))
        assertEquals(true, Images.keepAsIs(Images.STORED_PX))
        assertEquals(false, Images.keepAsIs(Images.STORED_PX + 1))
        assertEquals(false, Images.keepAsIs(0))
    }

    @Test fun webpHeader() {
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.US_ASCII)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0x10, 0x4A, 0x46, 0x49, 0x46, 0, 1)
        assertEquals(true, PosterDisk.isWebp(webp))
        assertEquals(false, PosterDisk.isWebp(jpeg))
        assertEquals(false, PosterDisk.isWebp(ByteArray(4)))
    }

    @Test fun slowDownWaits() {
        // The host's Retry-After wins; without one, 2, 4, 8, 16 s; always within 1 to 30 s.
        assertEquals(11_000L, Images.backoffMs(11, 0))
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L), (0..4).map { Images.backoffMs(null, it) })
        assertEquals(1_000L, Images.backoffMs(0, 0))
        assertEquals(30_000L, Images.backoffMs(600, 0))
    }
}
