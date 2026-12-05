package com.orchel.core.flow

import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.FlowRoute
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowSize

/**
 * The flow's two canonical layouts (canonical-layouts; FR-K-29, FR-T-03): which route may sit beside
 * which, and how a window is shared between them. A pane is a route of the flow, never part of a
 * screen: the back stack holds every surface, the one beside its route included, and only how the
 * top two are drawn depends on the width. So a width change rearranges what is composed and asks
 * for nothing. No model is on this path; the flow decides.
 */
object Panes {
    /** How the route on top sits beside the route under it. */
    enum class Kind {
        /** A route marked `pane: "detail"` opened from the list its handle names, at the end edge. */
        DETAIL,

        /** The route a main route names as its `supporting`, at the end edge. */
        SUPPORTING,
    }

    /** Two surfaces side by side only from Material's expanded width (840 dp), never at medium. */
    fun paned(width: SizeClass): Boolean = width == SizeClass.EXPANDED

    /**
     * How [upper] sits beside [lower] when [upper] is directly over it on the stack: its detail, when
     * [upper] is marked a detail pane whose handle names [lower]'s list; its supporting pane, when
     * [lower] names [upper] as its `supporting`; null otherwise, and [upper] covers [lower].
     */
    fun beside(flow: FlowDocument?, lower: String, upper: String): Kind? {
        val routes = flow?.routes ?: return null
        val top = routes[upper] ?: return null
        if (top.pane == FlowRoute.PANE_DETAIL && top.handle?.route == lower) return Kind.DETAIL
        if (routes[lower]?.supporting == upper) return Kind.SUPPORTING
        return null
    }

    /** Whether [route] is the list of some detail pane: at expanded width it is drawn as a list pane, with the detail pane beside it. */
    fun hasDetail(flow: FlowDocument?, route: String): Boolean =
        flow?.routes?.values?.any { it.pane == FlowRoute.PANE_DETAIL && it.handle?.route == route } == true

    /**
     * The width classes of the two panes in a window [windowDp] wide: the start pane and the end pane.
     * For a list and its detail the list takes [listPaneDp] and the detail the rest; for a main route
     * and its supporting pane the supporting one takes [supportingPaneDp] and the main the rest. Each
     * class is the window's breakpoints applied to the pane's own width.
     */
    fun classes(kind: Kind, windowDp: Float, listPaneDp: Float, supportingPaneDp: Float): Pair<SizeClass, SizeClass> {
        val (start, end) = widths(kind, windowDp, listPaneDp, supportingPaneDp)
        return WindowSize.widthOf(start) to WindowSize.widthOf(end)
    }

    /** The widths in dp of the start and end panes; see [classes]. A pane never takes more than the window. */
    fun widths(kind: Kind, windowDp: Float, listPaneDp: Float, supportingPaneDp: Float): Pair<Float, Float> = when (kind) {
        Kind.DETAIL -> listPaneDp.coerceAtMost(windowDp).let { it to (windowDp - it) }
        Kind.SUPPORTING -> supportingPaneDp.coerceAtMost(windowDp).let { (windowDp - it) to it }
    }
}
