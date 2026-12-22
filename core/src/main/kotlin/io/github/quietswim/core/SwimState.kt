package io.github.quietswim.core

import kotlinx.serialization.Serializable

@Serializable
enum class Phase { Active, Paused, Ended }

/** Active (un-paused) swim time [activeMs], as it stood at wall-clock time [atMs]. */
@Serializable
data class ActiveCheckpoint(val atMs: Long, val activeMs: Long)

/** Everything known about one swim. Changed only through [reduce]. */
@Serializable
data class SwimState(
    val config: SwimConfig,
    val startedAtMs: Long,
    val phase: Phase = Phase.Active,
    val phaseSinceMs: Long = startedAtMs,
    val checkpoint: ActiveCheckpoint = ActiveCheckpoint(startedAtMs, 0),
    /** Lengths the watch counted. Show [lengths] instead. */
    val countedLengths: Int = 0,
    val reportedDistanceMeters: Double = 0.0,
    val strokes: Int = 0,
    val calories: Double = 0.0,
    val heartRate: Int? = null,
    val heartRateSum: Long = 0,
    val heartRateCount: Int = 0,
    val heartRateMax: Int? = null,
    /** Active milliseconds spent on each pool length. */
    val splitsMs: List<Long> = emptyList(),
) {
    /** Falls back to distance, since a watch can report distance without counting lengths. */
    val lengths: Int
        get() = when {
            config.mode != SwimMode.Pool -> 0
            countedLengths > 0 -> countedLengths
            // The small allowance keeps rounding from hiding a length that is already done.
            else -> (reportedDistanceMeters / config.pool.meters + 0.02).toInt()
        }

    /** In a pool, counted lengths are exact; the sensor's own distance is only a fallback. */
    val distanceMeters: Double
        get() = if (config.mode == SwimMode.Pool && countedLengths > 0) countedLengths * config.pool.meters
        else reportedDistanceMeters

    val heartRateAverage: Int?
        get() = if (heartRateCount == 0) null else (heartRateSum / heartRateCount).toInt()

    fun activeMsAt(nowMs: Long): Long =
        if (phase == Phase.Active) checkpoint.activeMs + (nowMs - checkpoint.atMs).coerceAtLeast(0)
        else checkpoint.activeMs
}

/** [count] pool lengths, the last of which finished at [atMs]. */
data class LengthSample(val count: Int, val atMs: Long)

sealed interface SwimEvent {
    data class Pause(val atMs: Long) : SwimEvent
    data class Resume(val atMs: Long) : SwimEvent
    data class End(val atMs: Long) : SwimEvent

    /** Sensor readings. Totals replace what we had; lengths, strokes and heart rates add to it. */
    data class Readings(
        val lengths: List<LengthSample> = emptyList(),
        val strokes: Int = 0,
        val heartRates: List<Int> = emptyList(),
        val distanceTotalMeters: Double? = null,
        val caloriesTotal: Double? = null,
        val checkpoint: ActiveCheckpoint? = null,
    ) : SwimEvent
}

fun SwimState.reduce(event: SwimEvent): SwimState = when (event) {
    is SwimEvent.Pause -> if (phase == Phase.Active) enter(Phase.Paused, event.atMs) else this
    is SwimEvent.Resume -> if (phase == Phase.Paused) enter(Phase.Active, event.atMs) else this
    is SwimEvent.End -> if (phase != Phase.Ended) enter(Phase.Ended, event.atMs) else this
    is SwimEvent.Readings -> withReadings(event)
}

private fun SwimState.enter(next: Phase, atMs: Long) = copy(
    phase = next,
    phaseSinceMs = atMs,
    checkpoint = ActiveCheckpoint(atMs, activeMsAt(atMs)),
)

private fun SwimState.withReadings(event: SwimEvent.Readings): SwimState {
    var next = this

    // A checkpoint taken before the last pause/resume would extrapolate across the pause.
    event.checkpoint?.let { if (it.atMs >= phaseSinceMs) next = next.copy(checkpoint = it) }

    for (sample in event.lengths) {
        if (sample.count <= 0) continue
        val alreadySplit = next.splitsMs.sum()
        val spent = (next.activeMsAt(sample.atMs) - alreadySplit).coerceAtLeast(0)
        // Readings arrive in batches while the screen is dimmed, so one sample can hold several.
        val each = spent / sample.count
        val splits = List(sample.count) { i ->
            if (i == sample.count - 1) spent - each * (sample.count - 1) else each
        }
        next = next.copy(countedLengths = next.countedLengths + sample.count, splitsMs = next.splitsMs + splits)
    }

    val rates = event.heartRates.filter { it > 0 }
    if (rates.isNotEmpty()) {
        next = next.copy(
            heartRate = rates.last(),
            heartRateSum = next.heartRateSum + rates.sum(),
            heartRateCount = next.heartRateCount + rates.size,
            heartRateMax = maxOf(next.heartRateMax ?: 0, rates.max()),
        )
    }

    return next.copy(
        strokes = next.strokes + event.strokes.coerceAtLeast(0),
        reportedDistanceMeters = event.distanceTotalMeters ?: next.reportedDistanceMeters,
        calories = event.caloriesTotal ?: next.calories,
    )
}
