package com.bitvibe.app.ui.glass

import android.os.SystemClock
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * BeatVibe's motion language, in one place:
 * - Timed moves use one asymmetric ease-in-out ([HouseEasing]): a gentle start, the speed peak early,
 *   then a long soft settle. Nothing starts at full speed or stops dead.
 * - Anything the finger drives uses critically damped springs that take over the release velocity.
 * - No bouncy overshoot on UI; touch feedback starts on press, not on release.
 */
val HouseEasing = CubicBezierEasing(0.45f, 0f, 0.1f, 1f)

object Motion {
    const val Quick = 180
    const val Standard = 380
    const val Emphasized = 480

    fun <T> tween(durationMillis: Int = Standard, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        androidx.compose.animation.core.tween(durationMillis, delayMillis, HouseEasing)

    /** Critically damped (no overshoot) spring for things that were just let go of. */
    fun <T> settle(stiffness: Float = Spring.StiffnessMediumLow): FiniteAnimationSpec<T> =
        spring(dampingRatio = 1f, stiffness = stiffness)
}

/** Light haptic ticks for real commits (play/pause, tab change, loop point set). */
enum class Haptic(internal val constant: Int) {
    Tick(HapticFeedbackConstants.CLOCK_TICK),
    Click(HapticFeedbackConstants.CONTEXT_CLICK),
}

@Composable
fun rememberHaptics(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { h: Haptic -> view.performHapticFeedback(h.constant) } }
}

/**
 * Click with physical feedback: the element sinks on finger-down (0.15 s) and eases back up (0.25 s),
 * both on the house curve. Put it first in the chain so the whole element scales.
 */
@Composable
fun Modifier.pressClick(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    pressedScale: Float = 0.94f,
    haptic: Haptic? = null,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = if (pressed) Motion.tween(150) else Motion.tween(250),
        label = "press"
    )
    val haptics = rememberHaptics()
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role
        ) {
            haptic?.let(haptics)
            onClick()
        }
}

/**
 * The playback position at display refresh rate. The player reports it ~10× a second; between
 * reports this runs it forward at [speed] so progress bars glide instead of stepping.
 * Seeks and loop jumps (big differences) are taken as they are.
 */
@Composable
fun rememberSmoothPosition(reported: StateFlow<Long>, playing: Boolean, speed: Float, durationMs: Long): State<Long> {
    // The reports are collected here rather than as composition state, so a new report doesn't
    // recompose the caller; only whoever reads the returned State updates.
    val shown = remember { mutableLongStateOf(reported.value) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only listen while the app is on screen, so the player can slow its position updates
    // down in the background.
    LaunchedEffect(reported, playing, speed, durationMs, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { reported.collectLatest { base ->
            val baseAt = SystemClock.uptimeMillis()
            // Never step backwards by a hair when a report lands slightly behind the extrapolation.
            if (!playing || abs(shown.longValue - base) > 400L || base > shown.longValue) shown.longValue = base
            if (!playing) return@collectLatest
            while (true) {
                withFrameMillis { }
                val ahead = base + ((SystemClock.uptimeMillis() - baseAt) * speed).toLong()
                // Don't run more than one report interval ahead of the player.
                val next = ahead.coerceAtMost(reported.value + 250L).coerceAtMost(durationMs.coerceAtLeast(0L))
                if (next > shown.longValue) shown.longValue = next
            }
        } }
    }
    return shown
}

/**
 * Rows of a screen rise into place one after another when the screen opens (40 ms apart, max
 * ~0.4 s of stagger). Rows that scroll into view later appear without animating.
 */
class RevealClock internal constructor() {
    internal val openedAt = SystemClock.uptimeMillis()
    internal val counter = AtomicInteger(0)
}

val LocalRevealClock = staticCompositionLocalOf<RevealClock?> { null }

@Composable
fun rememberRevealClock(): RevealClock = remember { RevealClock() }

@Composable
fun Modifier.revealOnOpen(): Modifier {
    val clock = LocalRevealClock.current ?: return this
    val progress = remember {
        val fresh = SystemClock.uptimeMillis() - clock.openedAt < 600L
        Animatable(if (fresh) 0f else 1f)
    }
    val order = remember { clock.counter.getAndIncrement() }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay((order.coerceAtMost(10) * 40L))
            progress.animateTo(1f, Motion.tween(Motion.Emphasized))
        }
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 18.dp.toPx()
    }
}

// ── Shared cover transition: mini player artwork ⇄ full player cover ──

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val CoverBounds = BoundsTransform { _: Rect, _: Rect -> tween(Motion.Emphasized, easing = HouseEasing) }

/** Marks this element as the song's cover, so it flies between the mini player and the full player. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCover(songId: Long?): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalVisibilityScope.current ?: return this
    if (songId == null) return this
    return with(shared) {
        this@sharedCover.sharedElement(
            rememberSharedContentState(key = "cover-$songId"),
            visibility,
            boundsTransform = CoverBounds
        )
    }
}
