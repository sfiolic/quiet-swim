package io.github.quietswim

import android.content.Context
import androidx.core.content.edit
import io.github.quietswim.core.PoolLength
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the screen does during a swim. */
enum class ScreenMode {
    /** Goes black after a few seconds, until the lower button is pressed. */
    OffUntilPressed,
    AlwaysOn,

    /** Dims or turns off by the watch's own settings. */
    Watch;

    val next: ScreenMode get() = entries[(ordinal + 1) % entries.size]
}

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _pool = MutableStateFlow(
        PoolLength.Presets.find { it.label == prefs.getString(POOL, null) } ?: PoolLength.Default,
    )
    val pool: StateFlow<PoolLength> = _pool

    private val _screenMode = MutableStateFlow(savedScreenMode())
    val screenMode: StateFlow<ScreenMode> = _screenMode

    private fun savedScreenMode(): ScreenMode {
        val saved = prefs.getString(SCREEN_MODE, null)
        return ScreenMode.entries.find { it.name == saved }
            // Before 1.6 this was a switch. Someone who turned it off wanted the watch to decide.
            ?: if (prefs.getBoolean(OLD_KEEP_SCREEN_ON, true)) ScreenMode.OffUntilPressed else ScreenMode.Watch
    }

    fun setPool(pool: PoolLength) {
        prefs.edit { putString(POOL, pool.label) }
        _pool.value = pool
    }

    fun setScreenMode(mode: ScreenMode) {
        prefs.edit { putString(SCREEN_MODE, mode.name) }
        _screenMode.value = mode
    }

    private companion object {
        const val POOL = "pool"
        const val SCREEN_MODE = "screen_mode"
        const val OLD_KEEP_SCREEN_ON = "keep_screen_on"
    }
}
