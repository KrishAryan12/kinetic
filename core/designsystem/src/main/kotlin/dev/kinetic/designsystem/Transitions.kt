package dev.kinetic.designsystem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut

/**
 * Navigation motion (v4). Two patterns only, so the app feels consistent:
 *  - **Depth** (opening a detail): the new screen grows in from just behind the glass while the one you leave
 *    drifts forward and dissolves; going back reverses it exactly, and follows the predictive-back gesture.
 *  - **Fade-through** (switching tabs): the old tab fades out quickly, the new one settles in from 97 %.
 * Durations stay under 420 ms; everything is off when the system's animations are off.
 */
object Transitions {
    private val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private val Accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    fun depthEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
        fadeIn(tween(260, delayMillis = 60, easing = Standard)) + scaleIn(tween(420, easing = Motion.Emphasized), initialScale = 0.92f)

    fun depthExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
        fadeOut(tween(180, easing = Accelerate)) + scaleOut(tween(420, easing = Motion.Emphasized), targetScale = 1.05f)

    fun depthPopEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
        fadeIn(tween(260, delayMillis = 60, easing = Standard)) + scaleIn(tween(420, easing = Motion.Emphasized), initialScale = 1.05f)

    fun depthPopExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
        fadeOut(tween(180, easing = Accelerate)) + scaleOut(tween(420, easing = Motion.Emphasized), targetScale = 0.92f)

    fun fadeThroughIn(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
        fadeIn(tween(220, delayMillis = 90, easing = Standard)) + scaleIn(tween(320, delayMillis = 90, easing = Motion.Emphasized), initialScale = 0.97f)

    fun fadeThroughOut(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else fadeOut(tween(90, easing = Accelerate))
}
