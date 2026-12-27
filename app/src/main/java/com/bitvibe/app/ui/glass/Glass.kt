package com.bitvibe.app.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.cos
import kotlin.math.sin

/**
 * BeatVibe's "liquid glass": surfaces that really blur what is behind them (Android 12+, via Haze),
 * with a light rim along the top edge and a faint sheen, like Apple's glass materials.
 * Older Android versions get a frosted, tinted fill instead of the blur.
 */

/** The haze state of the content the app shell's glass bars float over. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** Extra bottom padding screens add to their scrolling content so it can scroll clear of the floating bars. */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

object GlassDefaults {
    /** Dark smoked tint laid over the blur: keeps white text readable over any album art. */
    val Tint = Color(0xFF14141A).copy(alpha = 0.42f)
    /** Used where blur is unavailable: more opaque so text stays readable without it. */
    val FallbackTint = Color(0xFF1B1B22).copy(alpha = 0.88f)
    val Blur = 28.dp

    val Rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.34f),
        0.45f to Color.White.copy(alpha = 0.07f),
        1f to Color.White.copy(alpha = 0.14f)
    )
    val Sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.10f),
        0.5f to Color.White.copy(alpha = 0.02f),
        1f to Color.Transparent
    )
}

/**
 * Turns this element into a glass panel of [shape]. Blurs [state]'s content when given; otherwise
 * (or below Android 12) it is a frosted tint.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    state: HazeState? = LocalHazeState.current,
    tint: Color = GlassDefaults.Tint,
    blur: Dp = GlassDefaults.Blur,
): Modifier {
    val clipped = this.clip(shape)
    // Live blur re-renders the content behind it every frame; battery saver uses the frosted tint.
    val blurState = state.takeUnless { LocalLowPower.current }
    val blurred = if (blurState != null) {
        clipped.hazeEffect(
            state = blurState,
            style = HazeStyle(
                backgroundColor = MaterialTheme.colorScheme.background,
                tint = HazeTint(tint),
                blurRadius = blur,
                noiseFactor = 0.06f,
                fallbackTint = HazeTint(GlassDefaults.FallbackTint),
            )
        )
    } else {
        clipped.background(GlassDefaults.FallbackTint)
    }
    return blurred
        .background(GlassDefaults.Sheen)
        .border(1.dp, GlassDefaults.Rim, shape)
}

/** A round glass button with an icon: the player's chevron, share and "more" buttons. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    tint: Color = Color.White,
    state: HazeState? = LocalHazeState.current,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .pressClick(enabled = enabled, pressedScale = 0.88f, onClick = onClick)
            .size(size)
            .glass(CircleShape, state),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * The colour field everything sits on: the theme background lit by soft pools of [accent]
 * (the playing song's cover colour), so the glass above has something to refract.
 * [animated] lets the light drift slowly; keep it off where battery matters more than motion.
 */
@Composable
fun AmbientBackground(
    accent: Color,
    modifier: Modifier = Modifier,
    animated: Boolean = false,
    intensity: Float = 1f,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val base = MaterialTheme.colorScheme.background
    val animatedAccent by animateColorAsState(accent, tween(900), label = "ambientAccent")
    val brand = MaterialTheme.colorScheme.primary
    val second = lerp(animatedAccent, brand, 0.55f)
    val deep = lerp(animatedAccent, Color(0xFF2A1B5E), 0.6f)

    // The drifting phase is read only while drawing, so the animation redraws the canvas without
    // recomposing anything. Battery saver keeps the light still.
    val phaseState: State<Float>? = if (animated && !LocalLowPower.current) {
        val transition = rememberInfiniteTransition(label = "ambient")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
            label = "phase"
        )
    } else null

    Box(modifier = modifier.background(base)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val phase = phaseState?.value ?: 0.6f
            val w = size.width
            val h = size.height
            val r = maxOf(w, h)
            fun pool(color: Color, alpha: Float, cx: Float, cy: Float, radius: Float) {
                val c = Offset(cx, cy)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to color.copy(alpha = alpha * intensity),
                        0.55f to color.copy(alpha = alpha * intensity * 0.35f),
                        1f to Color.Transparent,
                        center = c,
                        radius = radius
                    ),
                    radius = radius,
                    center = c
                )
            }
            pool(animatedAccent, 0.55f, w * (0.18f + 0.10f * cos(phase)), h * (0.10f + 0.05f * sin(phase)), r * 0.62f)
            pool(second, 0.32f, w * (0.92f + 0.08f * sin(phase * 1.3f)), h * (0.42f + 0.06f * cos(phase)), r * 0.52f)
            pool(deep, 0.42f, w * (0.30f + 0.12f * sin(phase * 0.7f)), h * (0.92f + 0.04f * cos(phase * 1.1f)), r * 0.60f)
        }
        content()
    }
}
