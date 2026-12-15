package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OldMemosTest {
    private fun memo(file: String) = Memo(file, 60_000, 1L, wave = listOf(10, 20), transcript = "loved it")

    @Test fun twinIsTheSameNameAsOpus() {
        assertEquals("memo-abc.opus", OldMemos.twin("memo-abc.m4a"))
        assertEquals("memo-abc.opus", OldMemos.twin("memo-abc.ogg"))
        assertTrue(OldMemos.old("a.m4a") && OldMemos.old("a.ogg"))
        assertFalse(OldMemos.old("a.opus"))
    }

    @Test fun movedMemoKeepsEverythingButTheFile() {
        assertEquals(memo("a.m4a").copy(file = "a.opus"), OldMemos.upgrade(memo("a.m4a")) { it == "a.opus" })
        assertEquals(memo("b.ogg").copy(file = "b.opus"), OldMemos.upgrade(memo("b.ogg")) { it == "b.opus" })
    }

    @Test fun newestTwinWins() {
        // An .m4a moved to .ogg by migration v1 and again to .opus: the .opus.
        assertEquals("a.opus", OldMemos.upgrade(memo("a.m4a")) { true }.file)
        assertEquals("a.ogg", OldMemos.upgrade(memo("a.m4a")) { it == "a.ogg" }.file)
    }

    @Test fun notMovedYetStays() {
        assertEquals(memo("a.m4a"), OldMemos.upgrade(memo("a.m4a")) { false })
        assertEquals(memo("b.opus"), OldMemos.upgrade(memo("b.opus")) { true })
    }

    @Test fun anotherPhonesOldCopyNeverComesBack() {
        // The merged union of a moved watch and older copies of it: one memo, the .opus.
        val merged = OldMemos.tidy(listOf(memo("a.opus"), memo("a.ogg"), memo("a.m4a"), memo("b.opus"))) { false }
        assertEquals(listOf("a.opus", "b.opus"), merged.map { it.file })
    }

    @Test fun orderIsKept() {
        val out = OldMemos.tidy(listOf(memo("1.ogg"), memo("2.opus"), memo("3.ogg"))) { it == "1.opus" }
        assertEquals(listOf("1.opus", "2.opus", "3.ogg"), out.map { it.file })
    }

    @Test fun lengthMustMatch() {
        assertTrue(OldMemos.sameLength(60_000, 60_300))
        assertTrue(OldMemos.sameLength(400_000, 407_000))
        assertFalse(OldMemos.sameLength(60_000, 58_000))
        assertFalse(OldMemos.sameLength(2_000, 2_600))
    }

    @Test fun messageSaysWhatHappened() {
        assertEquals(
            "Packed 12 old memos into the new format, saved 3.1 MB. All 26 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(12, 3_140_000, 0, 0, memos = 26, stillOld = 0)),
        )
        assertEquals(
            "Packed 1 old memo into the new format, saved 40 KB. Google Drive has the new files. All 3 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(1, 40_500, 0, 0, OldMemos.InDrive.UPLOADED, memos = 3)),
        )
        assertEquals(
            "No old memos to pack. All 26 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(0, 0, 0, 0, memos = 26)),
        )
        assertEquals(
            "Packed 2 old memos into the new format, saved 1.0 MB. 1 old memo couldn't be packed and stays as it was. Google Drive will get the new files at its next sync. 1 of 9 voice memos is still in the old format.",
            OldMemos.message(OldMemos.Report(2, 1_000_000, 1, 0, OldMemos.InDrive.LATER, memos = 9, stillOld = 1)),
        )
        assertEquals("No old memos to pack. Your journal has no voice memos yet.", OldMemos.message(OldMemos.Report(0, 0, 0, 0)))
    }
}
