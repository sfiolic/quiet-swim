package io.github.quietswim.core

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object Format {
    fun duration(ms: Long): String {
        val total = ms.coerceAtLeast(0) / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    /** For the dimmed screen, which only redraws about once a minute. */
    fun durationMinutes(ms: Long): String {
        val minutes = ms.coerceAtLeast(0) / 60_000
        return if (minutes >= 60) String.format(Locale.ROOT, "%dh %02dm", minutes / 60, minutes % 60)
        else "$minutes min"
    }

    fun distance(meters: Double, unit: DistanceUnit): String =
        "${distanceNumber(meters, unit)} ${unit.symbol}"

    fun distanceNumber(meters: Double, unit: DistanceUnit): String =
        (meters / unit.meters).roundToInt().toString()

    /** Time per 100 m or 100 yd; null until there is enough distance to be meaningful. */
    fun pacePer100(activeMs: Long, meters: Double, unit: DistanceUnit): String? {
        val inUnit = meters / unit.meters
        if (inUnit < 10 || activeMs <= 0) return null
        return duration((activeMs / inUnit * 100).roundToLong())
    }
}
