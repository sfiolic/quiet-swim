package io.github.quietswim

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimEvent
import io.github.quietswim.core.SwimMode
import io.github.quietswim.core.SwimState
import io.github.quietswim.core.reduce
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The point of the app: a wet screen does nothing, and the lower button does everything. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w225dp-h225dp-small-notlong-round-watch-xhdpi")
class SwimControlsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val activity get() = compose.activity
    private val app get() = activity.application as QuietSwimApp
    private val now get() = System.currentTimeMillis()
    private val swimming by lazy { SwimState(SwimConfig(SwimMode.Pool), now) }
    private val paused by lazy { swimming.reduce(SwimEvent.Pause(now)) }
    private val ended by lazy { swimming.reduce(SwimEvent.End(now)) }

    @Before
    fun settle() {
        // Presses soon after launch would otherwise fall inside the debounce window.
        shadowOf(activity.mainLooper).idleFor(Duration.ofSeconds(5))
    }

    private fun show(swim: SwimState?, locked: Boolean = true) {
        compose.runOnUiThread {
            app.session.locked.value = locked
            app.session.swim.value = swim
        }
        compose.waitForIdle()
    }

    private fun touch(action: Int, x: Float, y: Float): Boolean {
        val time = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(time, time, action, x, y, 0)
        return compose.runOnUiThread { activity.dispatchTouchEvent(event) }.also { event.recycle() }
    }

    private fun touchEverywhere() {
        for (x in 0..450 step 30) for (y in 0..450 step 30) {
            assertTrue(touch(MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat()))
            assertTrue(touch(MotionEvent.ACTION_UP, x.toFloat(), y.toFloat()))
        }
    }

    private fun advance(ms: Long) = shadowOf(activity.mainLooper).idleFor(Duration.ofMillis(ms))

    private fun lowerButton(heldMs: Long) {
        compose.runOnUiThread { activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)) }
        advance(heldMs)
        compose.runOnUiThread { activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)) }
        compose.waitForIdle()
    }

    private fun press() = lowerButton(heldMs = 100)
    private fun hold() = lowerButton(heldMs = 1_600)

    private fun nextCommand() = shadowOf(app).nextStartedService?.action

    @Test
    fun `touching everywhere while locked does nothing`() {
        for (swim in listOf(swimming, paused, ended)) {
            show(swim)
            touchEverywhere()
            assertNull(nextCommand())
            assertEquals(swim, app.session.swim.value)
        }
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `press pauses a swim and resumes a paused one`() {
        show(swimming)
        press()
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())

        show(paused)
        advance(1_000)
        press()
        assertEquals(SwimService.ACTION_RESUME, nextCommand())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `a double press only pauses`() {
        show(swimming)
        press()
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())
        show(paused)
        press()
        assertNull(nextCommand())
    }

    @Test
    fun `hold finishes, once, without pausing or resuming first`() {
        for (swim in listOf(swimming, paused)) {
            show(swim)
            hold()
            assertEquals(SwimService.ACTION_END, nextCommand())
            assertNull(nextCommand())
        }
    }

    @Test
    fun `holding for under a second is still a press`() {
        show(swimming)
        lowerButton(heldMs = 900)
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())
    }

    @Test
    fun `after finishing, hold unlocks and then a press closes the summary`() {
        show(ended)
        press()
        assertTrue(app.session.locked.value)
        hold()
        assertFalse(app.session.locked.value)
        assertEquals(ended, app.session.swim.value)
        press()
        assertNull(app.session.swim.value)
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `top button unlocks a stopped swim but not one in progress`() {
        fun leave() = compose.runOnUiThread { activity.onWindowFocusChanged(false) }
        show(swimming)
        leave()
        assertTrue(app.session.locked.value)
        show(paused)
        leave()
        assertFalse(app.session.locked.value)
        show(ended)
        leave()
        assertFalse(app.session.locked.value)
    }

    @Test
    fun `an unlocked pause can be finished by touch, in two taps`() {
        show(paused, locked = false)
        compose.onNodeWithText("Finish").performClick()
        assertNull(nextCommand())
        compose.onNodeWithText("End").performClick()
        assertEquals(SwimService.ACTION_END, nextCommand())
    }

    @Test
    fun `screen stays on until the swim ends, or ten minutes into a pause`() {
        app.settings.setScreenMode(ScreenMode.AlwaysOn)
        fun keptOn() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        assertFalse(keptOn())
        show(swimming)
        assertTrue(keptOn())
        show(paused)
        assertTrue(keptOn())
        advance(11 * 60_000)
        assertFalse(keptOn())
        show(swimming)
        assertTrue(keptOn())
        show(ended)
        assertFalse(keptOn())
    }

    private fun isDark() = activity.window.attributes.screenBrightness in 0f..0.05f

    private fun assertShowing(text: String, showing: Boolean) =
        assertEquals(if (showing) 1 else 0, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size)

    @Test
    fun `screen goes black after ten seconds, and the first press only shows it`() {
        show(swimming)
        assertShowing("bpm", true)
        advance(11_000)
        assertTrue(isDark())
        assertShowing("bpm", false)

        touchEverywhere()
        assertTrue(isDark())

        press()
        assertFalse(isDark())
        assertShowing("bpm", true)
        assertNull(nextCommand())

        press()
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())
    }

    @Test
    fun `hold finishes from a black screen too`() {
        show(swimming)
        advance(11_000)
        hold()
        assertEquals(SwimService.ACTION_END, nextCommand())
        show(ended)
        assertFalse(isDark())
    }

    @Test
    fun `a pause stays readable for two minutes`() {
        show(swimming)
        advance(11_000)
        show(paused)
        assertFalse(isDark())
        advance(110_000)
        assertFalse(isDark())
        advance(15_000)
        assertTrue(isDark())
    }

    @Test
    fun `other screen modes never go black`() {
        for (mode in listOf(ScreenMode.AlwaysOn, ScreenMode.Watch)) {
            app.settings.setScreenMode(mode)
            show(swimming)
            advance(60_000)
            assertFalse(isDark())
        }
    }
}
