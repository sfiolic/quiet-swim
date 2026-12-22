package io.github.quietswim.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.quietswim.R
import io.github.quietswim.ScreenMode
import io.github.quietswim.SwimSession.ProblemKind
import io.github.quietswim.core.Format
import io.github.quietswim.core.PoolLength
import io.github.quietswim.core.SwimState
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ListScreen(content: TransformingLazyColumnScope.() -> Unit) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(
            state = state,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
            content = content,
        )
    }
}

@Composable
internal fun Note(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
)

@Composable
fun HomeScreen(
    pool: PoolLength,
    screenMode: ScreenMode,
    onStartPool: () -> Unit,
    onStartOpenWater: () -> Unit,
    onPickPool: () -> Unit,
    onScreenMode: () -> Unit,
    onHistory: () -> Unit,
) = ListScreen {
    item { ListHeader { Text(stringResource(R.string.app_name)) } }
    item {
        Button(
            onClick = onStartPool,
            label = { Text(stringResource(R.string.start_pool)) },
            secondaryLabel = { Text(pool.label) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item {
        FilledTonalButton(
            onClick = onStartOpenWater,
            label = { Text(stringResource(R.string.start_open_water)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    // Said here, on dry land, so that nothing has to be said during the swim.
    item { Note(stringResource(R.string.controls_hint)) }
    if (screenMode == ScreenMode.OffUntilPressed) item { Note(stringResource(R.string.dark_hint)) }
    item {
        FilledTonalButton(
            onClick = onPickPool,
            label = { Text(stringResource(R.string.pool_length)) },
            secondaryLabel = { Text(pool.label) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item {
        FilledTonalButton(
            onClick = onScreenMode,
            label = { Text(stringResource(R.string.screen_mode)) },
            secondaryLabel = {
                Text(
                    stringResource(
                        when (screenMode) {
                            ScreenMode.OffUntilPressed -> R.string.screen_off_until_pressed
                            ScreenMode.AlwaysOn -> R.string.screen_always_on
                            ScreenMode.Watch -> R.string.screen_watch
                        },
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item {
        FilledTonalButton(
            onClick = onHistory,
            label = { Text(stringResource(R.string.history)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun PoolLengthScreen(selected: PoolLength, onPick: (PoolLength) -> Unit) = ListScreen {
    item { ListHeader { Text(stringResource(R.string.pool_length)) } }
    items(PoolLength.Presets) { pool ->
        if (pool == selected) {
            Button(onClick = { onPick(pool) }, label = { Text(pool.label) }, modifier = Modifier.fillMaxWidth())
        } else {
            FilledTonalButton(onClick = { onPick(pool) }, label = { Text(pool.label) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun HistoryScreen(swims: List<SwimState>, onOpen: (SwimState) -> Unit) = ListScreen {
    item { ListHeader { Text(stringResource(R.string.history)) } }
    if (swims.isEmpty()) item { Note(stringResource(R.string.history_empty)) }
    items(swims) { swim ->
        FilledTonalButton(
            onClick = { onOpen(swim) },
            label = { Text(Format.distance(swim.distanceMeters, swim.config.unit)) },
            secondaryLabel = {
                val day = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(swim.startedAtMs))
                Text("$day · ${Format.duration(swim.checkpoint.activeMs)}")
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun StartingScreen() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text(stringResource(R.string.starting), style = MaterialTheme.typography.titleLarge)
}

@Composable
fun ProblemScreen(kind: ProblemKind, onStartAnyway: () -> Unit, onDismiss: () -> Unit) = ListScreen {
    item {
        Note(
            stringResource(
                when (kind) {
                    ProblemKind.Permission -> R.string.problem_permission
                    ProblemKind.Unsupported -> R.string.problem_unsupported
                    ProblemKind.OtherApp -> R.string.problem_other_app
                    ProblemKind.Failed -> R.string.problem_failed
                },
            ),
        )
    }
    if (kind == ProblemKind.OtherApp) {
        item {
            Button(
                onClick = onStartAnyway,
                label = { Text(stringResource(R.string.start_anyway)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    item {
        FilledTonalButton(
            onClick = onDismiss,
            label = { Text(stringResource(R.string.ok)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
