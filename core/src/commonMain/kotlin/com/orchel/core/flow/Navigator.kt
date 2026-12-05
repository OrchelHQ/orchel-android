package com.orchel.core.flow

import com.orchel.core.profile.Finding
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.FlowRoute
import com.orchel.core.protocol.NavigationHandle

/**
 * Where a `navigate` goes (state-scopes-and-flow; FR-T-03, FR-T-05): only along an edge the
 * active flow declares, from the route on top to a route it names. No model is on this path, and
 * the request it yields carries a load id and a position, never a record field. A route whose
 * flow entry declares no handle is pushed without one.
 */
object Navigator {
    sealed interface Step {
        /** Push [route]; compose it with [handle] into the list of the load it came from, or without one. */
        data class Push(val route: String, val target: FlowRoute, val handle: NavigationHandle?) : Step

        /**
         * Along a switch edge (tab-routes): pop to the stack's first entry (the flow's root, or the
         * route an action's `after.replace` opened), entry by entry as back does, and push [route]
         * unless it is that entry's route. The target takes no handle.
         */
        data class Switch(val route: String, val target: FlowRoute) : Step

        /** Nothing happens and no request is made; the finding is reported. */
        data class Refused(val finding: Finding) : Step
    }

    /**
     * The step for a navigate to [route] from [from]. With a [position], tapped on that item of
     * the committed load [loadId] holding [records] records; without one, a handle-less navigate.
     * Without an active flow, or for a route or edge the flow lacks, the step is refused with
     * `FLOW_TARGET_UNKNOWN`; a position the route does not take, or none where it takes one, with
     * `FLOW_HANDLE`. Along a switch edge (tab-routes) the step is [Step.Switch], and a position is
     * refused with `FLOW_HANDLE`.
     */
    fun navigate(flow: FlowDocument?, from: String, route: String, loadId: String?, position: Int?, records: Int): Step {
        val unknown = Step.Refused(Finding.FLOW_TARGET_UNKNOWN)
        if (flow == null) return unknown
        val target = flow.routes[route] ?: return unknown
        val edge = flow.actions.navigate.edges.firstOrNull { it.from == from && it.to == route } ?: return unknown
        val handle = target.handle
        // A switch edge's target takes no handle (SWITCH_HANDLE), so a position is never right for it.
        if (edge.switches) return if (handle == null && position == null) Step.Switch(route, target) else Step.Refused(Finding.FLOW_HANDLE)
        if ((handle == null) != (position == null)) return Step.Refused(Finding.FLOW_HANDLE)
        if (handle == null) return Step.Push(route, target, null)
        // The handle names the list of the route the person tapped in; a position outside the
        // committed records cannot have come from a tap.
        if (handle.route != from || loadId == null || position!! !in 0 until records) return unknown
        return Step.Push(route, target, NavigationHandle(loadId, position))
    }
}
