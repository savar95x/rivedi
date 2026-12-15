@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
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

/** Every poster on screen that can fly; one is flying when it and its partner on the other page are both there. */
internal object PosterFlight {
    val states = mutableStateListOf<SharedTransitionScope.SharedContentState>()
    val flying: Boolean get() = states.any { it.isMatchFound }
}

/**
 * The tab bar stays in front of a flying poster (0.94.74, the owner: a poster under the bottom bar "abruptly comes
 * through" it; "fix that" for the bar at the bottom). A shared poster is drawn in the transition's overlay, above both
 * pages; while one flies, the tab bar is drawn there too, one layer up, faded as its page fades (the overlay doesn't
 * see the page's own fade, so the same specs as MainActivity's poster cross-fade). Not while a poster is lifted (the
 * bar sits blurred under it). Only the tab bar for now: the top bars are still being decided with the owner, and
 * 0.94.54–0.94.68's attempts at them were undone in 0.94.72.
 */
@Composable
internal fun Modifier.aboveFlyingPoster(): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    val nav = LocalNav.current
    val fade by page.transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) tween(Through.IN + 40, delayMillis = Through.OUT) else tween(Through.OUT)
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
