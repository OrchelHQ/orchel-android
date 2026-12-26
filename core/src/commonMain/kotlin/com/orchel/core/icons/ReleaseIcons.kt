package com.orchel.core.icons

import kotlinx.serialization.Serializable

/**
 * One path of an icon drawing (`icon-set.schema.json` `$defs.path`, the icon library's
 * `orchel.icons/1` plain form): SVG path data [d] in the box's units, filled or stroked in the
 * current colour. A fill's rule is nonzero unless [fillRule] says `evenodd`; a stroke's cap is butt
 * and its join miter unless [cap] and [join] say otherwise, and [dash] (box units, dash and gap
 * alternating) is drawn as written.
 */
@Serializable
data class IconPath(
    val d: String,
    val mode: String,
    val fillRule: String? = null,
    /** A stroke's width in the box's units, as the icon is drawn at its box's size. */
    val width: Double? = null,
    val cap: String? = null,
    val join: String? = null,
    val dash: List<Double>? = null,
) {
    val stroked: Boolean get() = mode == STROKE
    val evenOdd: Boolean get() = fillRule == EVEN_ODD

    companion object {
        const val FILL = "fill"
        const val STROKE = "stroke"
        const val EVEN_ODD = "evenodd"
        const val ROUND = "round"
        const val SQUARE = "square"
        const val BEVEL = "bevel"
    }
}

/**
 * One icon as a release carries it (`icon-set.schema.json` `$defs.icon`): its [paths], its [filled]
 * partner (a selected or active state) where the set has one, [mirror] when it flips in a
 * right-to-left layout, and its own [box] where it is not the set's.
 */
@Serializable
data class IconDrawing(
    val paths: List<IconPath>,
    val filled: List<IconPath>? = null,
    val mirror: Boolean? = null,
    val box: List<Double>? = null,
) {
    val mirrored: Boolean get() = mirror == true
}

/** One stroke step (`$defs.IconStroke`): the stroke [width] in dp for drawn sizes up to [upTo] dp. */
@Serializable
data class IconStrokeStep(val upTo: Double, val width: Double)

/** The set's notice (`$defs.IconNotice`), which travels with its icons into the app's third-party notices. */
@Serializable
data class IconNotice(
    val name: String,
    val version: String,
    val licence: String,
    val attribution: String,
    val text: String,
)

/**
 * The icons a release carries (bundle-icons; FR-S-36), assembled from its `icons` parts (the first
 * carrying the head) or a whole document's `icons` member: the project's [set] and [style], the
 * [stroke] steps on a stroked set, the set's [box], the pinned [upstream] packages, the [notice],
 * the [roles] the components draw themselves and every [icons] name the templates use.
 */
@Serializable
data class BundleIcons(
    val set: String,
    val style: String,
    val stroke: List<IconStrokeStep>? = null,
    val box: List<Double>,
    val upstream: Map<String, String>,
    val notice: IconNotice,
    val roles: Map<String, IconDrawing>,
    val icons: Map<String, IconDrawing>,
)

/** What an icon is drawn on: a box (min-x, min-y, width, height, as an SVG viewBox). */
data class IconBox(val minX: Double, val minY: Double, val width: Double, val height: Double) {
    companion object {
        internal fun of(values: List<Double>): IconBox? =
            values.takeIf { it.size == 4 && it[2] > 0 && it[3] > 0 }?.let { IconBox(it[0], it[1], it[2], it[3]) }
    }
}

/**
 * A verified release's icons as both SDKs' renderers read them (sdk-icons-from-data): look an icon up
 * by the name a template writes ([icon]) or a role by its name ([role]), its [boxOf], and the stroke
 * width a stroked path takes at a drawn size ([strokeWidth]). Nothing is fetched or compiled: a name
 * the release does not carry is null, and the component draws nothing there.
 */
class ReleaseIcons(val member: BundleIcons) {
    val set: String get() = member.set
    val style: String get() = member.style
    val notice: IconNotice get() = member.notice
    val strokeSteps: List<IconStrokeStep> get() = member.stroke.orEmpty()

    /** The set's box. */
    val box: IconBox = IconBox.of(member.box) ?: IconBox(0.0, 0.0, 24.0, 24.0)

    /** Every icon name the release carries, sorted. */
    val names: List<String> get() = member.icons.keys.sorted()

    /** Every role the release carries. */
    val roleNames: Set<String> get() = member.roles.keys

    /** The drawing of [name] as a template writes it, or null when the release does not carry it. */
    fun icon(name: String): IconDrawing? = member.icons[name]

    /** The drawing of [role] (a role of the icon library's sets.json: `close`, `chevronRight`, `star`), or null. */
    fun role(role: String): IconDrawing? = member.roles[role]

    /** The box [drawing] is on: its own, else the set's. */
    fun boxOf(drawing: IconDrawing): IconBox = drawing.box?.let(IconBox::of) ?: box

    /**
     * The stroke steps' width in dp at [size] dp: the first step whose `upTo` is at least [size],
     * else the last step's; null on a filled set (no steps).
     */
    fun stepAt(size: Double): Double? {
        val steps = strokeSteps
        if (steps.isEmpty()) return null
        return (steps.firstOrNull { it.upTo >= size } ?: steps.last()).width
    }

    /**
     * The width in dp [path] is stroked with when [drawing] is drawn [size] dp wide (the stroke rule):
     * its `width` is written for the icon drawn at its box's size, and at another size it is
     * `width × steps(size) / steps(box size)`, so a line keeps the project's weight in dp instead of
     * scaling with the icon. With no steps (a filled set's stroke, if any) it scales with the icon:
     * `width × size / box width`. Null for a filled path.
     */
    fun strokeWidth(path: IconPath, drawing: IconDrawing, size: Double): Double? {
        val width = path.width?.takeIf { path.stroked } ?: return null
        val boxWidth = boxOf(drawing).width
        val atSize = stepAt(size)
        val atBox = stepAt(boxWidth)
        return if (atSize != null && atBox != null && atBox > 0) width * atSize / atBox else width * size / boxWidth
    }

    /**
     * [strokeWidth] in the box's units, for a renderer that scales the box's units into [size] dp:
     * the dp width times the box's width over [size].
     */
    fun strokeWidthInBox(path: IconPath, drawing: IconDrawing, size: Double): Double? =
        strokeWidth(path, drawing, size)?.let { it * boxOf(drawing).width / size }

    companion object {
        /** The most path data one drawing (its paths, or its filled partner) may hold (rule ICON). */
        const val PATH_BYTES = 8192

        /** The icon name form the catalog's `$defs.IconName` takes (base@13): lower-case words joined by hyphens. */
        val NAME = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
        const val NAME_MAX = 64

        /**
         * Whether every path of [drawing] can be drawn on both platforms: path data that reads to its end
         * ([IconPathText]), a stroke wider than nothing, a dash of whole pairs that is not all gaps, and a
         * box with a size.
         */
        fun drawable(drawing: IconDrawing): Boolean =
            (drawing.box == null || boxed(drawing.box)) && (drawing.paths + drawing.filled.orEmpty()).all { path ->
                IconPathText.wellFormed(path.d) && (!path.stroked || path.width != null) && (path.width == null || path.width in 0.0..IconPathText.MOST && path.width > 0) &&
                    path.dash?.let { it.size >= 2 && it.size % 2 == 0 && it.all { n -> n in 0.0..IconPathText.MOST } && it.any { n -> n > 0 } } != false
            }

        /** Whether [box] is a box: four numbers within [IconPathText.MOST], its width and height above nothing. */
        fun boxed(box: List<Double>): Boolean = IconBox.of(box) != null && box.all { it in -IconPathText.MOST..IconPathText.MOST }

        /** The most path data one of [drawing]'s forms holds: its paths' or its filled partner's. */
        fun pathBytes(drawing: IconDrawing): Int =
            listOfNotNull(drawing.paths, drawing.filled).maxOf { form -> form.sumOf { it.d.length } }
    }
}

/** What an icons part holds (`bundle-part.schema.json` `$defs.Icons`): the head on the first part only. */
@Serializable
internal data class IconsPartBody(
    val part: String,
    val kind: String,
    val set: String? = null,
    val style: String? = null,
    val stroke: List<IconStrokeStep>? = null,
    val box: List<Double>? = null,
    val upstream: Map<String, String>? = null,
    val notice: IconNotice? = null,
    val roles: Map<String, IconDrawing>? = null,
    val icons: Map<String, IconDrawing>,
) {
    /** Whether this part carries the set's head: all of it (stroke only on a stroked set) or none. */
    val head: Boolean? get() {
        val held = listOf(set, style, box, upstream, notice, roles).count { it != null }
        return when {
            held == 6 -> true
            held == 0 && stroke == null -> false
            else -> null
        }
    }
}
