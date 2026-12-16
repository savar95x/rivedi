@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.ContentTransform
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
 * - **A Rewind card opening its page** (all but You and the crowd, whose graph already moves): the page slides in
 *   like any other (0.95.12; 0.95.9–0.95.11 grew the card into it).
 *
 * Poster-to-page, an entry growing from its card, a line's poster to its film's lines and You and the crowd keep
 * their own transitions.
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

    /** The tab bar's mark (0.95.10): under the new tab at once, growing from this share of its width in [MARK] ms. */
    const val MARK = 150
    const val MARK_FROM = 0.4f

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
     * Whether a Rewind page slides in like any other page (0.95.12, the owner: "make every other transition a
     * sliding animation"): every one but You and the crowd, whose graph moves into its page. A line's poster flying
     * to its film's lines is a FilmLines route and isn't touched. 0.95.9–0.95.11 grew the card into its page instead.
     */
    fun slides(id: String): Boolean = ON && id != "crowd"
}
