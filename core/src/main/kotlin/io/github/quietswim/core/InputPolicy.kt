package io.github.quietswim.core

/**
 * What the watch's inputs do during a swim.
 *
 * Water on the glass looks like taps, so touch is dropped silently while swimming. The physical
 * Back button is the only control: it pauses, and pausing is what brings touch back.
 */
object InputPolicy {
    enum class BackAction { Pause, Resume, Ignore, System }

    /** One press can bounce, and pausing then instantly resuming would look like nothing happened. */
    const val DEBOUNCE_MS = 600L

    fun touchEnabled(phase: Phase?): Boolean = phase != Phase.Active

    fun onBack(phase: Phase?, msSinceLastPress: Long): BackAction = when {
        phase == null || phase == Phase.Ended -> BackAction.System
        msSinceLastPress < DEBOUNCE_MS -> BackAction.Ignore
        phase == Phase.Active -> BackAction.Pause
        else -> BackAction.Resume
    }
}
