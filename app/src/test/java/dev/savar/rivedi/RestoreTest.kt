package dev.savar.rivedi

import dev.savar.rivedi.RestoreTracker.Shown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When the first-restore state may show (0.95.30): only for a real restore, never a stuck or false "restoring". */
class RestoreTest {
    @Test fun nothingInDriveNeverShows() {
        val r = RestoreTracker()
        r.listed(localItems = 0, pulling = 0)
        assertNull(r.shown)
        r.synced()
        assertNull(r.shown)
    }

    @Test fun aPhoneWithAnythingOnItNeverShows() {
        val r = RestoreTracker()
        r.listed(localItems = 1, pulling = 40) // a second phone with one title, or only deleted items
        assertNull(r.shown)
        r.progress(20)
        r.failed(offline = true)
        assertNull(r.shown)
    }

    @Test fun aFirstRestoreShowsProgressAndEndsAtTheMerge() {
        val r = RestoreTracker()
        r.listed(localItems = 0, pulling = 40)
        assertEquals(Shown.Restoring(0, 40), r.shown)
        r.progress(10)
        assertEquals(Shown.Restoring(10, 40), r.shown)
        r.progress(8) // downloads finish out of order: never goes backwards
        assertEquals(Shown.Restoring(10, 40), r.shown)
        r.progress(99)
        assertEquals(Shown.Restoring(40, 40), r.shown)
        assertEquals(1f, (r.shown as Shown.Restoring).progress)
        r.merged()
        assertNull(r.shown)
        // Uploading memos afterwards fails: the journal is already here, so that's no failed restore.
        r.failed(offline = false)
        assertNull(r.shown)
    }

    @Test fun laterRoutineSyncsNeverShow() {
        val r = RestoreTracker()
        r.listed(0, 40); r.merged(); r.synced()
        r.listed(localItems = 80, pulling = 3)
        assertNull(r.shown)
    }

    @Test fun aFailedRestoreOffersTryAgainAndClears() {
        val r = RestoreTracker()
        r.listed(0, 40); r.progress(12)
        r.failed(offline = true)
        assertEquals(Shown.Failed(offline = true), r.shown)
        r.progress(20) // a straggler download after the failure doesn't bring the spinner back
        assertEquals(Shown.Failed(offline = true), r.shown)
        r.listed(0, 40) // Try again: Drive still has it all
        assertEquals(Shown.Restoring(0, 40), r.shown)
        r.merged()
        assertNull(r.shown)
    }

    @Test fun aFailureClearsWhenSyncWorksOrTurnsOff() {
        val r = RestoreTracker()
        r.listed(0, 5); r.failed(offline = false)
        assertEquals(Shown.Failed(offline = false), r.shown)
        r.synced()
        assertNull(r.shown)
        r.listed(0, 5); r.failed(offline = false)
        r.off()
        assertNull(r.shown)
        r.listed(0, 5); r.failed(offline = true)
        r.listed(0, 0) // Drive emptied meanwhile: nothing left to restore
        assertNull(r.shown)
    }

    @Test fun turningSyncOffMidRestoreClearsIt() {
        val r = RestoreTracker()
        r.listed(0, 40); r.progress(3)
        r.off()
        r.progress(4); r.merged()
        assertNull(r.shown)
    }
}
