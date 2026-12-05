package com.orchel.shell

import androidx.compose.foundation.ScrollState
import androidx.lifecycle.ViewModel
import com.orchel.core.shell.RouteController
import kotlinx.coroutines.flow.StateFlow
import com.orchel.core.shell.RouteStatus as CoreRouteStatus

/**
 * Value-free status of one surface on the stack above the root. Android's own copy of the core's
 * [CoreRouteStatus], which hosts name case by case (a type alias cannot reach nested cases).
 */
sealed interface RouteStatus {
    data object Loading : RouteStatus
    data object Ready : RouteStatus
    data class Failure(val code: String) : RouteStatus
    data class Unsupported(val code: String) : RouteStatus
}

/** A committed load of a surface, as the shell needs it: what a handle or an action names, and the definition it drew. Value-free. */
typealias CommittedLoad = com.orchel.core.shell.CommittedLoad

/**
 * One entry above the root of the back stack, as the screen draws it (generic-shell; FR-K-07): the
 * core's [RouteController] for the entry, which loads and commits its surface and is disposed with it
 * (see it for the rules), and what only the screen keeps, the surface's [scroll]. Its
 * `viewModelScope` is the controller's own scope, cancelled when the entry goes.
 */
class RouteViewModel internal constructor(internal val controller: RouteController) : ViewModel(controller.scope) {
    val status: StateFlow<RouteStatus> = controller.status.mapState { it.android() }

    /** True while the committed surface on screen is being loaded again. */
    val reloading: StateFlow<Boolean> get() = controller.reloading

    /** The surface's scroll position, kept here so it outlasts a surface pushed over this one, and a reload. */
    val scroll = ScrollState(0)

    /** The surface the entry's route composes, from the flow. */
    val surfaceId: String get() = controller.surfaceId

    /** The stack entry this surface is; its scope in the shell's engine is keyed by it. */
    val entry: String get() = controller.entry

    /** The committed load; null until one is committed. */
    val committed: CommittedLoad? get() = controller.committed

    /** The committed load's id, which a handle or an action from this surface names. */
    val loadId: String? get() = controller.loadId

    fun retry() = controller.retry()

    /** Loads the committed surface again; a reload still running gives way, as its answer may predate what asked for this one. */
    fun reload() = controller.reload()
}

private fun CoreRouteStatus.android(): RouteStatus = when (this) {
    CoreRouteStatus.Loading -> RouteStatus.Loading
    CoreRouteStatus.Ready -> RouteStatus.Ready
    is CoreRouteStatus.Failure -> RouteStatus.Failure(code)
    is CoreRouteStatus.Unsupported -> RouteStatus.Unsupported(code)
}
