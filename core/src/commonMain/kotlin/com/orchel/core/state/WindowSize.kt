package com.orchel.core.state

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One size class of the window (window-size; FR-K-29): the same three values on every platform. */
enum class SizeClass(val wire: String) {
    COMPACT("compact"),
    MEDIUM("medium"),
    EXPANDED("expanded"),
    ;

    companion object {
        fun of(wire: String?): SizeClass? = entries.firstOrNull { it.wire == wire }
    }
}

/** The window's width and height classes, as the SDK writes them at `/window/width` and `/window/height`. */
data class WindowClasses(val width: SizeClass, val height: SizeClass) {
    companion object {
        /** What a surface assumes before anything has measured its window: a phone in portrait. */
        val DEFAULT = WindowClasses(SizeClass.COMPACT, SizeClass.MEDIUM)
    }
}

/**
 * The reserved window state (window-size): every surface scope holds `/window/width`,
 * `/window/height` and, since canonical-layouts, `/window/pane`, declared once by the base profile, written only by `sdk`, device-only. The SDK
 * injects the node at load ([ScopeSchema.parse]); a surface scope file that declares `window` itself
 * is refused (`RESERVED_PATH`). The values are never saved, never sent and never in diagnostics.
 *
 * The classes are Material's V1 window size classes over the window the surface's host is in (not the
 * display), in dp: width compact below 600, medium below 840, expanded from 840 (the V2 set's `large`
 * and `extraLarge` fold into expanded); height compact below 480, medium below 900, expanded from 900.
 * There is no orientation value.
 */
object WindowSize {
    /** The reserved root member of every surface scope. */
    const val ROOT = "window"
    const val PATH = "/window"
    const val WIDTH = "/window/width"
    const val HEIGHT = "/window/height"

    /**
     * The width class of the pane the surface is drawn in (canonical-layouts): the class of the pane's
     * own width by the same breakpoints, or the window's width class for a surface drawn full width.
     * Per-size maps, per-size layouts and a `Scaffold`'s content width read it before [WIDTH].
     */
    const val PANE = "/window/pane"

    val paths: List<String> = listOf(WIDTH, HEIGHT, PANE)

    const val MEDIUM_WIDTH_DP = 600f
    const val EXPANDED_WIDTH_DP = 840f
    const val MEDIUM_HEIGHT_DP = 480f
    const val EXPANDED_HEIGHT_DP = 900f

    fun widthOf(dp: Float): SizeClass = when {
        dp < MEDIUM_WIDTH_DP -> SizeClass.COMPACT
        dp < EXPANDED_WIDTH_DP -> SizeClass.MEDIUM
        else -> SizeClass.EXPANDED
    }

    fun heightOf(dp: Float): SizeClass = when {
        dp < MEDIUM_HEIGHT_DP -> SizeClass.COMPACT
        dp < EXPANDED_HEIGHT_DP -> SizeClass.MEDIUM
        else -> SizeClass.EXPANDED
    }

    /** The classes of a window [widthDp] by [heightDp]. */
    fun of(widthDp: Float, heightDp: Float): WindowClasses = WindowClasses(widthOf(widthDp), heightOf(heightDp))

    /** Whether [pointer] is the window node or under it. */
    fun isWindowPath(pointer: String): Boolean = pointer == PATH || pointer.startsWith("$PATH/")

    /** The writes that put [classes] into a surface scope, as `sdk`, with [pane] (the window's width class when null) at [PANE]. */
    fun writes(classes: WindowClasses, pane: SizeClass? = null): List<Write> = listOf(
        Write(Writer.SDK, WIDTH, JsonPrimitive(classes.width.wire)),
        Write(Writer.SDK, HEIGHT, JsonPrimitive(classes.height.wire)),
        Write(Writer.SDK, PANE, JsonPrimitive((pane ?: classes.width).wire)),
    )

    /** The width class a data model holds at `/window/width`, or null where it holds none. */
    fun widthIn(data: JsonElement?): SizeClass? = member(data, "width")

    /**
     * The width class a surface lays out at (canonical-layouts): its pane's, `/window/pane`, when the
     * data model holds one, else `/window/width`; null where it holds neither.
     */
    fun layoutWidthIn(data: JsonElement?): SizeClass? = member(data, "pane") ?: member(data, "width")

    private fun member(data: JsonElement?, name: String): SizeClass? =
        SizeClass.of((((data as? JsonObject)?.get(ROOT) as? JsonObject)?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content)

    private fun leaf(): JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive("string"),
            "enum" to kotlinx.serialization.json.JsonArray(SizeClass.entries.map { JsonPrimitive(it.wire) }),
            "x-orchel-class" to JsonPrimitive("internal"),
            "x-orchel-zone" to JsonPrimitive("device"),
            "x-orchel-writer" to JsonPrimitive("sdk"),
        ),
    )

    /**
     * The node the base profile declares at `state.reserved.window` (manifest.json), as a scope file
     * would hold it. Compiled in, so every project and every bundle has it with no file change.
     */
    val node: JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive("object"),
            "properties" to JsonObject(mapOf("width" to leaf(), "height" to leaf(), "pane" to leaf())),
        ),
    )
}
