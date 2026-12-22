package io.github.quietswim.core

import io.github.quietswim.core.SwimEvent.End
import io.github.quietswim.core.SwimEvent.Pause
import io.github.quietswim.core.SwimEvent.Readings
import io.github.quietswim.core.SwimEvent.Resume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SwimStateTest {
    private val start = 1_000_000L
    private val pool = SwimState(SwimConfig(SwimMode.Pool), start)
    private fun SwimState.after(vararg events: SwimEvent) = events.fold(this) { s, e -> s.reduce(e) }

    @Test
    fun `clock stops while paused`() {
        val s = pool.after(Pause(start + 10_000), Resume(start + 70_000))
        assertEquals(10_000, pool.after(Pause(start + 10_000)).activeMsAt(start + 60_000))
        assertEquals(15_000, s.activeMsAt(start + 75_000))
    }

    @Test
    fun `checkpoint from before a resume does not count the pause`() {
        val s = pool.after(
            Pause(start + 10_000),
            Resume(start + 70_000),
            Readings(checkpoint = ActiveCheckpoint(start + 9_000, 9_000)),
        )
        assertEquals(15_000, s.activeMsAt(start + 75_000))
    }

    @Test
    fun `fresh checkpoint corrects the clock`() {
        val s = pool.after(Readings(checkpoint = ActiveCheckpoint(start + 5_000, 4_000)))
        assertEquals(6_000, s.activeMsAt(start + 7_000))
    }

    @Test
    fun `lengths give distance and splits`() {
        val s = pool.after(
            Readings(lengths = listOf(LengthSample(1, start + 30_000)), distanceTotalMeters = 23.0),
            Readings(lengths = listOf(LengthSample(1, start + 62_000))),
        )
        assertEquals(2, s.lengths)
        assertEquals(50.0, s.distanceMeters)
        assertEquals(listOf(30_000L, 32_000L), s.splitsMs)
    }

    @Test
    fun `a batch of lengths is shared out without losing time`() {
        val s = pool.after(Readings(lengths = listOf(LengthSample(3, start + 100_000))))
        assertEquals(3, s.splitsMs.size)
        assertEquals(100_000, s.splitsMs.sum())
    }

    @Test
    fun `length finished just before a pause still counts when it arrives after`() {
        val s = pool.after(
            Pause(start + 31_000),
            Readings(lengths = listOf(LengthSample(1, start + 30_000))),
        )
        assertEquals(1, s.lengths)
        assertEquals(Phase.Paused, s.phase)
    }

    @Test
    fun `lengths come from distance when the watch does not count them`() {
        val s = pool.after(Readings(distanceTotalMeters = 74.9))
        assertEquals(3, s.lengths)
        assertEquals(2, pool.after(Readings(distanceTotalMeters = 73.0)).lengths)
        assertEquals(1, s.after(Readings(lengths = listOf(LengthSample(1, start + 30_000)))).lengths)
    }

    @Test
    fun `yard pool distance`() {
        val yards = SwimState(SwimConfig(SwimMode.Pool, PoolLength(25.0, DistanceUnit.Yards)), start)
        val s = yards.after(Readings(lengths = listOf(LengthSample(4, start + 90_000))))
        assertEquals("100 yd", Format.distance(s.distanceMeters, s.config.unit))
    }

    @Test
    fun `open water uses measured distance`() {
        val s = SwimState(SwimConfig(SwimMode.OpenWater), start).after(Readings(distanceTotalMeters = 412.4))
        assertEquals(412.4, s.distanceMeters)
        assertEquals("451 yd", Format.distance(s.distanceMeters, s.config.unit))
    }

    @Test
    fun `heart rate average and max ignore empty readings`() {
        val s = pool.after(Readings(heartRates = listOf(0, 120, 140)), Readings(heartRates = listOf(130)))
        assertEquals(130, s.heartRate)
        assertEquals(130, s.heartRateAverage)
        assertEquals(140, s.heartRateMax)
        assertNull(pool.heartRateAverage)
    }

    @Test
    fun `ended is final`() {
        val s = pool.after(End(start + 5_000), Resume(start + 6_000), End(start + 9_000))
        assertEquals(Phase.Ended, s.phase)
        assertEquals(5_000, s.activeMsAt(start + 60_000))
    }
}
