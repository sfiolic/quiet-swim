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
import android.os.SystemClock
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
import io.github.quietswim.core.InputPolicy.BackAction
import io.github.quietswim.core.Phase
import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimMode
import io.github.quietswim.ui.QuietSwimUi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as QuietSwimApp
    private val phase get() = app.session.swim.value?.phase

    private val ambient = mutableStateOf(false)
    private val ambientTick = mutableIntStateOf(0)

    private var lastBackMs = 0L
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
                    keepOn && swim?.phase == Phase.Active
                }.collect(::keepScreenOn)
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

    // While swimming, touches end here: no reaction and no message, however wet the screen is.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val enabled = InputPolicy.touchEnabled(phase)
        // A gesture that began while touch was off stays dropped until the finger lifts.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) droppingGesture = !enabled
        if (droppingGesture || !enabled) return true
        return super.dispatchTouchEvent(event)
    }

    // The bezel is touch-sensitive on some watches, so its scrolling is dropped as well.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        if (InputPolicy.touchEnabled(phase)) super.dispatchGenericMotionEvent(event) else true

    @SuppressLint("RestrictedApi") // A framework method; lint mistakes it for an androidx one.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isControl = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_STEM_1
        if (!isControl) return super.dispatchKeyEvent(event)

        val now = SystemClock.elapsedRealtime()
        val action = InputPolicy.onBack(phase, now - lastBackMs)
        if (action == BackAction.System) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (action) {
                BackAction.Pause -> SwimService.send(this, SwimService.ACTION_PAUSE)
                BackAction.Resume -> SwimService.send(this, SwimService.ACTION_RESUME)
                else -> Unit
            }
            if (action != BackAction.Ignore) lastBackMs = now
        }
        return true
    }
}
