package io.github.quietswim

import android.app.Application
import io.github.quietswim.core.SwimHistory

class QuietSwimApp : Application() {
    val history by lazy { SwimHistory(filesDir) }
    val settings by lazy { Settings(this) }
    val session = SwimSession()
}
