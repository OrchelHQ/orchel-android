package com.orchel.renderer

import com.orchel.catalog.icons.IconBook
import com.orchel.core.icons.ReleaseIcons
import androidx.a2ui.compose.runtime.A2uiMessageParser
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.a2ui.compose.runtime.A2uiMessageProcessor
import androidx.a2ui.model.processor.A2uiActionInterceptor
import androidx.a2ui.model.processor.A2uiMessageProcessor
import androidx.a2ui.model.processor.A2uiSurfaceModel
import androidx.a2ui.model.processor.processInput
import androidx.a2ui.model.protocol.A2uiClientErrorMessage
import androidx.a2ui.model.protocol.A2uiDeleteSurfaceMessage
import androidx.a2ui.model.protocol.A2uiEventAction
import androidx.a2ui.model.protocol.A2uiFunctionCallAction
import com.orchel.catalog.CatalogPack
import com.orchel.catalog.Material3Pack
import com.orchel.catalog.NavigationSelection
import com.orchel.catalog.activeCatalog
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.ApprovedCodes
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.expr.SizeMaps
import com.orchel.core.expr.plainToJson
import com.orchel.core.account.AccountEvents
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowClasses
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Adapter around the AndroidX A2UI processor for the base profile's flow: one processor holds
 * every surface on the stack by its surface id. Only validated A2UI 1.0 messages reach [present];
 * private values enter through [hydrate] as locally built `updateDataModel` messages. Everything the
 * processor is fed goes through [A2uiV09Adapter] first, since AndroidX `1.0.0-alpha03` reads only
 * the v0.9 wire (a2ui-1-0). Every action is consumed
 * here and handed to the host: refresh and back, which carry no context, navigate, whose route and
 * item position (when the route takes one) the host turns into a handle, and any other event as an
 * app's action, by its name and, for an item, its position; the host dispatches it by its declaration
 * (generic-actions).
 * A local action (a button's `functionCall`, or what the person types into a text field) goes to
 * the host as the call, which it writes through the state engine (expressions-and-local-actions). Client events and errors
 * the processor would send upstream are counted and dropped: nothing leaves. A processor error
 * fails its whole surface (task 5.5): the adapter would otherwise draw its own placeholder for the
 * bad component and keep rendering the rest, hydrated values included. The components are drawn by
 * the active [pack] when a surface is presented (style-packs): what they do and the catalog's
 * identity do not depend on it, and a surface on screen keeps its pack until it is presented again.
 */
class SurfaceRenderer(
    scope: CoroutineScope,
    private val onRefresh: () -> Unit,
    private val diagnostics: DiagnosticsSink,
    /** A navigate from [surfaceId] to [route], for the item at [position] of its committed list or without one. */
    private val onNavigate: (surfaceId: String, route: String, position: Int?) -> Unit = { _, _, _ -> },
    private val onBack: (surfaceId: String) -> Unit = {},
    /** An app's action [name] from [surfaceId], on its committed load or the item at [position] of it. */
    private val onAction: (surfaceId: String, name: String, position: Int?) -> Unit = { _, _, _ -> },
    /**
     * A built-in account event [name] from [surfaceId] (account-events), its context the literal strings
     * as written, which are paths and a method and never a typed value; the shell reads what was typed
     * from its scope. Never reaches [onAction].
     */
    private val onAccount: (surfaceId: String, name: String, context: Map<String, Any?>) -> Unit = { _, _, _ -> },
    /**
     * A built-in device event [name] from [surfaceId] (device-capabilities), its context as written:
     * literals and paths, never a typed value. The shell runs the plugin and writes what it answers into
     * the surface's scope. Never reaches [onAction].
     */
    private val onDevice: (surfaceId: String, name: String, context: JsonObject) -> Unit = { _, _, _ -> },
    /** A local action from [surfaceId]: the `functionCall` as written, its arguments unresolved. */
    private val onLocalAction: (surfaceId: String, call: JsonObject) -> Unit = { _, _ -> },
    /** The style pack surfaces draw with until [activate] names another. */
    pack: CatalogPack = Material3Pack,
    /**
     * The wait of the declared action the host was just handed through [onAction] (catalog-gaps: a
     * Button is busy meanwhile), asked right after that call returns; null when it started none.
     */
    private val actionWait: () -> com.orchel.catalog.ActionWait? = { null },
    /**
     * The type [surfaceId]'s scope declares at an input's absolute path (catalog-gaps), which decides
     * whether a single choice writes one string or a list; the host's, which holds the scopes.
     */
    private val leaves: (surfaceId: String, path: String) -> com.orchel.core.profile.ValueType? = { _, _ -> null },
    /** The route [surfaceId] composes (blank-project-run: a bar marks the destination shown); the host's, which holds the flow. */
    private val route: (surfaceId: String) -> String? = { null },
) {
    /** [route] for the surface [surfaceId]. */
    fun shownRoute(surfaceId: String): String? = route(surfaceId)

    /** [leaves] for the surface [surfaceId]. */
    fun inputLeaves(surfaceId: String): com.orchel.catalog.InputLeaves = com.orchel.catalog.InputLeaves { leaves(surfaceId, it) }

    /** The pack the next surface presented draws with. */
    @Volatile
    var pack: CatalogPack = pack
        private set

    /** The pack each surface was presented under. */
    @Volatile
    private var surfacePacks: Map<String, CatalogPack> = emptyMap()

    /** A bundle changed the theme: the next surface presented draws in [next]; those on screen keep theirs. */
    fun activate(next: CatalogPack) {
        pack = next
    }

    /** The pack [surfaceId] was presented under, which [OrchelSurface] draws it with. */
    fun packOf(surfaceId: String): CatalogPack = surfacePacks[surfaceId] ?: pack

    /** The release's icons the next surface presented draws with (sdk-icons-from-data); null draws none. */
    @Volatile
    var icons: IconBook? = null
        private set

    /** The icons each surface's definition was presented or replaced under. */
    @Volatile
    private var surfaceIcons: Map<String, IconBook?> = emptyMap()

    /** A release was activated: its icons draw from the next definition presented; null with no release. */
    fun icons(next: ReleaseIcons?) {
        icons = next?.let(IconBook::of)
    }

    /** The icons [surfaceId]'s definition was presented under, which [OrchelSurface] provides to its components. */
    fun iconsOf(surfaceId: String): IconBook? = if (surfaceId in surfaceIcons) surfaceIcons[surfaceId] else icons

    /**
     * Every registered action is consumed here; nothing reaches the processor's outbound path. A
     * navigate or an item action arrives with its position already resolved in the tapped list item
     * by the pack's button (AndroidX A2UI 1.0.0-alpha02 would resolve it against the
     * surface root), so a navigate must carry exactly a literal route and at most a whole-number
     * position, and an app's action nothing or exactly a whole-number position.
     */
    private val interceptor = A2uiActionInterceptor { action ->
        // The mark [waits] put on a raised event's context is the renderer's own, never the action's.
        val raise = (action as? A2uiEventAction)?.context?.get(RAISE) as? String
        val context = (action as? A2uiEventAction)?.context?.minus(RAISE).orEmpty()
        var wait: com.orchel.catalog.ActionWait? = null
        when {
            action is A2uiEventAction && context.isEmpty() && action.eventName == BaseProfile.REFRESH_EVENT -> onRefresh()
            action is A2uiEventAction && context.isEmpty() && action.eventName == BaseProfile.BACK_EVENT -> onBack(action.surfaceId)
            action is A2uiEventAction && action.eventName == BaseProfile.NAVIGATE_EVENT -> navigate(action.surfaceId, context)
            action is A2uiEventAction && action.eventName in AccountEvents.names -> onAccount(action.surfaceId, action.eventName, context)
            action is A2uiEventAction && action.eventName in DeviceEvents.names ->
                onDevice(action.surfaceId, action.eventName, plainToJson(context) as? JsonObject ?: JsonObject(emptyMap()))
            action is A2uiEventAction && action.eventName !in BaseProfile.effects -> if (declared(action.surfaceId, action.eventName, context)) wait = actionWait()
            action is A2uiFunctionCallAction && action.functionName in LocalActions.names ->
                // Its arguments come back as written in 1.0 ([A2uiV09Adapter] keeps a local action's arguments).
                onLocalAction(action.surfaceId, JsonObject(mapOf(A2ui.CALL to JsonPrimitive(action.functionName), "args" to plainToJson(action.args))))
            else -> diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        }
        raise?.let { raised.remove(it)?.answer(wait) }
        null
    }

    /**
     * catalog-gaps: a component's dispatch reaches [interceptor] later, through AndroidX's surface
     * actor, so a raised event carries a mark ([RAISE] in its context, a literal) that ties it to its
     * wait: waiting from the tap until the action arrives, then the declared action's own wait. A
     * mark that never arrives (the action failed to resolve) is let go after [RAISE_TIMEOUT_MS].
     */
    val waits: com.orchel.catalog.ActionWaits = com.orchel.catalog.ActionWaits { action, dispatch ->
        val event = action["event"] as? Map<*, *>
        if (event == null) {
            dispatch(action)
            null
        } else {
            val mark = "r${raises.incrementAndGet()}"
            val wait = Raised()
            raised[mark] = wait
            val context = (event["context"] as? Map<*, *>).orEmpty() + (RAISE to mark)
            dispatch(action + ("event" to (event + ("context" to context))))
            this.scope.launch {
                kotlinx.coroutines.delay(RAISE_TIMEOUT_MS)
                raised.remove(mark)?.answer(null)
            }
            wait
        }
    }

    private val scope = scope
    private val raises = java.util.concurrent.atomic.AtomicLong()
    private val raised = java.util.concurrent.ConcurrentHashMap<String, Raised>()

    /** A raised action's wait: until the renderer has it, then the declared action's. */
    private class Raised : com.orchel.catalog.ActionWait {
        private var answered by mutableStateOf(false)
        private var started: com.orchel.catalog.ActionWait? by mutableStateOf<com.orchel.catalog.ActionWait?>(null)

        fun answer(wait: com.orchel.catalog.ActionWait?) {
            started = wait
            answered = true
        }

        override fun waiting(): Boolean = !answered || started?.waiting() == true
    }

    private val processor: A2uiMessageProcessor =
        A2uiMessageProcessor(catalogs = listOf(activeCatalog()), interceptors = listOf(interceptor))
    private val parser = A2uiMessageParser()

    init {
        scope.launch { processor.collectMessages() }
        scope.launch {
            processor.outboundEvents.collect { message ->
                when {
                    message is A2uiClientErrorMessage -> {
                        _failedSurfaces.update { it + message.surfaceId }
                        diagnostics.emit(AppEvent.RENDERER_FAILED, code = ApprovedCodes.renderer(message.code))
                    }
                    else -> diagnostics.emit(AppEvent.OUTBOUND_SUPPRESSED)
                }
            }
        }
    }

    val surfaces: StateFlow<List<A2uiSurfaceModel>> get() = processor.activeSurfaces

    private val _failedSurfaces = MutableStateFlow<Set<String>>(emptySet())

    /** Surfaces the processor reported an error for; shown as the native failure state until cleared. */
    val failedSurfaces: StateFlow<Set<String>> = _failedSurfaces.asStateFlow()

    private val _roots = MutableStateFlow<Map<String, SurfaceRoot>>(emptyMap())

    /**
     * The shape of each surface's root, which [OrchelSurface] lays the surface out by: a `Scaffold`
     * (catalog-fixes) scrolls its own body, so the surface doesn't scroll around it; a root with no
     * `TopAppBar` or hero `Image` first starts its content a gutter below the surface's top; a root `Column` is at
     * least the viewport's height, so its `justify` places its children in it (design-foundations).
     */
    val roots: StateFlow<Map<String, SurfaceRoot>> = _roots.asStateFlow()

    /** Each surface's component types by id, as its definitions arrive, for [roots]. */
    private var kinds: Map<String, Map<String, String>> = emptyMap()

    /** Each surface's header Images by id (a hero when first, core-components), for [roots]. */
    private var headers: Map<String, Set<String>> = emptyMap()

    /**
     * The window's width class the surfaces draw at (window-size): each sizeable property's per-size
     * map is resolved against it before the component reads it, since the engine checks a value by the
     * property's own schema. Compact until the host first measures ([window]).
     */
    @Volatile
    var widthClass: SizeClass = SizeClass.COMPACT
        private set

    /** The components of each surface that hold a size map, by id, as validated (unresolved). */
    @Volatile
    private var sized: Map<String, Map<String, JsonObject>> = emptyMap()

    /**
     * The width class of the pane each surface is drawn in (canonical-layouts), for a surface drawn in
     * one: its size maps resolve against it instead of the window's [widthClass].
     */
    @Volatile
    private var paneClasses: Map<String, SizeClass> = emptyMap()

    /** The width class [surfaceId] lays out at: its pane's, else the window's. */
    fun layoutClass(surfaceId: String): SizeClass = paneClasses[surfaceId] ?: widthClass

    /**
     * The host window's size classes, measured before the first frame and again when they change: a
     * new width class resolves every size map again and replaces only the components holding one, by
     * id, so each surface keeps its composition, scroll position, focus and data model. Nothing is
     * requested. The `/window` paths of the data model are the state engine's to write ([hydrate]).
     * A surface drawn in a pane keeps its pane's class ([pane]).
     */
    fun window(classes: WindowClasses) {
        if (classes.width == widthClass) return
        val before = sized.keys.associateWith(::layoutClass)
        widthClass = classes.width
        for (surfaceId in sized.keys) if (layoutClass(surfaceId) != before[surfaceId]) resolveAgain(surfaceId)
    }

    /**
     * [surfaceId] is drawn in a pane of width class [pane] (canonical-layouts), or full width when
     * null: its size maps resolve against the pane's class from now on, and only its components holding
     * one are replaced when that changes the class it lays out at. Nothing is requested.
     */
    fun pane(surfaceId: String, pane: SizeClass?) {
        val before = layoutClass(surfaceId)
        paneClasses = if (pane == null) paneClasses - surfaceId else paneClasses + (surfaceId to pane)
        if (layoutClass(surfaceId) != before) resolveAgain(surfaceId)
    }

    /** The components of [surfaceId] holding a size map, resolved again for the class it lays out at. */
    private fun resolveAgain(surfaceId: String) {
        val components = sized[surfaceId].orEmpty()
        if (components.isEmpty() || surfaceId in _failedSurfaces.value) return
        val width = layoutClass(surfaceId)
        val update = JsonObject(
            mapOf(
                "version" to JsonPrimitive(BaseProfile.PROTOCOL),
                "updateComponents" to JsonObject(
                    mapOf(
                        "surfaceId" to JsonPrimitive(surfaceId),
                        "components" to JsonArray(components.values.map { SizeMaps.resolveComponent(it, width) }),
                    ),
                ),
            ),
        )
        feed(Expressions.seal(update))
    }

    private val _hiddenRoutes = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The routes whose controls are not drawn (screen-availability): every surface leaves out a
     * navigation control whose action leads to one, and draws any other component without that action
     * ([com.orchel.catalog.LocalHiddenRoutes]). Empty until the shell names some ([hide]).
     */
    val hiddenRoutes: StateFlow<Set<String>> = _hiddenRoutes.asStateFlow()

    /** The shell's routes that are off and not yet released, each time they change. */
    fun hide(routes: Set<String>) {
        _hiddenRoutes.value = routes
    }

    private val _selections = MutableStateFlow<Map<String, NavigationSelection>>(emptyMap())

    /**
     * The item each surface shows as selected (canonical-layouts): the one whose navigate opened the
     * detail pane beside it. A list item whose own navigate names that route and position draws
     * selected ([com.orchel.catalog.LocalNavigationSelection]).
     */
    val selections: StateFlow<Map<String, NavigationSelection>> = _selections.asStateFlow()

    /** [surfaceId] shows the item that navigates to [selection] as selected, or none when null. */
    fun select(surfaceId: String, selection: NavigationSelection?) {
        _selections.update { if (selection == null) it - surfaceId else it + (surfaceId to selection) }
    }

    /** Feed validated A2UI messages, in order. */
    fun present(messages: List<JsonObject>) {
        for (message in messages) {
            message["createSurface"]?.jsonObject?.get("surfaceId")?.jsonPrimitive?.content?.let { surfacePacks = surfacePacks + (it to pack) }
            // A definition draws the icons of the release it came with, presented or replaced in place.
            message["updateComponents"]?.jsonObject?.get("surfaceId")?.jsonPrimitive?.content?.let { surfaceIcons = surfaceIcons + (it to icons) }
            noteRoot(message)
            val resolved = if ("updateComponents" in message) Expressions.seal(resolveSizes(message)) else message
            feed(resolved)
        }
    }

    /**
     * A validated 1.0 message, converted to the v0.9 the processor reads, immediately before it. One the
     * adapter has no form for is a fault of this build's, and the screen it is for fails alone, as when
     * the processor refuses it: the app goes on.
     */
    private fun feed(message: JsonElement) {
        val converted = try {
            A2uiV09Adapter.message(message as JsonObject)
        } catch (e: IllegalArgumentException) {
            val surface = (message as JsonObject).values.firstNotNullOfOrNull { ((it as? JsonObject)?.get("surfaceId") as? JsonPrimitive)?.content } ?: return
            _failedSurfaces.update { it + surface }
            diagnostics.emit(AppEvent.RENDERER_FAILED, code = ApprovedCodes.renderer("VALIDATION_FAILED"))
            return
        }
        processor.processInput(parser, converted.toString())
    }

    /** [message]'s components with their size maps resolved for the class its surface lays out at, each one holding a map noted for [window]. */
    private fun resolveSizes(message: JsonObject): JsonObject {
        val update = message["updateComponents"]?.jsonObject ?: return message
        val surface = update["surfaceId"]?.jsonPrimitive?.content ?: return message
        val components = update["components"]?.jsonArray?.map { it.jsonObject } ?: return message
        // One copy per message, not one per component (lazy-list: a copy each made a screen of 5,000 quadratic).
        val noted = LinkedHashMap(sized[surface].orEmpty())
        for (component in components) {
            val id = component["id"]?.jsonPrimitive?.content ?: continue
            if (SizeMaps.hasMap(component)) noted[id] = component else noted.remove(id)
        }
        sized = sized + (surface to noted)
        if (components.none(SizeMaps::hasMap)) return message
        val width = layoutClass(surface)
        val resolved = JsonArray(components.map { SizeMaps.resolveComponent(it, width) })
        return JsonObject(message + ("updateComponents" to JsonObject(update + ("components" to resolved))))
    }

    private fun noteRoot(message: JsonObject) {
        val update = message["updateComponents"]?.jsonObject ?: return
        val surface = update["surfaceId"]?.jsonPrimitive?.content ?: return
        val components = update["components"]?.jsonArray?.mapNotNull { it as? JsonObject } ?: return
        // One copy per message, not one per component (lazy-list: a copy each made a screen of 5,000 quadratic).
        val known = HashMap(kinds[surface].orEmpty())
        val header = HashSet(headers[surface].orEmpty())
        for (component in components) {
            val id = (component["id"] as? JsonPrimitive)?.content ?: continue
            val type = (component["component"] as? JsonPrimitive)?.content ?: continue
            known[id] = type
            if (type == IMAGE && (component["variant"] as? JsonPrimitive)?.content == HEADER) header += id else header -= id
        }
        kinds = kinds + (surface to known)
        headers = headers + (surface to header)
        val root = components.firstOrNull { (it["id"] as? JsonPrimitive)?.content == BaseProfile.ROOT_COMPONENT_ID }
            ?: return _roots.update { roots -> roots[surface]?.let { roots + (surface to it.copy(topBar = it.firstChild?.let(known::get) == TOP_APP_BAR, hero = it.firstChild in header)) } ?: roots }
        val type = (root["component"] as? JsonPrimitive)?.content
        // A template's children are repeated items, never a top bar.
        val first = ((root["children"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.content
        val styled = type != BaseProfile.SCAFFOLD && root["style"] is JsonObject
        // looked-controls: a Scaffold's looked top runs its fill under the status bar, so the surface leaves it the clearance.
        val topId = (root["top"] as? JsonPrimitive)?.content
        val lookedTop = topId != null && components.any { (it["id"] as? JsonPrimitive)?.content == topId && it["look"] is JsonObject }
        _roots.update { it + (surface to SurfaceRoot(type == BaseProfile.SCAFFOLD, type == COLUMN, first?.let(known::get) == TOP_APP_BAR, first, hero = first != null && first in header, scaffoldTop = root["top"] != null, styled = styled, lookedTop = lookedTop)) }
    }

    /**
     * A newer definition of [surfaceId], which is on screen: A2UI's `updateComponents` replaces its
     * components by id in the same surface, so its composition stays, with its scroll position and
     * focus, and what it shows stays until the new values are hydrated. A surface drawn in another
     * pack, or one that failed, has to be presented anew.
     */
    fun replace(surfaceId: String, messages: List<JsonObject>) {
        if (surfacePacks[surfaceId] === pack && surfaceId !in _failedSurfaces.value) return present(messages.filterNot { "createSurface" in it })
        clear(surfaceId)
        present(messages)
    }

    /** Write a value the surface's scope holds (a resolved private value, a draft, a computed path) into its data model. */
    fun hydrate(surfaceId: String, path: String, value: JsonElement) {
        processor.processMessage(A2uiV09Adapter.dataModelUpdate(surfaceId, path, value))
    }

    /** A navigate with exactly a literal route and at most a whole-number position; anything else is unregistered. */
    private fun navigate(surfaceId: String, context: Map<String, Any?>) {
        val route = context["route"] as? String
        val whole = whole(context["position"])
        val shaped = context.keys == setOf("route") || (context.keys == setOf("route", "position") && whole != null)
        if (!shaped || route == null) {
            diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
            return
        }
        onNavigate(surfaceId, route, whole)
    }

    /** An app's action with no context, or exactly a whole-number position; anything else is unregistered. */
    private fun declared(surfaceId: String, name: String, context: Map<String, Any?>): Boolean {
        val whole = whole(context["position"])
        if (context.isNotEmpty() && (context.keys != setOf("position") || whole == null)) {
            diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
            return false
        }
        onAction(surfaceId, name, whole)
        return true
    }

    private fun whole(value: Any?): Int? =
        (value as? Number)?.toDouble()?.takeIf { it == Math.floor(it) && it in 0.0..Int.MAX_VALUE.toDouble() }?.toInt()

    fun clear(surfaceId: String) {
        processor.processMessage(A2uiDeleteSurfaceMessage(surfaceId))
        _failedSurfaces.update { it - surfaceId }
        _roots.update { it - surfaceId }
        kinds = kinds - surfaceId
        headers = headers - surfaceId
        surfacePacks = surfacePacks - surfaceId
        surfaceIcons = surfaceIcons - surfaceId
        sized = sized - surfaceId
        // The pane class and the selection are the host's, which sets them by the stack, not by a surface's presentation.
    }

    private companion object {
        /** The context key of a raised event's mark; the renderer's own, stripped before the action is read. */
        const val RAISE = "orchel.raise"
        /** How long a raised action's mark is kept for it to arrive. */
        const val RAISE_TIMEOUT_MS = 5_000L
    }
}

/**
 * The shape of a surface's root ([SurfaceRenderer.roots]): whether it is a `Scaffold` or a `Column`,
 * and whether its first child, [firstChild], is a `TopAppBar` or a [hero], a header `Image`
 * (core-components), which starts at the surface's top with no gutter above it.
 */
data class SurfaceRoot(
    val scaffold: Boolean,
    val column: Boolean,
    val topBar: Boolean,
    val firstChild: String? = null,
    val hero: Boolean = false,
    /** A root Scaffold with a `top` (catalog-reach): it clears the status bar above itself; without one its body does ([com.orchel.catalog.g1.LocalScaffoldTopClear]). */
    val scaffoldTop: Boolean = false,
    /**
     * sdk-style: a root with a `style` (not a Scaffold) draws its own box: the surface lays it bare,
     * with no gutter, no gutter above it and no content-width cap, clearing only the status bar.
     */
    val styled: Boolean = false,
    /**
     * looked-controls: a root Scaffold whose `top` has a `look` (sent with the root): the bar's fill runs
     * up under the status bar, so the surface hands it the clearance ([com.orchel.catalog.g1.LocalTopBarInset])
     * rather than placing the Scaffold below it.
     */
    val lookedTop: Boolean = false,
)

private const val TOP_APP_BAR = "TopAppBar"
private const val IMAGE = "Image"
private const val HEADER = "header"
private const val COLUMN = "Column"
