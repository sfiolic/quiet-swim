package io.github.quietswim.core

import io.github.quietswim.core.InputPolicy.Action
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InputPolicyTest {
    @Test
    fun `touch follows the lock during a swim and always works outside one`() {
        for (phase in Phase.entries) {
            assertFalse(InputPolicy.touchEnabled(phase, locked = true))
            assertTrue(InputPolicy.touchEnabled(phase, locked = false))
        }
        assertTrue(InputPolicy.touchEnabled(null, locked = true))
    }

    @Test
    fun `press pauses, then resumes`() {
        assertEquals(Action.Pause, InputPolicy.onPress(Phase.Active, 5_000))
        assertEquals(Action.Resume, InputPolicy.onPress(Phase.Paused, 5_000))
        assertEquals(Action.None, InputPolicy.onPress(Phase.Ended, 5_000))
    }

    @Test
    fun `press on a dark screen only shows it`() {
        assertEquals(Action.ShowScreen, InputPolicy.onPress(Phase.Active, 5_000, dark = true))
        assertEquals(Action.ShowScreen, InputPolicy.onPress(Phase.Paused, 5_000, dark = true))
    }

    @Test
    fun `a bounced press is ignored`() {
        assertEquals(Action.None, InputPolicy.onPress(Phase.Paused, 80))
    }

    @Test
    fun `hold finishes, then unlocks`() {
        assertEquals(Action.Finish, InputPolicy.onHold(Phase.Active, locked = true))
        assertEquals(Action.Finish, InputPolicy.onHold(Phase.Paused, locked = true))
        assertEquals(Action.Unlock, InputPolicy.onHold(Phase.Ended, locked = true))
        assertEquals(Action.None, InputPolicy.onHold(Phase.Ended, locked = false))
    }

    @Test
    fun `leaving the app unlocks only a stopped swim`() {
        assertFalse(InputPolicy.unlocksOnLeaving(Phase.Active))
        assertTrue(InputPolicy.unlocksOnLeaving(Phase.Paused))
        assertTrue(InputPolicy.unlocksOnLeaving(Phase.Ended))
    }

    @Test
    fun `lower button is ordinary Back once the swim is over and unlocked`() {
        assertFalse(InputPolicy.ownsLowerButton(null, locked = false))
        assertTrue(InputPolicy.ownsLowerButton(Phase.Ended, locked = true))
        assertFalse(InputPolicy.ownsLowerButton(Phase.Ended, locked = false))
    }
}
