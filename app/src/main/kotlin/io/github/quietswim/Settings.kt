package io.github.quietswim

import android.content.Context
import androidx.core.content.edit
import io.github.quietswim.core.PoolLength
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _pool = MutableStateFlow(
        PoolLength.Presets.find { it.label == prefs.getString(POOL, null) } ?: PoolLength.Default,
    )
    val pool: StateFlow<PoolLength> = _pool

    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean(SCREEN, true))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn

    fun setPool(pool: PoolLength) {
        prefs.edit { putString(POOL, pool.label) }
        _pool.value = pool
    }

    fun setKeepScreenOn(on: Boolean) {
        prefs.edit { putBoolean(SCREEN, on) }
        _keepScreenOn.value = on
    }

    private companion object {
        const val POOL = "pool"
        const val SCREEN = "keep_screen_on"
    }
}
