package io.github.quietswim

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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

/** The point of the app: a wet screen does nothing, and the Back button does everything. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w225dp-h225dp-small-notlong-round-watch-xhdpi")
class SwimControlsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val activity get() = compose.activity
    private val app get() = activity.application as QuietSwimApp
    private val now get() = System.currentTimeMillis()
    private val swimming get() = SwimState(SwimConfig(SwimMode.Pool), now)
    private val paused get() = swimming.reduce(SwimEvent.Pause(now))

    @Before
    fun settle() {
        // Back presses soon after launch would otherwise fall inside the debounce window.
        shadowOf(activity.mainLooper).idleFor(Duration.ofSeconds(5))
    }

    private fun show(swim: SwimState?) {
        compose.runOnUiThread { app.session.swim.value = swim }
        compose.waitForIdle()
    }

    private fun touch(action: Int, x: Float, y: Float): Boolean {
        val time = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(time, time, action, x, y, 0)
        return compose.runOnUiThread { activity.dispatchTouchEvent(event) }.also { event.recycle() }
    }

    private fun pressBack() = compose.runOnUiThread {
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }

    private fun nextCommand() = shadowOf(app).nextStartedService?.action

    @Test
    fun `touching everywhere while swimming does nothing`() {
        show(swimming)
        for (x in 0..450 step 30) for (y in 0..450 step 30) {
            assertTrue(touch(MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat()))
            assertTrue(touch(MotionEvent.ACTION_UP, x.toFloat(), y.toFloat()))
        }
        assertNull(nextCommand())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `back pauses a swim and resumes a paused one`() {
        show(swimming)
        pressBack()
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())

        show(paused)
        shadowOf(activity.mainLooper).idleFor(Duration.ofSeconds(1))
        pressBack()
        assertEquals(SwimService.ACTION_RESUME, nextCommand())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `a double press only pauses`() {
        show(swimming)
        pressBack()
        assertEquals(SwimService.ACTION_PAUSE, nextCommand())
        show(paused)
        pressBack()
        assertNull(nextCommand())
    }

    @Test
    fun `touch works again once paused, and ending takes two taps`() {
        show(paused)
        compose.onNodeWithText("Finish").performClick()
        assertNull(nextCommand())
        compose.onNodeWithText("End").performClick()
        assertEquals(SwimService.ACTION_END, nextCommand())
    }

    @Test
    fun `screen stays on only while swimming`() {
        fun keptOn() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        assertFalse(keptOn())
        show(swimming)
        assertTrue(keptOn())
        show(paused)
        assertFalse(keptOn())
    }
}
