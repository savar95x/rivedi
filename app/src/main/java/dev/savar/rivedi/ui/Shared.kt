@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Poster-to-page (0.50): the poster you tap grows into the title page's header, and Back shrinks it home. The route
 * stack's AnimatedContent sits in a SharedTransitionLayout ([LocalShared]); each page gets its AnimatedContent scope
 * ([LocalPageScope]). A poster that can open its page carries a key unique on its screen ("w:<title>", "d:<watch>",
 * "t:<page>") and opens `Route.TitlePage(id, from = key)`; the page's header takes the same key.
 */
val LocalShared = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun Modifier.posterShared(key: String?): Modifier {
    if (key == null) return this
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) {
        val state = rememberSharedContentState("poster:$key")
        DisposableEffect(state) {
            PosterFlight.states += state
            onDispose { PosterFlight.states -= state }
        }
        this@posterShared.sharedBounds(
            state,
            page,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(260)),
        )
    }
}

/**
 * Entry card to entry page (0.94.40, the owner's pick): the card or row you tap under Your entries grows into the
 * entry's page, and Back shrinks the page into it. Both carry "entry:<watch>"; the bounds morph on the shared
 * default spring, clipped to the card's 24 dp corners, while the card's content fades out and the page's fades in.
 */
@Composable
fun Modifier.entryShared(watchId: String): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    return with(shared) {
        this@entryShared.sharedBounds(
            rememberSharedContentState("entry:$watchId"),
            page,
            enter = fadeIn(tween(220, delayMillis = 60)),
            exit = fadeOut(tween(120)),
            clipInOverlayDuringTransition = OverlayClip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)),
        )
    }
}

/**
 * The pages' cross-fade while a poster flies between them (MainActivity): the old page out, then the new one in. Kept
 * here so [aboveFlyingPoster] fades the bars it lifts out of the page exactly as the page fades.
 */
internal fun <T> heroIn(): FiniteAnimationSpec<T> = tween(Through.IN + 40, delayMillis = Through.OUT)
internal fun <T> heroOut(): FiniteAnimationSpec<T> = tween(Through.OUT)

/** Every poster on screen that can fly; one is flying when it and its partner on the other page are both there. */
internal object PosterFlight {
    val states = mutableStateListOf<SharedTransitionScope.SharedContentState>()
    val flying: Boolean get() = states.any { it.isMatchFound }
}

/**
 * Headers, the tab bar and the floating button stay in front of a flying poster (0.94.54, the owner: "the posters
 * ALWAYS behind the headers and the navbar and the bottom right button"). A shared poster is drawn in the transition's
 * overlay, above both pages; while one flies, these are drawn in the overlay too, one layer up. Not while a poster is
 * lifted (the bars sit blurred under it) or for the entry card's container transform, whose page must stay whole.
 *
 * How they fade (0.94.61). 0.94.54 faded them with their page, which fades through the page colour, so mid-flight they
 * were half see-through and the poster showed through them; 0.94.58 put a box of the page colour behind them, which on
 * the owner's phone read as black bands over the other page. Now a [chrome] bar cross-fades instead: coming in, it
 * fades in while the old page fades out (heroOut), so it's whole by the time the poster travels under it; going, it
 * stays whole and fades out as the new page fades in (heroIn). A clear bar (the title page's) keeps its page's fade.
 */
@Composable
internal fun Modifier.aboveFlyingPoster(chrome: Boolean = true): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    val nav = LocalNav.current
    val fade by page.transition.animateFloat(
        transitionSpec = {
            val coming = targetState == EnterExitState.Visible
            if (chrome) { if (coming) heroOut() else heroIn() } else { if (coming) heroIn() else heroOut() }
        },
        label = "aboveFlyingPoster",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    val lifted: () -> Boolean = { shared.isTransitionActive && PosterFlight.flying && nav.peekAmount == 0f }
    return with(shared) {
        this@aboveFlyingPoster
            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f, renderInOverlay = lifted)
            .graphicsLayer { if (lifted()) alpha = fade }
    }
}
