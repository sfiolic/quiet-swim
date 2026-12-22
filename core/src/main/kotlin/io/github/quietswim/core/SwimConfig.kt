package io.github.quietswim.core

import kotlinx.serialization.Serializable

@Serializable
enum class SwimMode { Pool, OpenWater }

@Serializable
enum class DistanceUnit(val meters: Double, val symbol: String) {
    Meters(1.0, "m"),
    Yards(0.9144, "yd"),
}

@Serializable
data class PoolLength(val value: Double, val unit: DistanceUnit) {
    val meters: Double get() = value * unit.meters

    val label: String
        get() {
            val number = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
            return "$number ${unit.symbol}"
        }

    companion object {
        val Default = PoolLength(25.0, DistanceUnit.Yards)

        val Presets = listOf(
            Default,
            PoolLength(50.0, DistanceUnit.Yards),
            PoolLength(20.0, DistanceUnit.Meters),
            PoolLength(25.0, DistanceUnit.Meters),
            PoolLength(33.3, DistanceUnit.Meters),
            PoolLength(50.0, DistanceUnit.Meters),
        )
    }
}

/**
 * [pool] is ignored for open water swims.
 *
 * Its default must stay 25 m, whatever [PoolLength.Default] is: saved swims leave the pool out when
 * it equals this default, so changing it would change the distance of swims already saved.
 */
@Serializable
data class SwimConfig(
    val mode: SwimMode,
    val pool: PoolLength = PoolLength(25.0, DistanceUnit.Meters),
) {
    val unit: DistanceUnit
        get() = if (mode == SwimMode.Pool) pool.unit else DistanceUnit.Meters
}
