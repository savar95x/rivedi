@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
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
        this@posterShared.sharedBounds(
            rememberSharedContentState("poster:$key"),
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
