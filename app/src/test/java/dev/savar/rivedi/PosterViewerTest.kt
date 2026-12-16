package dev.savar.rivedi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Test

/** 0.95.19: where the zoomed poster in the viewer may sit. */
class PosterViewerTest {
    private val box = Size(1000f, 2000f)
    private val poster = Size(600f, 900f)

    /** By value, so a -0.0 from coerceIn(-0, 0) counts as centred (Offset compares its packed bits). */
    private fun assertEquals(want: Offset, got: Offset) {
        org.junit.Assert.assertEquals(want.x, got.x, 0f)
        org.junit.Assert.assertEquals(want.y, got.y, 0f)
    }

    @Test fun centredWhileSmallerThanTheScreen() {
        assertEquals(Offset.Zero, clampPan(Offset(300f, -400f), poster, box, 1f))
        // 1.5×: 900 wide, still narrower than 1000, and 1350 tall, shorter than 2000.
        assertEquals(Offset.Zero, clampPan(Offset(300f, -400f), poster, box, 1.5f))
    }

    @Test fun edgesStayOutsideTheScreen() {
        // 4×: 2400 × 3600, so the centre may move 700 across and 800 up or down.
        assertEquals(Offset(700f, -800f), clampPan(Offset(5000f, -5000f), poster, box, 4f))
        assertEquals(Offset(-200f, 300f), clampPan(Offset(-200f, 300f), poster, box, 4f))
    }

    @Test fun oneAxisCanPanBeforeTheOther() {
        // 2×: 1200 wide (100 each side to pan), 1800 tall (still centred).
        assertEquals(Offset(100f, 0f), clampPan(Offset(400f, 400f), poster, box, 2f))
    }
}
