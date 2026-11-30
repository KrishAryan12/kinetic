package dev.kinetic.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Motion
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import androidx.navigation.navArgument
import dev.kinetic.feature.explore.ExploreNav
import dev.kinetic.feature.explore.ExploreRoute
import dev.kinetic.feature.explore.RelationRoute
import dev.kinetic.feature.log.ActivityRoute
import dev.kinetic.feature.log.EditorRoute
import dev.kinetic.feature.log.LogNav
import dev.kinetic.feature.log.LogRoute
import dev.kinetic.feature.system.DataHealthRoute
import dev.kinetic.feature.today.Ambient
import dev.kinetic.feature.today.MetricRoute
import dev.kinetic.feature.today.RecoveryRoute
import dev.kinetic.feature.today.SleepRoute
import dev.kinetic.feature.today.TimelineRoute
import dev.kinetic.feature.today.TodayNav
import dev.kinetic.feature.today.TodayRoute

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Today", KIcons.Today), TIMELINE("timeline", "Timeline", KIcons.Timeline), EXPLORE("explore", "Explore", KIcons.Explore),
    LOG("log", "Log", KIcons.Log), SYSTEM("system", "Data", KIcons.System),
}

@Composable
fun AppShell(pendingRoute: kotlinx.coroutines.flow.MutableStateFlow<String?> = kotlinx.coroutines.flow.MutableStateFlow(null)) {
    val nav = rememberNavController()
    val requested by pendingRoute.collectAsState()
    androidx.compose.runtime.LaunchedEffect(requested) {
        requested?.let { r -> runCatching { nav.navigate(r) }; pendingRoute.value = null }
    }
    val entry by nav.currentBackStackEntryAsState()
    val c = Kinetic.colors
    val ctx = LocalContext.current
    val reduced = Kinetic.reducedMotion
    fun tab(route: String) = nav.navigate(route) { launchSingleTop = true; restoreState = true; popUpTo(Tab.TODAY.route) { saveState = true } }
    val todayNav = TodayNav(
        metric = { nav.navigate("metric/$it") }, sleep = { nav.navigate("sleep") }, recovery = { nav.navigate("recovery") },
        timeline = { tab(Tab.TIMELINE.route) }, log = { tab(Tab.LOG.route) }, system = { tab(Tab.SYSTEM.route) },
        sync = { SyncScheduler.syncNow(ctx, "manual") },
        calendar = { nav.navigate("calendar") },
        meal = { nav.navigate("food") },
        activity = { nav.navigate("editor?kind=ACTIVITY&type=none") },
        live = { nav.navigate("live") },
        guide = { nav.navigate("guide") },
    )
    val openActivity: (String) -> Unit = { key -> nav.navigate("activity/" + android.net.Uri.encode(key)) }
    val logNav = LogNav(
        newActivity = { t -> nav.navigate("editor?kind=ACTIVITY&type=${t ?: "none"}") },
        newMeal = { nav.navigate("food") },
        editLog = { id -> nav.navigate("editor?id=$id&kind=" + "ANY") },
        openActivity = openActivity,
        live = { nav.navigate("live") },
    )
    val exploreNav = ExploreNav(relation = { x, y, lag -> nav.navigate("relation/${android.net.Uri.encode(x)}/${android.net.Uri.encode(y)}/$lag") })
    val route = entry?.destination?.route
    val onTab = Tab.entries.any { it.route == route }

    // Calm transitions: fade with a slight settle; detail screens rise a few dp. Off when animations are off.
    val enter: EnterTransition = if (reduced) EnterTransition.None else fadeIn(tween(Motion.BASE, easing = Motion.Emphasized)) + scaleIn(tween(Motion.BASE, easing = Motion.Emphasized), initialScale = 0.985f)
    val exit: ExitTransition = if (reduced) ExitTransition.None else fadeOut(tween(Motion.FAST))
    val riseIn: EnterTransition = if (reduced) EnterTransition.None else fadeIn(tween(Motion.BASE)) + slideInVertically(tween(Motion.BASE + 80, easing = Motion.Emphasized)) { it / 14 }
    val sinkOut: ExitTransition = if (reduced) ExitTransition.None else fadeOut(tween(Motion.FAST)) + slideOutVertically(tween(Motion.BASE)) { it / 14 }

    Box(Modifier.fillMaxSize().background(c.base)) {
        NavHost(
            nav, startDestination = Tab.TODAY.route, modifier = Modifier.fillMaxSize().statusBarsPadding(),
            enterTransition = { enter }, exitTransition = { exit }, popEnterTransition = { enter }, popExitTransition = { exit },
        ) {
            composable(Tab.TODAY.route) { TodayRoute(todayNav) }
            composable(Tab.TIMELINE.route) { TimelineRoute(onSleep = { nav.navigate("sleep") }, onActivity = openActivity) }
            composable(Tab.SYSTEM.route) { DataHealthRoute(onData = { nav.navigate("data") }, onGuide = { nav.navigate("guide") }) }
            composable("guide", enterTransition = { riseIn }, popExitTransition = { sinkOut }) {
                GuideScreen(GuideNav(tab = { r -> nav.popBackStack(); tab(r) }, go = { r -> nav.navigate(r) }, back = { nav.popBackStack() }))
            }
            composable("live", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { dev.kinetic.feature.log.LiveRoute(onBack = { nav.popBackStack() }) }
            composable("data", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { dev.kinetic.feature.system.DataRoute(onBack = { nav.popBackStack() }) }
            composable(Tab.EXPLORE.route) { ExploreRoute(exploreNav) }
            composable("food", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { dev.kinetic.feature.log.FoodRoute(onBack = { nav.popBackStack() }, onDone = { nav.popBackStack() }) }
            composable("calendar", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { dev.kinetic.feature.today.CalendarRoute(onBack = { nav.popBackStack() }) }
            composable("relation/{x}/{y}/{lag}", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { RelationRoute(onBack = { nav.popBackStack() }) }
            composable(Tab.LOG.route) { LogRoute(logNav) }
            composable(
                "editor?kind={kind}&id={id}&type={type}",
                arguments = listOf(
                    navArgument("kind") { defaultValue = "ACTIVITY" }, navArgument("id") { defaultValue = "new" }, navArgument("type") { defaultValue = "none" },
                ),
                enterTransition = { riseIn }, popExitTransition = { sinkOut },
            ) { EditorRoute(onDone = { nav.popBackStack() }) }
            composable("activity/{key}", enterTransition = { riseIn }, popExitTransition = { sinkOut }) {
                ActivityRoute(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate("editor?kind=ACTIVITY&id=$id") })
            }
            composable("metric/{key}", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { MetricRoute(onBack = { nav.popBackStack() }) }
            composable("sleep", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { SleepRoute(onBack = { nav.popBackStack() }) }
            composable("recovery", enterTransition = { riseIn }, popExitTransition = { sinkOut }) { RecoveryRoute(onBack = { nav.popBackStack() }) }
        }

        // Floating pill navigation (hidden on detail screens, which have a back button).
        AnimatedVisibility(
            visible = onTab, modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (reduced) EnterTransition.None else fadeIn() + slideInVertically { it },
            exit = if (reduced) ExitTransition.None else fadeOut() + slideOutVertically { it },
        ) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, c.base.copy(alpha = 0.85f), c.base)))) {
            Row(
                Modifier.align(Alignment.Center).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = Space.l, vertical = Space.m)
                    .shadow(30.dp, Radius.pill, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(Radius.pill).background(c.surfaceRaised.copy(alpha = 0.97f)).border(1.dp, c.lineStrong, Radius.pill)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Tab.entries.forEach { t ->
                    val selected = entry?.destination?.hierarchy?.any { it.route == t.route } == true
                    val bg by animateColorAsState(if (selected) c.accent.copy(alpha = 0.10f) else Color.Transparent, tween(Motion.BASE), label = "tabBg")
                    val ink by animateColorAsState(if (selected) c.accent else c.textFaint, tween(Motion.BASE), label = "tabInk")
                    Column(
                        Modifier.clip(Radius.pill).background(bg).pressable({ tab(t.route) }, t.label, scale = 0.92f, role = Role.Tab)
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(t.icon, contentDescription = null, tint = ink, modifier = Modifier.size(21.dp))
                        Text(t.label, style = KineticType.micro.copy(fontSize = 11.sp, letterSpacing = 0.4.sp), color = ink, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            }
        }

        // First-run tour over everything; reachable again from the Guide.
        var tour by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(!Onboarding.seen(ctx)) }
        AnimatedVisibility(tour, enter = fadeIn(), exit = fadeOut(tween(Motion.BASE))) { OnboardingScreen(onDone = { tour = false }) }
    }
}

@Composable
private fun Soon(title: String, text: String) {
    val c = Kinetic.colors
    Ambient(c.textDim) {
        Column(Modifier.fillMaxSize().padding(Space.xl), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = KineticType.title, color = c.text)
            Text(text, style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.s), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
