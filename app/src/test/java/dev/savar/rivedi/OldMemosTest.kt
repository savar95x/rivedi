package dev.savar.rivedi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OldMemosTest {
    private fun memo(file: String) = Memo(file, 60_000, 1L, wave = listOf(10, 20), transcript = "loved it")

    @Test fun twinIsTheSameNameAsOgg() {
        assertEquals("memo-abc.ogg", OldMemos.twin("memo-abc.m4a"))
    }

    @Test fun movedMemoKeepsEverythingButTheFile() {
        val m = OldMemos.upgrade(memo("a.m4a")) { it == "a.ogg" }
        assertEquals(memo("a.m4a").copy(file = "a.ogg"), m)
    }

    @Test fun notMovedYetStays() {
        assertEquals(memo("a.m4a"), OldMemos.upgrade(memo("a.m4a")) { false })
        assertEquals(memo("b.ogg"), OldMemos.upgrade(memo("b.ogg")) { true })
    }

    @Test fun anotherPhonesOldCopyNeverComesBack() {
        // The merged union of a moved watch and an older copy of it: one memo, the .ogg.
        val merged = OldMemos.tidy(listOf(memo("a.ogg"), memo("a.m4a"), memo("b.ogg"))) { false }
        assertEquals(listOf("a.ogg", "b.ogg"), merged.map { it.file })
    }

    @Test fun orderIsKept() {
        val out = OldMemos.tidy(listOf(memo("1.m4a"), memo("2.ogg"), memo("3.m4a"))) { it == "1.ogg" }
        assertEquals(listOf("1.ogg", "2.ogg", "3.m4a"), out.map { it.file })
    }

    @Test fun lengthMustMatch() {
        assertTrue(OldMemos.sameLength(60_000, 60_300))
        assertTrue(OldMemos.sameLength(400_000, 407_000))
        assertFalse(OldMemos.sameLength(60_000, 58_000))
        assertFalse(OldMemos.sameLength(2_000, 2_600))
    }

    @Test fun messageSaysWhatHappened() {
        assertEquals(
            "Converted 12 old memos to the new format, saved 3.1 MB. All 26 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(12, 3_140_000, 0, 0, memos = 26, stillOld = 0)),
        )
        assertEquals(
            "Converted 1 old memo to the new format, saved 40 KB. Google Drive has the new files. All 3 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(1, 40_500, 0, 0, OldMemos.InDrive.UPLOADED, memos = 3)),
        )
        assertEquals(
            "No old memos to convert. All 26 voice memos are in the new format.",
            OldMemos.message(OldMemos.Report(0, 0, 0, 0, memos = 26)),
        )
        assertEquals(
            "Converted 2 old memos to the new format, saved 1.0 MB. 1 old memo couldn't be converted and stays as it was. Google Drive will get the new files at its next sync. 1 of 9 voice memos is still in the old format.",
            OldMemos.message(OldMemos.Report(2, 1_000_000, 1, 0, OldMemos.InDrive.LATER, memos = 9, stillOld = 1)),
        )
        assertEquals("No old memos to convert. Your journal has no voice memos yet.", OldMemos.message(OldMemos.Report(0, 0, 0, 0)))
    }
}
