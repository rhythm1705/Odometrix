package app.riviamigo.core.designsystem

import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * Compose [Shape] backed by an [androidx.graphics.shapes.RoundedPolygon], automatically
 * normalized to fit the composable's layout bounds.
 */
class RoundedPolygonShape(
    private val polygon: RoundedPolygon,
    private val rotationDegrees: Float = 0f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val bounds = polygon.calculateBounds()
        val width = (bounds[2] - bounds[0]).coerceAtLeast(1e-4f)
        val height = (bounds[3] - bounds[1]).coerceAtLeast(1e-4f)
        val matrix = Matrix().apply {
            postTranslate(-bounds[0] - width / 2f, -bounds[1] - height / 2f)
            if (rotationDegrees != 0f) {
                postRotate(rotationDegrees)
            }
            postScale(size.width / width, size.height / height)
            postTranslate(size.width / 2f, size.height / 2f)
        }
        val androidPath = polygon.toPath()
        androidPath.transform(matrix)
        return Outline.Generic(androidPath.asComposePath())
    }
}

/**
 * Animated Compose [Shape] smoothly morphing between two [RoundedPolygon]s using [Morph].
 */
class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
    private val rotationDegrees: Float = 0f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val matrix = Matrix().apply {
            if (rotationDegrees != 0f) {
                postRotate(rotationDegrees)
            }
            postScale(size.width / 2f, size.height / 2f)
            postTranslate(size.width / 2f, size.height / 2f)
        }
        val androidPath = morph.toPath(progress.coerceIn(0f, 1f))
        androidPath.transform(matrix)
        return Outline.Generic(androidPath.asComposePath())
    }
}

/**
 * Material 3 Expressive organic shapes built with AndroidX Graphics Shapes 1.1.0.
 */
object ExpressiveShapes {
    val SquirclePolygon: RoundedPolygon = RoundedPolygon(
        numVertices = 4,
        rounding = CornerRounding(radius = 0.34f, smoothing = 0.72f),
    )

    val CloverPolygon: RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 4,
        innerRadius = 0.78f,
        rounding = CornerRounding(radius = 0.42f, smoothing = 0.6f),
    )

    val SoftBurstPolygon: RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 8,
        innerRadius = 0.86f,
        rounding = CornerRounding(radius = 0.28f, smoothing = 0.5f),
    )

    val HexagonPolygon: RoundedPolygon = RoundedPolygon(
        numVertices = 6,
        rounding = CornerRounding(radius = 0.24f, smoothing = 0.6f),
    )

    /** Smooth rounded squircle for icon badges, avatar tiles, and the app brand mark. */
    val Squircle: Shape = RoundedPolygonShape(SquirclePolygon, rotationDegrees = 45f)

    /** Expressive 4-lobe clover badge for highlighted statuses and charging badges. */
    val Clover: Shape = RoundedPolygonShape(CloverPolygon, rotationDegrees = 45f)

    /** Subtle 8-point soft burst for live telemetry or featured highlights. */
    val SoftBurst: Shape = RoundedPolygonShape(SoftBurstPolygon)

    /** Rounded hexagon for hardware/drive-mode pills and diagnostic badges. */
    val RoundedHexagon: Shape = RoundedPolygonShape(HexagonPolygon, rotationDegrees = 30f)

    /** Morph between Squircle and Clover for interactive state transitions (e.g. idle -> charging). */
    val SquircleToCloverMorph: Morph = Morph(SquirclePolygon, CloverPolygon)
}

/**
 * Ambient [HazeState] provided by the top-level shell so floating chrome (TopAppBar,
 * NavigationBar, UnsavedChangesBar) applies selective GPU-accelerated frosted blur.
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Applies selective Haze 2.2.0 GPU frosted glass blur over [hazeState] with a Material 3
 * surface tint and clean fallback when blur is unavailable or no [HazeState] is active.
 */
@Composable
fun Modifier.riviamigoHazeBar(
    hazeState: HazeState? = LocalHazeState.current,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    blurRadius: Dp = 22.dp,
    tintAlpha: Float = 0.74f,
): Modifier {
    if (hazeState == null) {
        return this.background(containerColor.copy(alpha = 0.94f))
    }
    val style = remember(containerColor, blurRadius, tintAlpha) {
        HazeBlurStyle {
            blurRadius(blurRadius)
            noiseFactor(0.06f)
            backgroundColor(containerColor)
            colorEffects(listOf(HazeColorEffect.tint(containerColor.copy(alpha = tintAlpha))))
            fallbackColorEffect(HazeColorEffect.tint(containerColor.copy(alpha = 0.94f)))
        }
    }
    return this.hazeBlur(
        input = HazeInput.Sources(state = hazeState),
        style = style,
    )
}
