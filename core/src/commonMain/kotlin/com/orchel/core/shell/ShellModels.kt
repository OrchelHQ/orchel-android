package com.orchel.core.shell

import com.orchel.core.action.ActionView
import com.orchel.core.action.DeclaredAction
import com.orchel.core.flow.Panes
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowClasses
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Value-free status of the root surface; the retained root stays visible through refresh and failure. */
sealed interface ShellStatus {
    /** Nobody is signed in: there is nothing to show, or a layout whose data needs somebody. */
    data object SessionRequired : ShellStatus
    data object Loading : ShellStatus
    data object Ready : ShellStatus
    /** The root's data could not be had; what is on screen (its layout, or what was there) stays, and retry asks again. */
    data class Failure(val code: String) : ShellStatus
    data class Unsupported(val code: String) : ShellStatus
    /**
     * The root's route is off (screen-availability): a live screen the environment stopped, which an
     * action's `after.replace` made the root. No load is asked; the shell says it is not available.
     */
    data object Unavailable : ShellStatus
    /**
     * The root's screen names components this build lacks, or holds at another digest than its release
     * requires (native-components, D5): the availability state with the reason `update-required`,
     * "Update the app to use this" with the store link. No load is asked; [components] are names only.
     */
    data class UpdateRequired(val components: List<String>) : ShellStatus
}

data class ShellUiState(
    /** The opaque id of who is signed in; null for nobody. */
    val subject: String? = null,
    /** The active hot bundle, e.g. base-v1@1; null when none is installed. */
    val bundle: String? = null,
    val status: ShellStatus = ShellStatus.Loading,
    /** True when the root surface is in the renderer: whole, or its layout alone while its data is on its way or could not be had. */
    val rootVisible: Boolean = false,
    /** Surfaces on the flow's back stack; 0 before a root is committed. */
    val depth: Int = 0,
)

/** Value-free status of one surface on the stack above the root. */
sealed interface RouteStatus {
    data object Loading : RouteStatus
    data object Ready : RouteStatus
    data class Failure(val code: String) : RouteStatus
    data class Unsupported(val code: String) : RouteStatus
    /**
     * The entry's route is off (screen-availability): a live screen the environment stopped (`offWhen`). It
     * keeps its place on the stack, no load is asked, and the shell says it is not available, with back.
     */
    data object Unavailable : RouteStatus
    /**
     * The entry's screen names components this build lacks, or holds at another digest than its release
     * requires (native-components, D5): it keeps its place on the stack, no load is asked, and the shell
     * shows "Update the app to use this" with the store link, and back. [components] are names only.
     */
    data class UpdateRequired(val components: List<String>) : RouteStatus
}

/** A load of a surface, as the shell needs it: what a handle or an action names, and the definition it drew. Value-free. */
data class CommittedLoad(val loadId: String, val surfaceId: String, val components: List<JsonObject>) {
    companion object {
        fun of(envelope: CompositionEnvelope) = CommittedLoad(envelope.loadId, envelope.surfaceId, CatalogRefs.components(envelope.messages))
    }
}

/**
 * One surface on the back stack: its route, the surface the flow says it composes, and for every
 * surface but the root its own [RouteController], disposed when the entry goes.
 */
class StackEntry(
    val id: String,
    val route: String,
    val surfaceId: String,
    /** The handle the entry was opened with, kept so it can be loaded again after process death; null for a route that takes none. */
    val handle: NavigationHandle? = null,
) {
    /** The entry's controller; null for the root, whose loads the [FlowController] makes itself. */
    var view: RouteController? = null
        internal set

    /**
     * What it shows may be out of date: it loads again when next on top (refresh-after-action). Never
     * saved: a restore loads every entry anyway. Written by the controller; a platform's tests may set it.
     */
    var stale = false

    /** The platform layer's own object for this entry (Android keeps its `StackEntry` here, so it stays one object); the core never reads it. */
    var attachment: Any? = null
}

/**
 * How the surfaces on top of the stack are drawn (canonical-layouts): [main] alone at full width, or
 * [main] at the start with [beside] at the end, side by side at expanded width. For a list and its
 * detail, [main] is the list pane (`layout.listPane` wide) and [beside] the detail; for a main route and
 * its supporting route, [beside] is the supporting pane (`layout.supportingPane` wide). With [emptyPane],
 * [main] is a list on top with nothing open beside it, and [beside] is the list route's empty-pane
 * screen, or null for a blank pane in the pack's surface colour. [mainPane] and [besidePane] are the
 * width classes of the two panes, written to each surface's `/window/pane`; null for a surface drawn full width.
 */
data class PaneLayout(
    val main: StackEntry? = null,
    val beside: StackEntry? = null,
    val kind: Panes.Kind? = null,
    val emptyPane: Boolean = false,
    val mainPane: SizeClass? = null,
    val besidePane: SizeClass? = null,
) {
    /** Whether two panes are drawn. */
    val split: Boolean get() = kind != null
}

/** The item of a list its detail pane shows (canonical-layouts): the detail's [route] and the item's [position]. */
data class Selection(val route: String, val position: Int)

/**
 * Invocation [id] of the declared action [action], as raising it started it (catalog-gaps): the
 * control that raised it is busy while [waiting]. The truth is the action queue's own view, read on
 * each call, so a platform redraws the control when [FlowController.actionView] changes.
 */
class InvocationWait internal constructor(
    val id: Long,
    private val declared: DeclaredAction,
    private val view: StateFlow<ActionView>,
) {
    /** The declared action's name. */
    val action: String get() = declared.name

    /** A consequential action waits on its approval too, not only on its call. */
    val consequential: Boolean get() = declared.effect == BaseProfile.Effect.CONSEQUENTIAL

    /**
     * Whether the invocation still waits: its files on their way (app-files), queued or in flight, or for
     * a consequential action, its approval still open (being prepared, on the sheet, or confirming).
     */
    fun waiting(): Boolean {
        val now = view.value
        return now.pending.any { it.id == id } || now.sending.any { it.id == id } || (consequential && now.approval?.action == declared.name)
    }
}

/**
 * How far the files of a pressed action have got (app-files), in bytes over all of them: [total] is 0
 * until they were found on the phone, and [sent] never goes back. [id] is the [InvocationWait]'s, for
 * [FlowController.cancelSending].
 */
data class ActionSending(val id: Long, val action: String, val sent: Long, val total: Long)

/**
 * The renderer, as the shell drives it: what a platform's renderer implements so the [FlowController]
 * can present, replace, hydrate and clear surfaces, and tell it the panes, the selection, the window
 * and the pack. Every call comes on the controller's thread, in the order the controller decides.
 */
interface SurfaceSink {
    /** Creates the surfaces [messages] open and applies their definitions. */
    fun present(messages: List<JsonObject>)

    /** Replaces [surfaceId]'s definition in place: what the person sees stays until the new one is drawn. */
    fun replace(surfaceId: String, messages: List<JsonObject>)

    /** Removes [surfaceId] and everything the renderer holds for it. */
    fun clear(surfaceId: String)

    /** Writes [value] at [path] of [surfaceId]'s data model. */
    fun hydrate(surfaceId: String, path: String, value: JsonElement)

    /** [surfaceId] is drawn in a pane of width class [pane], or full width when null. */
    fun pane(surfaceId: String, pane: SizeClass?)

    /** The list [surfaceId] marks [selection] as the item its detail pane shows; null marks none. */
    fun select(surfaceId: String, selection: Selection?)

    /** The window's size classes, which the renderer resolves its size maps from. */
    fun window(classes: WindowClasses)

    /** [pack] is in effect from the next frame: the chrome and the next surface draw in it. */
    fun activate(pack: ResolvedPack)

    /**
     * [icons] (the active release's, sdk-icons-from-data) draw from the next surface presented; null
     * with no release, and then no icon draws. A sink that draws no icon ignores it.
     */
    fun icons(icons: com.orchel.core.icons.ReleaseIcons?) {}
}

/**
 * The platform's saved state: what comes back after the process is ended by the system (Android's
 * `SavedStateHandle`, a file in Application Support on iOS). Small values only, written as they change.
 */
interface SavedStateStore {
    fun string(key: String): String?
    fun int(key: String): Int?

    /** Keeps [value] at [key]; null keeps nothing there. */
    fun putString(key: String, value: String?)
    fun putInt(key: String, value: Int)
    fun remove(key: String)

    /** A store that keeps nothing past the process: a host with no saved state, and tests. */
    class Memory : SavedStateStore {
        private val values = mutableMapOf<String, Any>()
        override fun string(key: String): String? = values[key] as? String
        override fun int(key: String): Int? = values[key] as? Int
        override fun putString(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
        override fun putInt(key: String, value: Int) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }
}

/**
 * The root surface's scroll position as the platform's scroll container holds it: read when another
 * surface is pushed over the root, so back returns to the same place, and started again at a kept
 * position when the stack changes under it (a pop, a restore, the session ending).
 */
interface RootScroll {
    /** Where the root is scrolled to now. */
    val position: Int

    /** The root's scroll starts again at [position], as a new scroll container's would. */
    fun reset(position: Int)

    /** A position kept in memory, for a platform whose scroll container reports into it ([FlowController.onRootScrolled]). */
    class Memory : RootScroll {
        override var position: Int = 0
            private set
        private val listeners = mutableListOf<(Int) -> Unit>()

        override fun reset(position: Int) {
            this.position = position
            listeners.forEach { it(position) }
        }

        /** The root scrolled to [value] by the person: kept without telling the container, which is already there. */
        fun scrolled(value: Int) {
            position = value
        }

        /** [listener] hears every reset; the returned function stops it. */
        fun onReset(listener: (Int) -> Unit): () -> Unit {
            listeners += listener
            return { listeners -= listener }
        }
    }
}
