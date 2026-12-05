package dev.kinetic.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pull down to sync. A champagne ring fills as you pull, spins while syncing, and a short line says how it went.
 * [onRefresh] returns that line (or null to say nothing).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KineticRefresh(onRefresh: suspend () -> String?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = Kinetic.colors
    val state = rememberPullToRefreshState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) { if (message != null) { delay(2_600); message = null } }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            refreshing = true
            scope.launch {
                message = runCatching { onRefresh() }.getOrNull()
                refreshing = false
            }
        },
        state = state,
        modifier = modifier,
        indicator = {
            val f = state.distanceFraction
            // The spinner ticks only while a sync runs, not on every tab all the time.
            val spin = if (!refreshing) null else rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
            Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
                    .graphicsLayer { translationY = (if (refreshing) 1f else f.coerceAtMost(1.4f)) * 56.dp.toPx() - 40.dp.toPx(); alpha = if (refreshing) 1f else f.coerceIn(0f, 1f) }
                    .size(40.dp).shadow(8.dp, Radius.pill).clip(Radius.pill).background(c.surfaceHigh)
                    .semantics { contentDescription = if (refreshing) "Syncing" else "Pull to sync" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(22.dp)) {
                    val sw = 2.4.dp.toPx()
                    drawCircle(c.line, size.minDimension / 2 - sw / 2, style = Stroke(sw))
                    if (refreshing) drawArc(c.accent, spin?.value ?: 0f, 100f, false, style = Stroke(sw, cap = StrokeCap.Round))
                    else drawArc(c.accent, -90f, 360f * f.coerceIn(0f, 1f), false, style = Stroke(sw, cap = StrokeCap.Round))
                }
            }
        },
    ) {
        content()
        AnimatedVisibility(message != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp),
            enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
            Text(message.orEmpty(), style = KineticType.label, color = c.text,
                modifier = Modifier.shadow(10.dp, Radius.pill).clip(Radius.pill).background(c.surfaceHigh).padding(horizontal = 16.dp, vertical = 9.dp))
        }
    }
}
