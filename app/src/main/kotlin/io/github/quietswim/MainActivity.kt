package io.github.quietswim

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACTIVITY_RECOGNITION
import android.Manifest.permission.BODY_SENSORS
import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import io.github.quietswim.core.InputPolicy
import io.github.quietswim.core.InputPolicy.Action
import io.github.quietswim.core.Phase
import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimMode
import io.github.quietswim.ui.QuietSwimUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as QuietSwimApp
    private val phase get() = app.session.swim.value?.phase
    private val locked get() = app.session.locked.value

    private val ambient = mutableStateOf(false)
    private val ambientTick = mutableIntStateOf(0)

    private var lastActionMs = 0L
    private var lowerButtonDown = false
    private var holdHandled = false
    private var droppingGesture = false
    private var pendingStart: SwimConfig? = null

    private val askPermissions = registerForActivityResult(RequestMultiplePermissions()) {
        // The service checks what was granted and reports anything it can't do without.
        pendingStart?.let { SwimService.start(this, it) }
        pendingStart = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(
            AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                    ambient.value = true
                }

                override fun onUpdateAmbient() {
                    ambientTick.intValue++
                }

                override fun onExitAmbient() {
                    ambient.value = false
                }
            }),
        )
        if (app.session.swim.value == null && app.history.current() != null) {
            SwimService.send(this, SwimService.ACTION_RECOVER)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(app.session.swim, app.settings.keepScreenOn) { swim, keepOn ->
                    swim?.phase?.takeIf { keepOn && it != Phase.Ended }
                }.distinctUntilChanged().collectLatest { phase ->
                    // Also while paused: on a dark screen the button's first press might only wake it.
                    keepScreenOn(phase != null)
                    if (phase == Phase.Paused) {
                        delay(PAUSED_SCREEN_ON_MS)
                        keepScreenOn(false)
                    }
                }
            }
        }
        setContent {
            QuietSwimUi(
                app = app,
                ambient = ambient.value,
                ambientTick = ambientTick.intValue,
                onStart = ::requestStart,
            )
        }
    }

    private fun keepScreenOn(on: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(flag) else window.clearFlags(flag)
    }

    private fun requestStart(config: SwimConfig) {
        val wanted = buildList {
            add(ACTIVITY_RECOGNITION)
            add(BODY_SENSORS)
            if (Build.VERSION.SDK_INT >= 33) add(POST_NOTIFICATIONS)
            if (config.mode == SwimMode.OpenWater) {
                add(ACCESS_FINE_LOCATION)
                add(ACCESS_COARSE_LOCATION)
            }
        }
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            SwimService.start(this, config)
        } else {
            pendingStart = config
            askPermissions.launch(missing.toTypedArray())
        }
    }

    // While locked, touches end here: no reaction and no message, however wet the screen is.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val enabled = InputPolicy.touchEnabled(phase, locked)
        // A gesture that began while touch was off stays dropped until the finger lifts.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) droppingGesture = !enabled
        if (droppingGesture || !enabled) return true
        return super.dispatchTouchEvent(event)
    }

    // The bezel is touch-sensitive on some watches, so its scrolling is dropped as well.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        if (InputPolicy.touchEnabled(phase, locked)) super.dispatchGenericMotionEvent(event) else true

    @SuppressLint("RestrictedApi") // A framework method; lint mistakes it for an androidx one.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isLower = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_STEM_1
        if (!isLower) return super.dispatchKeyEvent(event)

        // A press that began as ours stays ours, even if holding it just unlocked the watch.
        if (!lowerButtonDown && !InputPolicy.ownsLowerButton(phase, locked)) {
            return super.dispatchKeyEvent(event)
        }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                lowerButtonDown = true
                holdHandled = false
                window.decorView.postDelayed(onHeld, InputPolicy.HOLD_MS)
            }
            KeyEvent.ACTION_UP -> {
                val pressed = lowerButtonDown && !holdHandled && !event.isCanceled
                releaseLowerButton()
                if (pressed) {
                    perform(InputPolicy.onPress(phase, SystemClock.elapsedRealtime() - lastActionMs))
                }
            }
        }
        return true
    }

    private val onHeld = Runnable {
        holdHandled = true
        perform(InputPolicy.onHold(phase, locked))
    }

    private fun releaseLowerButton() {
        lowerButtonDown = false
        window.decorView.removeCallbacks(onHeld)
    }

    private fun perform(action: Action) {
        when (action) {
            Action.None -> return
            Action.Pause -> SwimService.send(this, SwimService.ACTION_PAUSE)
            Action.Resume -> SwimService.send(this, SwimService.ACTION_RESUME)
            Action.Finish -> SwimService.send(this, SwimService.ACTION_END)
            Action.Unlock -> {
                app.session.locked.value = false
                window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
        lastActionMs = SystemClock.elapsedRealtime()
    }

    /** Pressing the top button goes to the watch face, which arrives here. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        unlockIfStopped()
    }

    /** Holding the top button opens the assistant or power menu, which takes focus from the app. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) return
        releaseLowerButton()
        // The screen dimming or turning off also takes focus, but nobody asked to unlock then.
        if (getSystemService(PowerManager::class.java).isInteractive && !ambient.value) unlockIfStopped()
    }

    private fun unlockIfStopped() {
        if (InputPolicy.unlocksOnLeaving(phase)) app.session.locked.value = false
    }

    private companion object {
        /** A swim left paused should not hold the screen on until the battery is empty. */
        const val PAUSED_SCREEN_ON_MS = 10 * 60_000L
    }
}
