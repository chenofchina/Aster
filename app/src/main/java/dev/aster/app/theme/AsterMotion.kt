package dev.aster.app.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset

/**
 * Material 3 motion tokens used across the app.
 *
 * Spatial motion uses springs (M3 expressive); effects motion uses the standard
 * emphasized easing curves from the Material motion spec:
 * - emphasized decelerate: cubic-bezier(0.05, 0.7, 0.1, 1.0)
 * - emphasized accelerate: cubic-bezier(0.3, 0.0, 0.8, 0.15)
 * - standard: cubic-bezier(0.2, 0.0, 0.0, 1.0)
 */
object AsterMotion {
    val emphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val emphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> spatialFast(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh)

    fun <T> spatialDefault(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

    fun <T> spatialSlow(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)

    fun <T> effectsFast(): FiniteAnimationSpec<T> =
        tween(durationMillis = 120, easing = standard)

    fun <T> effectsDefault(): FiniteAnimationSpec<T> =
        tween(durationMillis = 200, easing = emphasizedDecelerate)

    fun offsetFast(): FiniteAnimationSpec<IntOffset> = spatialFast()
    fun offsetDefault(): FiniteAnimationSpec<IntOffset> = spatialDefault()
}