package io.github.quietswim.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FormatTest {
    @Test
    fun durations() {
        assertEquals("0:05", Format.duration(5_900))
        assertEquals("59:59", Format.duration(3_599_000))
        assertEquals("1:02:03", Format.duration(3_723_000))
        assertEquals("7 min", Format.durationMinutes(7 * 60_000 + 59_000))
        assertEquals("1h 05m", Format.durationMinutes(65 * 60_000))
    }

    @Test
    fun pace() {
        assertEquals("2:00", Format.pacePer100(60_000, 50.0, DistanceUnit.Meters))
        assertEquals("1:30", Format.pacePer100(90_000, 91.44, DistanceUnit.Yards))
        assertNull(Format.pacePer100(60_000, 0.0, DistanceUnit.Meters))
    }

    @Test
    fun `pool labels`() {
        assertEquals("25 yd", PoolLength.Default.label)
        assertEquals("25 m", PoolLength(25.0, DistanceUnit.Meters).label)
        assertEquals("33.3 m", PoolLength(33.3, DistanceUnit.Meters).label)
    }
}
