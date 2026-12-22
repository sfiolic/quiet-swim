package io.github.quietswim.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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

/** Yellow on black. The greys are kept neutral, because the default ones are tinted purple. */
private val colors = ColorScheme(
    primary = Color(0xFFFFD600),
    primaryDim = Color(0xFFE0BC00),
    primaryContainer = Color(0xFF4A3E00),
    onPrimary = Color.Black,
    onPrimaryContainer = Color(0xFFFFE97A),
    secondary = Color(0xFFFFE97A),
    secondaryDim = Color(0xFFD9C250),
    secondaryContainer = Color(0xFF332B00),
    onSecondary = Color.Black,
    onSecondaryContainer = Color(0xFFFFE97A),
    tertiary = Color(0xFFFFD600),
    tertiaryDim = Color(0xFFE0BC00),
    tertiaryContainer = Color(0xFF4A3E00),
    onTertiary = Color.Black,
    onTertiaryContainer = Color(0xFFFFE97A),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF262626),
    surfaceContainerHigh = Color(0xFF363636),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFC8C8C8),
    outline = Color(0xFF8C8C8C),
    outlineVariant = Color(0xFF4A4A4A),
    background = Color.Black,
    onBackground = Color.White,
)

@Composable
fun QuietSwimTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

@Composable
fun QuietSwimUi(
    app: QuietSwimApp,
    ambient: Boolean,
    ambientTick: Int,
    dark: Boolean,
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
            swimming && dark -> Box(Modifier.fillMaxSize().background(Color.Black))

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
    val screenMode by app.settings.screenMode.collectAsStateWithLifecycle()

    SwipeDismissableNavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                pool = pool,
                screenMode = screenMode,
                onStartPool = { onStart(SwimConfig(SwimMode.Pool, pool)) },
                onStartOpenWater = { onStart(SwimConfig(SwimMode.OpenWater)) },
                onPickPool = { nav.navigate("pool") },
                onScreenMode = { app.settings.setScreenMode(screenMode.next) },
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
