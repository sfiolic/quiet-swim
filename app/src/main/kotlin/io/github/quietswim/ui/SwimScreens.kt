package io.github.quietswim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.quietswim.R
import io.github.quietswim.core.Format
import io.github.quietswim.core.Phase
import io.github.quietswim.core.SwimMode
import io.github.quietswim.core.SwimState
import kotlinx.coroutines.delay

/** Digits all take the same width, so the clock does not wobble as it counts. */
private val TextStyle.steady get() = copy(fontFeatureSettings = "tnum")

/** The swim in progress, running or paused. Everything on it is controlled with the button. */
@Composable
fun ActiveScreen(
    swim: SwimState,
    ambient: Boolean,
    ambientTick: Int,
    now: () -> Long = System::currentTimeMillis,
) {
    var nowMs by remember { mutableLongStateOf(now()) }
    LaunchedEffect(ambient, ambientTick, swim.phase) {
        nowMs = now()
        while (!ambient && swim.phase == Phase.Active) {
            delay(1_000 - nowMs % 1_000)
            nowMs = now()
        }
    }

    val activeMs = swim.activeMsAt(nowMs)
    val unit = swim.config.unit
    val distance = Format.distance(swim.distanceMeters, unit)
    val inPool = swim.config.mode == SwimMode.Pool
    val accent = if (ambient) Color.LightGray else MaterialTheme.colorScheme.primary
    val main = if (ambient) Color.LightGray else Color.White

    // The 40 mm watch has about 15% less room than the 44 mm one.
    val small = LocalConfiguration.current.screenHeightDp < 210
    val bigDigits = if (small) 52.sp else 64.sp

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(vertical = if (small) 10.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (ambient) Format.durationMinutes(activeMs) else Format.duration(activeMs),
            style = MaterialTheme.typography.displaySmall.steady,
            color = accent,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (inPool) swim.lengths.toString() else distance,
                style = TextStyle(
                    fontSize = if (inPool) bigDigits else 40.sp,
                    lineHeight = if (inPool) bigDigits else 46.sp,
                    fontWeight = if (ambient) FontWeight.Light else FontWeight.SemiBold,
                ).steady,
                color = main,
            )
            Text(
                text = stringResource(
                    when {
                        swim.phase == Phase.Paused -> R.string.paused
                        inPool -> R.string.lengths
                        else -> R.string.distance
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (swim.phase == Phase.Paused) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val pace = Format.pacePer100(activeMs, swim.distanceMeters, unit)
                ?.let { stringResource(R.string.per_100, it, unit.symbol) }
            Text(
                text = (if (inPool) distance else pace).orEmpty(),
                style = MaterialTheme.typography.titleLarge.steady,
                color = main,
            )
            Text(
                text = swim.heartRate?.let { stringResource(R.string.bpm, it) }.orEmpty(),
                style = MaterialTheme.typography.titleMedium.steady,
                color = accent,
            )
        }
    }
}

@Composable
private fun Centered(label: Int) =
    Text(stringResource(label), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

/** Shown when touch was unlocked during a pause, so the swim can also be ended without the button. */
@Composable
fun PausedScreen(swim: SwimState, onResume: () -> Unit, onEnd: () -> Unit) {
    // Two taps in different places, so that a drop of water cannot end the swim by itself.
    var confirming by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(if (confirming) R.string.confirm_finish else R.string.paused),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = Format.duration(swim.checkpoint.activeMs) + "  ·  " +
                Format.distance(swim.distanceMeters, swim.config.unit),
            style = MaterialTheme.typography.titleMedium.steady,
        )
        if (confirming) {
            FilledTonalButton(
                onClick = { confirming = false },
                label = { Centered(R.string.keep_swimming) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onEnd,
                label = { Centered(R.string.end_swim) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(0.8f),
            )
        } else {
            FilledTonalButton(
                onClick = { confirming = true },
                label = { Centered(R.string.finish) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onResume,
                label = { Centered(R.string.resume) },
                modifier = Modifier.fillMaxWidth(0.8f),
            )
        }
    }
}

@Composable
fun SummaryScreen(
    swim: SwimState,
    locked: Boolean,
    endedElsewhere: Boolean,
    onDone: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmingDelete by remember { mutableStateOf(false) }
    val unit = swim.config.unit
    val activeMs = swim.checkpoint.activeMs

    ListScreen {
        item { ListHeader { Text(Format.distance(swim.distanceMeters, unit)) } }
        if (locked) item { Note(stringResource(R.string.touch_locked)) }
        if (endedElsewhere) item { Note(stringResource(R.string.ended_elsewhere)) }
        item { Stat(stringResource(R.string.time), Format.duration(activeMs)) }
        if (swim.config.mode == SwimMode.Pool) item { Stat(stringResource(R.string.total_lengths), swim.lengths.toString()) }
        Format.pacePer100(activeMs, swim.distanceMeters, unit)?.let { pace ->
            item { Stat(stringResource(R.string.average_pace, unit.symbol), pace) }
        }
        swim.splitsMs.minOrNull()?.let { item { Stat(stringResource(R.string.fastest_length), Format.duration(it)) } }
        swim.heartRateAverage?.let { item { Stat(stringResource(R.string.average_bpm), it.toString()) } }
        swim.heartRateMax?.let { item { Stat(stringResource(R.string.highest_bpm), it.toString()) } }
        if (swim.strokes > 0) item { Stat(stringResource(R.string.strokes), swim.strokes.toString()) }
        if (swim.calories >= 1) item { Stat(stringResource(R.string.calories), swim.calories.toInt().toString()) }
        item {
            Button(
                onClick = onDone,
                label = { Text(stringResource(R.string.done)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            FilledTonalButton(
                onClick = { if (confirmingDelete) onDelete() else confirmingDelete = true },
                label = {
                    Text(stringResource(if (confirmingDelete) R.string.delete_confirm else R.string.delete))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String) = Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(value, style = MaterialTheme.typography.titleMedium.steady)
}
