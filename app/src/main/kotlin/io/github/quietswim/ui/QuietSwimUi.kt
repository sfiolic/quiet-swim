package io.github.quietswim.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import io.github.quietswim.QuietSwimApp
import io.github.quietswim.SwimService
import io.github.quietswim.core.Phase
import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimMode

private val colors = ColorScheme(
    primary = Color(0xFF7FE3F2),
    primaryDim = Color(0xFF5CC4D4),
    primaryContainer = Color(0xFF06424D),
    onPrimary = Color(0xFF00363F),
    onPrimaryContainer = Color(0xFFC9F5FC),
    background = Color.Black,
)

@Composable
fun QuietSwimTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

@Composable
fun QuietSwimUi(
    app: QuietSwimApp,
    ambient: Boolean,
    ambientTick: Int,
    onStart: (SwimConfig) -> Unit,
) = QuietSwimTheme {
    val session = app.session
    val swim by session.swim.collectAsStateWithLifecycle()
    val starting by session.starting.collectAsStateWithLifecycle()
    val problem by session.problem.collectAsStateWithLifecycle()
    val locked by session.locked.collectAsStateWithLifecycle()
    val endedElsewhere by session.endedElsewhere.collectAsStateWithLifecycle()

    val current = swim
    val trouble = problem
    // The time of day would crowd the swim's own numbers.
    val swimming = current != null && current.phase != Phase.Ended
    BackHandler(enabled = current?.phase == Phase.Ended) { session.swim.value = null }
    AppScaffold(timeText = { if (!swimming) TimeText() }) {
        when {
            current?.phase == Phase.Active || (current?.phase == Phase.Paused && locked) ->
                ActiveScreen(current, ambient, ambientTick)

            current?.phase == Phase.Paused -> PausedScreen(
                swim = current,
                onResume = { SwimService.send(app, SwimService.ACTION_RESUME) },
                onEnd = { SwimService.send(app, SwimService.ACTION_END) },
            )

            current != null -> SummaryScreen(
                swim = current,
                locked = locked,
                endedElsewhere = endedElsewhere,
                onDone = { session.swim.value = null },
                onDelete = {
                    session.swim.value = null
                    app.history.delete(current.startedAtMs)
                },
            )

            starting -> StartingScreen()

            trouble != null -> ProblemScreen(
                kind = trouble.kind,
                onStartAnyway = {
                    session.problem.value = null
                    SwimService.start(app, trouble.config, replaceOther = true)
                },
                onDismiss = { session.problem.value = null },
            )

            else -> Menus(app, onStart)
        }
    }
}

@Composable
private fun Menus(app: QuietSwimApp, onStart: (SwimConfig) -> Unit) {
    val nav = rememberSwipeDismissableNavController()
    val pool by app.settings.pool.collectAsStateWithLifecycle()
    val keepScreenOn by app.settings.keepScreenOn.collectAsStateWithLifecycle()

    SwipeDismissableNavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                pool = pool,
                keepScreenOn = keepScreenOn,
                onStartPool = { onStart(SwimConfig(SwimMode.Pool, pool)) },
                onStartOpenWater = { onStart(SwimConfig(SwimMode.OpenWater)) },
                onPickPool = { nav.navigate("pool") },
                onKeepScreenOn = app.settings::setKeepScreenOn,
                onHistory = { nav.navigate("history") },
            )
        }
        composable("pool") {
            PoolLengthScreen(selected = pool) {
                app.settings.setPool(it)
                nav.popBackStack()
            }
        }
        composable("history") {
            HistoryScreen(app.history.all()) { nav.navigate("swim/${it.startedAtMs}") }
        }
        composable("swim/{id}") { entry ->
            val id = entry.arguments?.getString("id")?.toLongOrNull()
            app.history.all().find { it.startedAtMs == id }?.let { swim ->
                SummaryScreen(
                    swim = swim,
                    locked = false,
                    endedElsewhere = false,
                    onDone = { nav.popBackStack() },
                    onDelete = {
                        app.history.delete(swim.startedAtMs)
                        nav.popBackStack()
                    },
                )
            }
        }
    }
}
