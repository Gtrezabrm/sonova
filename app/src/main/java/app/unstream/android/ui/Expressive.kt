package app.unstream.android.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spring press feedback shared by cards, rows and buttons: the element
 * dips slightly under the finger with the expressive fast spatial spring.
 */
@Composable
fun Modifier.pressScale(
    interaction: InteractionSource,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Corner radius that morphs on press, the Material 3 Expressive button
 * shape treatment, for components that draw their own gradient container.
 */
@Composable
fun rememberPressShape(
    interaction: InteractionSource,
    rest: Dp = 24.dp,
    pressed: Dp = 16.dp,
): RoundedCornerShape {
    val isPressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (isPressed) pressed else rest,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressCorner",
    )
    return RoundedCornerShape(corner)
}

/** Indeterminate Material 3 Expressive morphing loading indicator. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphLoader(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    LoadingIndicator(modifier = modifier.size(size), color = color)
}

/** Wavy linear progress for expressive determinate and indeterminate bars. */
@Composable
fun WavyLinearProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
    )
}

@Composable
fun WavyIndeterminateProgress(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    LinearWavyProgressIndicator(
        modifier = modifier,
        color = color,
        trackColor = trackColor,
    )
}

/** Compact circular wavy spinner for small inline loading states. */
@Composable
fun WavyCircularProgress(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    CircularWavyProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

/**
 * Slow, low-alpha MaterialShapes drifting behind content. Two counter
 * rotating polygons and a breathing scale give every screen a living
 * background without touching layout or reading state per frame.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveBackdrop(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val secondary = scheme.secondary
    val tertiary = scheme.tertiary
    val dark = scheme.background.luminance() < 0.5f
    val base = if (dark) 0.09f else 0.055f
    val transition = rememberInfiniteTransition(label = "backdrop")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(48000, easing = LinearEasing)),
        label = "backdropSpin",
    )
    val spinReverse by transition.animateFloat(
        initialValue = 360f, targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(64000, easing = LinearEasing)),
        label = "backdropSpinReverse",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.92f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            tween(7200, easing = FastOutSlowInEasing), RepeatMode.Reverse,
        ),
        label = "backdropBreathe",
    )
    val cookie = MaterialShapes.Cookie12Sided.toShape()
    val flower = MaterialShapes.Flower.toShape()
    val clover = MaterialShapes.Clover4Leaf.toShape()
    Box(modifier.fillMaxSize().clipToBounds()) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 96.dp, y = (-56).dp).size(280.dp)
                .graphicsLayer {
                    rotationZ = spin
                    scaleX = breathe
                    scaleY = breathe
                    alpha = base * intensity
                }
                .background(Brush.linearGradient(listOf(primary, tertiary)), cookie),
        )
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = (-84).dp, y = 72.dp).size(260.dp)
                .graphicsLayer {
                    rotationZ = spinReverse
                    scaleX = breathe
                    scaleY = breathe
                    alpha = base * 0.8f * intensity
                }
                .background(Brush.linearGradient(listOf(tertiary, secondary)), flower),
        )
        Box(
            Modifier.align(Alignment.CenterEnd).offset(x = 92.dp).size(160.dp)
                .graphicsLayer {
                    rotationZ = -spin
                    alpha = base * 0.55f * intensity
                }
                .background(Brush.linearGradient(listOf(secondary, primary)), clover),
        )
    }
}

/**
 * Slow MaterialShapes bloom tucked into a screen header. Call inside the
 * same Box that paints the header background so it stays clipped.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BoxScope.ScreenHeaderBloom(intensity: Float = 1f) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "headerBloom")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(56000, easing = LinearEasing)),
        label = "bloomSpin",
    )
    val burst = MaterialShapes.SoftBurst.toShape()
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    Box(Modifier.matchParentSize().clipToBounds()) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 76.dp, y = (-70).dp).size(236.dp)
                .graphicsLayer { rotationZ = spin; alpha = 0.085f * intensity }
                .background(
                    Brush.linearGradient(listOf(scheme.primary, scheme.tertiary, scheme.secondary)),
                    burst,
                ),
        )
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = (-72).dp, y = 26.dp).size(150.dp)
                .graphicsLayer { rotationZ = -spin; alpha = 0.05f * intensity }
                .background(
                    Brush.linearGradient(listOf(scheme.tertiary, scheme.secondary)),
                    cookie,
                ),
        )
    }
}
