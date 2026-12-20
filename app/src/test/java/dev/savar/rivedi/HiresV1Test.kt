package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Hires v1 (1.0.3): IMDb's answer read, and Amazon's image asked for at a width. */
@RunWith(RobolectricTestRunner::class) // org.json is Android's
class HiresV1Test {
    private val answer = """{"d":[{"i":{"height":3600,"imageUrl":"https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg","width":2430},"id":"tt0816692","l":"Interstellar","q":"feature","s":"Matthew McConaughey","y":2014},{"id":"tt9999999","l":"Other"}],"q":"tt0816692","v":1}"""

    @Test fun parseTakesTheMatchingTitlesImage() {
        assertEquals("https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg", HiresV1.parse(answer, "tt0816692"))
    }

    @Test fun parseNullWithoutAnImageOrAMatch() {
        assertNull(HiresV1.parse(answer, "tt9999999")) // matched, but no "i"
        assertNull(HiresV1.parse(answer, "tt0000001"))
        assertNull(HiresV1.parse("""{"v":1}""", "tt0816692"))
    }

    @Test fun sizedSwapsTheV1Suffix() {
        assertEquals("https://m.media-amazon.com/images/M/MV5Babc@._V1_SX600.jpg", HiresV1.sized("https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg", 600))
        assertEquals("https://m.media-amazon.com/images/M/MV5Babc@._V1_SX2000.jpg", HiresV1.sized("https://m.media-amazon.com/images/M/MV5Babc@._V1_SX300.jpg", 2000))
        assertEquals("https://example.org/a.jpg", HiresV1.sized("https://example.org/a.jpg", 600))
    }
}
