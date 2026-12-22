package io.github.quietswim.core

import io.github.quietswim.core.InputPolicy.BackAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InputPolicyTest {
    @Test
    fun `touch is off only while swimming`() {
        assertFalse(InputPolicy.touchEnabled(Phase.Active))
        assertTrue(InputPolicy.touchEnabled(Phase.Paused))
        assertTrue(InputPolicy.touchEnabled(Phase.Ended))
        assertTrue(InputPolicy.touchEnabled(null))
    }

    @Test
    fun `back pauses, then resumes`() {
        assertEquals(BackAction.Pause, InputPolicy.onBack(Phase.Active, 5_000))
        assertEquals(BackAction.Resume, InputPolicy.onBack(Phase.Paused, 5_000))
    }

    @Test
    fun `a bounced press is ignored`() {
        assertEquals(BackAction.Ignore, InputPolicy.onBack(Phase.Paused, 80))
    }

    @Test
    fun `back is ordinary outside a swim`() {
        assertEquals(BackAction.System, InputPolicy.onBack(null, 80))
        assertEquals(BackAction.System, InputPolicy.onBack(Phase.Ended, 80))
    }
}
