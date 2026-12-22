package io.github.quietswim.core

/**
 * What the watch's inputs do during a swim.
 *
 * Water on the glass looks like taps, so starting or resuming locks touch, and locked touch is
 * dropped silently. The lower button controls the swim. Touch can only be unlocked once the swim
 * is paused or finished.
 */
object InputPolicy {
    enum class Action { None, ShowScreen, Pause, Resume, Finish, Unlock }

    const val HOLD_MS = 1_500L

    /** One press can bounce, and pausing then instantly resuming would look like nothing happened. */
    const val DEBOUNCE_MS = 600L

    fun touchEnabled(phase: Phase?, locked: Boolean): Boolean = phase == null || !locked

    /** Whether the lower button is ours. Otherwise it is the ordinary Back button. */
    fun ownsLowerButton(phase: Phase?, locked: Boolean): Boolean = when (phase) {
        Phase.Active, Phase.Paused -> true
        Phase.Ended -> locked
        null -> false
    }

    /** On a [dark] screen the first press only shows the swim, so checking it never pauses it. */
    fun onPress(phase: Phase?, msSinceLastAction: Long, dark: Boolean = false): Action = when {
        dark -> Action.ShowScreen
        msSinceLastAction < DEBOUNCE_MS -> Action.None
        phase == Phase.Active -> Action.Pause
        phase == Phase.Paused -> Action.Resume
        else -> Action.None
    }

    fun onHold(phase: Phase?, locked: Boolean): Action = when (phase) {
        Phase.Active, Phase.Paused -> Action.Finish
        Phase.Ended -> if (locked) Action.Unlock else Action.None
        null -> Action.None
    }

    /**
     * The system keeps the top button for itself, but using it takes the app off the screen. Doing
     * that after pausing or finishing unlocks touch; in the middle of a swim it changes nothing.
     */
    fun unlocksOnLeaving(phase: Phase?): Boolean = phase == Phase.Paused || phase == Phase.Ended
}
