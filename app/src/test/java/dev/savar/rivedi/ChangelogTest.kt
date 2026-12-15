package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Test

class ChangelogTest {
    @Test fun parsesReleasesBulletsAndNesting() {
        val md = """
            # Changelog

            ## [0.94.2] - 2026-12-15
            - **Settings**: rows like the `Diary`.
              - Groups: Look · Sync.
            - A long line
            that wraps.

            ## [0.94.1] - 2026-12-14
            - See [the page](https://example.com).
        """.trimIndent()
        val r = Changelog.parse(md)
        assertEquals(listOf("0.94.2", "0.94.1"), r.map { it.version })
        assertEquals("2026-12-15", r[0].date)
        assertEquals(Changelog.Item("Settings: rows like the Diary.", 0), r[0].items[0])
        assertEquals(1, r[0].items[1].depth)
        assertEquals("A long line that wraps.", r[0].items[2].text)
        assertEquals("See the page.", r[1].items[0].text)
        assertEquals("15 Dec 2026", Changelog.day("2026-12-15"))
    }
}
