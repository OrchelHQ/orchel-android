package com.orchel.catalog.style

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.StaticA2uiProperty
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.orchel.core.profile.BaseProfile

/**
 * The three properties style-vocabulary adds (`com.orchel/base@14`), declared for every component the
 * catalog gives them to, from the generated rules, by the one wrapper every drawer set goes through
 * ([com.orchel.catalog.Conditional]): `style` (a part's whole look), `look` (a control's whole look)
 * and `reading` (what the screen reader makes of a part). A drawer reads them here; it never declares
 * them.
 */
object StyleProperties {
    /** `style`: a literal object, the core having judged it by the catalog's definition. */
    val Style: StaticA2uiProperty<Any> = A2uiProperty.any(STYLE, false, "The part's whole look (style-vocabulary): literal values, colours and type by name or literal.")

    /** `look`: a control's literal look; the control keeps all its behaviour. */
    val Look: StaticA2uiProperty<Any> = A2uiProperty.any(LOOK, false, "The control's whole look (style-vocabulary); it keeps all its behaviour.")

    private val readings = HashMap<List<String>, StaticA2uiProperty<String>>()

    /** The `reading` of a component whose catalog allows [values]. */
    private fun reading(values: List<String>): StaticA2uiProperty<String> = synchronized(readings) {
        readings.getOrPut(values) { A2uiProperty.stringEnum(READING, values, false, "What the screen reader makes of the part: ${values.joinToString()}.") }
    }

    /**
     * The properties of these three that [component] takes and its drawer does not declare
     * ([declared]): `style` and `look` where the catalog's rule is a style definition (a Button's
     * older `style`, an enum, stays the drawer's), `reading` with the catalog's values.
     */
    fun of(component: String, declared: Set<String>): List<A2uiProperty<*>> {
        val rules = BaseProfile.components[component]?.properties ?: return emptyList()
        return buildList {
            if (STYLE !in declared && rules[STYLE] is BaseProfile.PropertyRule.Style) add(Style)
            if (LOOK !in declared && rules[LOOK] is BaseProfile.PropertyRule.Style) add(Look)
            val reading = rules[READING] as? BaseProfile.PropertyRule.Enum
            if (READING !in declared && reading != null) add(reading(reading.values.sorted()))
        }
    }

    /**
     * A styled Row, Column or Box may have no children (a disc, a rule, a swatch: base@14's
     * `atLeastOne` of `children` and `style`), so their `children` is optional here, replacing
     * AndroidX's required one; the core refuses an unstyled one without children.
     */
    val Children = A2uiProperty.childList("children", false, "The children, in order; optional on a styled part.")

    /** [properties] with `children` optional ([Children]). */
    fun optionalChildren(properties: List<A2uiProperty<*>>): List<A2uiProperty<*>> =
        properties.map { if (it.key == Children.key) Children else it }

    /**
     * Whether a part with optional [Children] can be drawn: it names none (empty-root-ready), or those
     * it names are here. Until a part is ready its parent leaves it out, and as a screen's root it is
     * AndroidX's loading indicator, so waiting for children that were never written is waiting for ever.
     */
    @Composable
    fun A2uiComponentScope.childrenReady(properties: A2uiComponentProperties): Boolean =
        !properties.contains(Children) || properties.bindChildReferences(Children) != null

    private const val STYLE = "style"
    private const val LOOK = "look"
    private const val READING = "reading"
}

/** What a part's `reading` asks of the screen reader. */
enum class Reading(val wire: String) {
    /** Announced as a heading (Text). */
    HEADING("heading"),

    /** Not in the accessibility tree, nor anything under it; still drawn and still in the render map. */
    HIDDEN("hidden"),

    /** One stop: the container and everything under it read as one element (Row, Column, Box). */
    GROUP("group");

    companion object {
        fun of(wire: Any?): Reading? = entries.firstOrNull { it.wire == wire }
    }
}

/** Whether a part around this one is `reading: hidden`: every part under it is hidden too. */
val LocalReadingHidden = compositionLocalOf { false }

/** This component's `style` object, or null when it has none (it then draws from its pack as before). */
fun A2uiComponentProperties.styleObject(): Map<*, *>? = rawObject(StyleProperties.Style)

/** This component's `look` object, or null when it has none. */
fun A2uiComponentProperties.lookObject(): Map<*, *>? = rawObject(StyleProperties.Look)

/** Its `reading`, where the component takes one and it is written. */
fun A2uiComponentProperties.reading(): Reading? = runCatching { if (contains(READING_KEY)) Reading.of(get(READING_KEY)) else null }.getOrNull()

private val READING_KEY = A2uiProperty.string("reading", false, "")

private fun A2uiComponentProperties.rawObject(property: StaticA2uiProperty<Any>): Map<*, *>? =
    runCatching { if (contains(property)) get(property) as? Map<*, *> else null }.getOrNull()

/** A child's `style`, or its `look` for a looked control: the box keys its parent lays it out by. */
fun A2uiComponentState.boxObject(): Map<*, *>? {
    val properties = (this as? A2uiComponentState.Success)?.component?.properties ?: return null
    return properties.styleObject() ?: properties.lookObject()
}

/**
 * A child's share of a styled stack's free space and its fill flags, read from its box keys without
 * resolving any name: its `grow` (its `weight` when it has no style), and `fill` on each axis; and
 * (census-batch-1) its `maxWidth` and `maxHeight` in dp, which the stack never gives it more than,
 * however it fills; (census-batch-2) its `alignSelf`.
 */
class ChildBox(
    val grow: Float?,
    val fillWidth: Boolean,
    val fillHeight: Boolean,
    val maxWidth: Float? = null,
    val maxHeight: Float? = null,
    /** census-batch-2: `alignSelf`, the child across its parent's main axis, over the parent's `align` for itself. */
    val alignSelf: CrossAlign? = null,
    /** census-batch-8: its own padding, which a growing child keeps before its share of what is left. */
    val padding: Edges = Edges.ZERO,
    /** design-run-fixes: it writes a length for its width, which a row short of room leaves it. */
    val fixedWidth: Boolean = false,
    /** compile-fill: its `minWidth` and `minHeight` in dp: a child filling a hugging box's cross axis is never less, and the box hugs it. */
    val minWidth: Float? = null,
    val minHeight: Float? = null,
    /** layout-inputs: it shares the room from its content's length, not from none (a scrolling row's line: as tall as the row where that has a height, else the row hugs it). */
    val fromContent: Boolean = false,
) {
    companion object {
        val NONE = ChildBox(null, false, false)

        /** The looked controls that span the stack holding them (looked-controls: Tabs and TopAppBar join NavigationBar). */
        private val SPANNING = setOf("NavigationBar", "Tabs", "TopAppBar")

        /** A box's own place keys, read from its box object alone (one-layout-engine: a styled Meter's bar). */
        fun ofBox(box: Map<*, *>): ChildBox = ChildBox(
            StyleReader.number(box["grow"])?.takeIf { it > 0f }, box["width"] == "fill", box["height"] == "fill", StyleReader.number(box["maxWidth"]), StyleReader.number(box["maxHeight"]),
            StyleReader.crossAlign(box["alignSelf"])?.takeIf { it != CrossAlign.BASELINE },
        )

        /**
         * one-layout-engine: the looked controls with no width of their own that span the stack holding
         * them (its inner width), as iOS's `styledChild` says: the bars, a ListItem, an Accordion, Carousel,
         * Steps, Table, Chart, Video, AudioPlayer and ImageViewer; with no `width`, a Slider, a linear
         * ProgressIndicator, a Banner, a Stepper with its label and a text or rect Skeleton.
         */
        private val SPANNING_LOOKED = setOf("ListItem", "Accordion", "Carousel", "Steps", "Table", "Chart", "Video", "AudioPlayer", "ImageViewer")
        private val SHAPE = A2uiProperty.string("shape", false, "")
        private val COMPACT = A2uiProperty.boolean("compact", false, "")

        private fun spans(type: String, properties: A2uiComponentProperties, box: Map<*, *>?): Boolean {
            if (properties.lookObject() == null) return false
            if (type in SPANNING || type in SPANNING_LOOKED) return true
            if (box?.get("width") != null) return false
            val shape = runCatching { if (properties.contains(SHAPE)) properties.get(SHAPE) else null }.getOrNull()
            return when (type) {
                "Slider", "Banner" -> true
                "ProgressIndicator" -> shape != "circular"
                "Skeleton" -> shape != "circle"
                "Stepper" -> runCatching { properties.contains(COMPACT) && properties.get(COMPACT) == true }.getOrDefault(false).not()
                else -> false
            }
        }

        /** A child's place in a region: [of], and a looked control that spans its stack fills its width. */
        fun inRegion(state: A2uiComponentState): ChildBox {
            val place = of(state)
            val component = (state as? A2uiComponentState.Success)?.component
            if (component == null || place.fillWidth || !spans(component.type, component.properties, state.boxObject())) return place
            return ChildBox(place.grow, true, place.fillHeight, place.maxWidth, place.maxHeight, place.alignSelf, place.padding, place.fixedWidth, place.minWidth, place.minHeight)
        }

        fun of(state: A2uiComponentState): ChildBox {
            val component = (state as? A2uiComponentState.Success)?.component
            // A looked NavigationBar, Tabs or TopAppBar spans the stack that holds it (its look has no width), as on iOS.
            if (component != null && component.type in SPANNING && component.properties.lookObject() != null) return ChildBox(null, true, false)
            val box = state.boxObject()
            if (box == null) {
                val weight = (state as? A2uiComponentState.Success)?.component?.properties?.get(A2uiBasicCatalogV1.WeightProperty)?.toFloat()
                return if (weight == null) NONE else ChildBox(weight, false, false)
            }
            return ChildBox(
                StyleReader.number(box["grow"])?.takeIf { it > 0f },
                box["width"] == "fill",
                box["height"] == "fill",
                StyleReader.number(box["maxWidth"]),
                StyleReader.number(box["maxHeight"]),
                StyleReader.crossAlign(box["alignSelf"])?.takeIf { it != CrossAlign.BASELINE },
                StyleReader.edges(box["padding"]) ?: Edges.ZERO,
                fixedWidth = StyleReader.number(box["width"]) != null,
                minWidth = StyleReader.number(box["minWidth"]),
                minHeight = StyleReader.number(box["minHeight"]),
            )
        }
    }
}
