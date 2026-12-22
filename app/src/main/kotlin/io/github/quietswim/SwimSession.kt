package io.github.quietswim

import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimState
import kotlinx.coroutines.flow.MutableStateFlow

/** The swim on screen, shared by the service that records it and the activity that shows it. */
class SwimSession {
    enum class ProblemKind { Permission, Unsupported, OtherApp, Failed }

    data class Problem(val kind: ProblemKind, val config: SwimConfig)

    val swim = MutableStateFlow<SwimState?>(null)
    /** Touch is off. Set when a swim starts or resumes. */
    val locked = MutableStateFlow(false)
    val starting = MutableStateFlow(false)
    val problem = MutableStateFlow<Problem?>(null)
    val endedElsewhere = MutableStateFlow(false)
}
