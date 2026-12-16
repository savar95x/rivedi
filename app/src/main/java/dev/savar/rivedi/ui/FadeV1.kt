@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/**
 * **Fade animations v1** (0.95.9, the owner's experiment, his name for it). Everything here replaces the fade-through
 * ([Through]: the old screen out in 90 ms, a dark gap, the new one in) where a screen has nothing of its own to move:
 *
 * - **Switching tabs:** Gmail's way. The old tab goes at once and the new one is there in 90 ms (from 40 %), no
 *   scale, no dark gap between them.
 * - **Opening and closing a page** (Settings, Tonight, Lines, a title page not opened from its poster…): the page
 *   slides in from the right over the one under it, which drifts a quarter of the way left and dims; Back slides it
 *   off to the right. Both pages stay solid: nothing fades.
 * - **A Rewind card opening its page** (all but You and the crowd, whose graph already moves): the card grows into
 *   the page with the page drawn inside it at full size, so the page rises out of the card instead of cross-fading
 *   over a darkening Rewind; Back shrinks it home.
 *
 * Poster-to-page, an entry growing from its card, Lines and You and the crowd keep their own transitions.
 *
 * To roll it back ("remove fade animations v1"): set [ON] to false (the old transitions come back exactly), or delete
 * this file and every `FadeV1` branch (MainActivity, RewindDetailScreen), then the line in CLAUDE.md.
 */
internal object FadeV1 {
    const val ON = true

    /** Tabs: how long the new one takes to come in, and from how see-through. */
    const val TAB_IN = 90
    const val TAB_FROM = 0.4f

    /** Pages: forward and Back. */
    const val PAGE = 320
    const val PAGE_BACK = 280

    /** A Rewind card growing into its page. */
    const val REVEAL = 380

    /** Material 3's emphasized curve: quick away, long gentle settle. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    val tabs: ContentTransform
        get() = ContentTransform(
            fadeIn(tween(TAB_IN, easing = LinearOutSlowInEasing), initialAlpha = TAB_FROM),
            fadeOut(snap()),
            sizeTransform = null,
        )

    /** A page coming on ([forward]) or going off (Back). The page under it moves a quarter as far and dims. */
    fun page(forward: Boolean): ContentTransform = if (forward) {
        ContentTransform(
            slideInHorizontally(tween(PAGE, easing = Emphasized)) { it },
            slideOutHorizontally(tween(PAGE, easing = Emphasized)) { -it / 4 } + fadeOut(tween(PAGE), targetAlpha = 0.55f),
            sizeTransform = null,
        )
    } else {
        ContentTransform(
            slideInHorizontally(tween(PAGE_BACK, easing = Emphasized)) { -it / 4 } + fadeIn(tween(PAGE_BACK), initialAlpha = 0.55f),
            slideOutHorizontally(tween(PAGE_BACK, easing = Emphasized)) { it },
            // The page going off stays on top of the one coming back.
            targetContentZIndex = -1f,
            sizeTransform = null,
        )
    }

    /**
     * Rewind ↔ a Rewind page: the pages themselves don't fade. Rewind stays as it is under the growing card until
     * the card fills the screen; on Back it's there at once under the shrinking page. The card and the page are drawn
     * by [rewindShared] in the transition's overlay, above both.
     */
    fun rewind(opening: Boolean): ContentTransform = if (opening) {
        ContentTransform(fadeIn(tween(1, delayMillis = REVEAL)), fadeOut(tween(1, delayMillis = REVEAL)), sizeTransform = null)
    } else {
        ContentTransform(EnterTransition.None, fadeOut(snap()), sizeTransform = null)
    }

    /** Whether a Rewind page opens this way: every one but You and the crowd. */
    fun reveals(id: String): Boolean = ON && id != "crowd"

    // The card's and the page's own content inside the growing bounds ([rewindShared]): a 90 ms hand-over at the
    // start (opening) or the end (Back), otherwise both stay solid.
    private const val SWAP = 90
    fun pageEnter(): EnterTransition = fadeIn(tween(SWAP))
    fun pageExit(): ExitTransition = fadeOut(tween(SWAP, delayMillis = REVEAL - SWAP))
    fun cardEnter(): EnterTransition = fadeIn(tween(SWAP, delayMillis = REVEAL - SWAP))
    fun cardExit(): ExitTransition = fadeOut(tween(SWAP))
}
