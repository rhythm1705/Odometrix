package app.riviamigo.core.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Applies a Material 3 Expressive container-transform shared bounds transition when inside a
 * [SharedTransitionLayout] + Navigation 3 animated content scope, and no-ops cleanly in
 * previews or expanded side-by-side adaptive panes.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.riviamigoSharedBounds(
    key: String,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = LocalAnimatedVisibilityScope.current ?: return this
    return with(sharedScope) {
        this@riviamigoSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = { _, _ ->
                spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
        )
    }
}
