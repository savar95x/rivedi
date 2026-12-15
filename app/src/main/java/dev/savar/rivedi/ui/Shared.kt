@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
 * The pages' cross-fade while a poster flies between them (MainActivity): the old page out, then the new one in.
 */
internal fun <T> heroIn(): FiniteAnimationSpec<T> = tween(Through.IN + 40, delayMillis = Through.OUT)
internal fun <T> heroOut(): FiniteAnimationSpec<T> = tween(Through.OUT)

/** Every poster on screen that can fly; one is flying when it and its partner on the other page are both there. */
internal object PosterFlight {
    val states = mutableStateListOf<SharedTransitionScope.SharedContentState>()
    val flying: Boolean get() = states.any { it.isMatchFound }
}

/** Which way a bar leaves the screen while a poster flies: off the top, or off the bottom. */
internal enum class BarEdge { Top, Bottom }

/**
 * The bars get out of a flying poster's way (0.94.65, the owner's pick: "Poster on top, bars slide away"). A poster
 * in the top half has to cross the header and search bar to reach its page, so it can't stay behind them: it flies on
 * top (the transition's overlay, above both pages) and Page's top bars, the QuickReturnBar and the title page's bar
 * slide up off the screen while [BarEdge.Bottom] ones (TabBar, FoldingFab) slide down. Leaving, a page's bars slide out as
 * it fades; coming in, they start off the screen and slide back as the poster lands ([ARRIVE]). Not while a poster is
 * lifted (the bars sit blurred under it) or for the entry card's container transform, whose page must stay whole.
 *
 * 0.94.54–0.94.61 drew these bars above the poster instead; on the owner's phone the poster showed through them
 * mid-fade (0.94.54), a page-coloured cover read as black bands (0.94.58), and a cross-fade still collided (0.94.61).
 */
@Composable
internal fun Modifier.clearOfFlyingPoster(edge: BarEdge): Modifier {
    val shared = LocalShared.current ?: return this
    val page = LocalPageScope.current ?: return this
    val nav = LocalNav.current
    val flying by remember(shared) {
        derivedStateOf { shared.isTransitionActive && PosterFlight.flying && nav.peekAmount == 0f }
    }
    val leaving = page.transition.targetState == EnterExitState.PostExit
    val away = remember { Animatable(0f) }
    LaunchedEffect(flying, leaving) {
        when {
            flying && leaving -> away.animateTo(1f, tween(SLIDE_OUT, easing = FastOutLinearInEasing))
            // Coming in: off the screen at once, then back as the poster lands (0.94.68). Waiting for the transition to
            // end (0.94.65) kept the bars gone for half a second after the poster had landed (the owner: "bonkers").
            flying -> { away.snapTo(1f); away.animateTo(0f, tween(SLIDE_IN, delayMillis = ARRIVE, easing = LinearOutSlowInEasing)) }
            else -> away.animateTo(0f, tween(SLIDE_IN, easing = LinearOutSlowInEasing))
        }
    }
    // How far the bar has to travel to be off the screen: below its bottom edge for a top bar, above its top for a
    // bottom one. Read where it sits before it slides, so the slide itself doesn't change it.
    val travel = remember { FloatArray(1) }
    return this
        .onGloballyPositioned {
            val y = it.positionInRoot().y
            travel[0] = if (edge == BarEdge.Top) y + it.size.height else it.findRootCoordinates().size.height - y
        }
        .graphicsLayer {
            val f = away.value
            if (f != 0f) translationY = if (edge == BarEdge.Top) -travel[0] * f else travel[0] * f
        }
}

private const val SLIDE_OUT = 160
private const val SLIDE_IN = 220

/** When the coming page's bars start back: the poster lands about 200 ms after the tap (the owner's 60 fps recording). */
private const val ARRIVE = 100
