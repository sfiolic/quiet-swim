package io.github.quietswim

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.quietswim.core.*
import io.github.quietswim.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws each screen as it looks on a round watch. Run `./gradlew recordRoborazziDebug`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = LARGE)
open class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    protected open val size = "44mm"

    private val start = 1_750_000_000_000L
    private val end = start + 1_905_000
    private val pool = SwimState(SwimConfig(SwimMode.Pool, PoolLength.Default), start).reduce(
        SwimEvent.Readings(
            lengths = List(42) { LengthSample(1, start + (it + 1) * 45_000L) },
            strokes = 756,
            heartRates = listOf(118, 141, 156, 138),
            caloriesTotal = 312.0,
        ),
    )
    private val sea = SwimState(SwimConfig(SwimMode.OpenWater), start).reduce(
        SwimEvent.Readings(distanceTotalMeters = 1248.0, heartRates = listOf(134)),
    )
    private val finished = pool.reduce(SwimEvent.End(end))

    private fun shoot(name: String, clock: Boolean = true, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            QuietSwimTheme {
                Box(Modifier.clip(CircleShape).background(Color.Black)) { AppScaffold(timeText = { if (clock) TimeText() }) { content() } }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("screenshots/$name-$size.png")
    }

    @Test fun home() = shoot("home") { HomeScreen(PoolLength.Default, ScreenMode.OffUntilPressed, {}, {}, {}, {}, {}) }
    @Test fun pool() = shoot("pool", clock = false) { ActiveScreen(pool, false, 0) { end } }
    @Test fun longest() = shoot("longest", clock = false) {
        val far = sea.reduce(SwimEvent.Readings(distanceTotalMeters = 12_480.0, heartRates = listOf(188)))
        ActiveScreen(far, false, 0) { start + 4 * 3_600_000L }
    }
    @Test fun starting() = shoot("just-started", clock = false) {
        ActiveScreen(SwimState(SwimConfig(SwimMode.Pool, PoolLength.Default), start), false, 0) { start + 4_000 }
    }
    @Test fun dimmed() = shoot("dimmed", clock = false) { ActiveScreen(pool, true, 0) { end } }
    @Test fun openWater() = shoot("open-water", clock = false) { ActiveScreen(sea, false, 0) { end } }
    @Test fun pausedLocked() = shoot("paused-locked", clock = false) { ActiveScreen(pool.reduce(SwimEvent.Pause(end)), false, 0) { end } }
    @Test fun paused() = shoot("paused", clock = false) { PausedScreen(pool.reduce(SwimEvent.Pause(end)), {}, {}) }
    @Test fun summary() = shoot("summary") { SummaryScreen(finished, true, false, {}, {}) }
    @Test fun problem() = shoot("problem") { ProblemScreen(SwimSession.ProblemKind.OtherApp, {}, {}) }
}

@Config(qualifiers = SMALL)
class SmallScreenshotTest : ScreenshotTest() {
    override val size = "40mm"
}

private const val LARGE = "w225dp-h225dp-small-notlong-round-watch-xhdpi"
private const val SMALL = "w192dp-h192dp-small-notlong-round-watch-xhdpi"
