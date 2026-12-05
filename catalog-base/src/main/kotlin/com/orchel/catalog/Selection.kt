package com.orchel.catalog

import androidx.compose.runtime.compositionLocalOf

/**
 * The navigate whose surface is open beside this one (canonical-layouts): its route and the position
 * of the item it was opened from. A list item whose own action navigates to [route] with [position]
 * draws as selected, so the list pane marks the item its detail pane shows.
 */
data class NavigationSelection(val route: String, val position: Int)

/** The selection of the surface being drawn; null when nothing is open beside it. */
val LocalNavigationSelection = compositionLocalOf<NavigationSelection?> { null }

/**
 * Whether a component's bound [action] (as [boundButtonAction] gives it) is the navigate [selection]
 * names: the base profile's `flow.navigate` with that route and, resolved in the item, that position.
 */
fun NavigationSelection?.selects(action: Map<String, Any?>?): Boolean {
    val selection = this ?: return false
    val event = action?.get("event") as? Map<*, *> ?: return false
    if (event["name"] != com.orchel.core.profile.BaseProfile.NAVIGATE_EVENT) return false
    val context = event["context"] as? Map<*, *> ?: return false
    val position = (context["position"] as? Number)?.toDouble() ?: return false
    return context["route"] == selection.route && position == selection.position.toDouble()
}

/**
 * The route of the surface being drawn (blank-project-run): what lets a `NavigationBar` mark the
 * destination that is the screen shown, on every screen that carries the bar, with no state of the
 * app's own. Null where the host names none.
 */
val LocalShownRoute = compositionLocalOf<String?> { null }

/** The route a component's bound [action] navigates to: the base profile's `flow.navigate` with a literal route; null for any other action. */
fun navigatedRoute(action: Map<String, Any?>?): String? {
    val event = action?.get("event") as? Map<*, *> ?: return null
    if (event["name"] != com.orchel.core.profile.BaseProfile.NAVIGATE_EVENT) return null
    return (event["context"] as? Map<*, *>)?.get("route") as? String
}
