package dev.kinetic.designsystem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/**
 * Navigation motion (v4). Two patterns only, so the app feels consistent:
 *  - **Depth** (opening a detail): the new screen grows in from just behind the glass while the one you leave
 *    drifts forward and dissolves.
 *  - **Back** (button or predictive-back gesture): the screen you're on slides away to the right, opaque and on top,
 *    and the previous one slides in beneath from slightly left, a little dim. Nothing is translucent mid-gesture, so
 *    two screens never blend.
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

    /** [fromRight] = the back swipe started at the right edge, so the screen leaves to the left. */
    fun depthPopEnter(reduced: Boolean, fromRight: Boolean = false): EnterTransition = if (reduced) EnterTransition.None else
        slideInHorizontally(tween(360, easing = Standard)) { if (fromRight) it / 5 else -it / 5 } + fadeIn(tween(360, easing = Standard), initialAlpha = 0.6f)

    fun depthPopExit(reduced: Boolean, fromRight: Boolean = false): ExitTransition = if (reduced) ExitTransition.None else
        slideOutHorizontally(tween(360, easing = Standard)) { if (fromRight) -it else it }

    // The predictive-back gesture scrubs these by finger progress, so they're linear: the screen tracks the finger.
    fun gesturePopEnter(reduced: Boolean, fromRight: Boolean): EnterTransition = if (reduced) EnterTransition.None else
        slideInHorizontally(tween(360, easing = androidx.compose.animation.core.LinearEasing)) { if (fromRight) it / 5 else -it / 5 } +
            fadeIn(tween(360, easing = androidx.compose.animation.core.LinearEasing), initialAlpha = 0.6f)

    fun gesturePopExit(reduced: Boolean, fromRight: Boolean): ExitTransition = if (reduced) ExitTransition.None else
        slideOutHorizontally(tween(360, easing = androidx.compose.animation.core.LinearEasing)) { if (fromRight) -it else it }

    fun fadeThroughIn(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
        fadeIn(tween(220, delayMillis = 90, easing = Standard)) + scaleIn(tween(320, delayMillis = 90, easing = Motion.Emphasized), initialScale = 0.97f)

    fun fadeThroughOut(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else fadeOut(tween(90, easing = Accelerate))
}
