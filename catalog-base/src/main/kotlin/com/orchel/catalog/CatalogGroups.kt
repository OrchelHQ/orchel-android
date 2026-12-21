package com.orchel.catalog

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orchel.core.profile.BaseProfile

/**
 * The catalog's 58 components in the four groups they are built and proven in
 * (catalog-base-components): each pack has one file per group (`material/G1Components.kt`,
 * `orchel/G1Components.kt`, ...) and the shared behaviour in `g1/` to `g4/`. A component the catalog
 * adds later is a [Placeholder] in its group until built; the parity test fails on any placeholder.
 */
enum class CatalogGroup(val components: List<String>) {
    /** Layout and content. */
    G1(listOf("Row", "Column", "Box", "Grid", "List", "Card", "Divider", "Spacer", "Text", "Icon", "Image", "Shape", "Avatar", "Badge", "Skeleton", "ListItem", "Scaffold", "RichText", "Countdown")),

    /** Actions and inputs. */
    G2(listOf("Button", "ButtonGroup", "Link", "Chip", "TextField", "CheckBox", "Switch", "ChoicePicker", "Slider", "Stepper", "Rating", "SplitButton")),

    /** Dates, overlays and feedback. */
    G3(listOf("DateTimeInput", "Calendar", "Modal", "BottomSheet", "Menu", "Popover", "Tooltip", "Toast", "Banner", "ProgressIndicator", "Meter", "Steps", "Alert", "ActionSheet")),

    /** In-content navigation, media, data and app chrome. */
    G4(listOf("Tabs", "Accordion", "Carousel", "PageIndicator", "Video", "AudioPlayer", "ImageViewer", "Table", "Chart", "TopAppBar", "Toolbar", "SearchBar", "NavigationBar", "NavigationDrawer")),
    ;

    companion object {
        /** The group [component] is built in; null for a name outside the catalog. */
        fun of(component: String): CatalogGroup? = entries.firstOrNull { component in it.components }
    }
}

/**
 * One group of a pack: its implementations, in the group's order, and the contract parts each
 * draws. A component still a [placeholders] entry draws nothing and names no parts.
 */
class PackGroup(val group: CatalogGroup, val components: List<A2uiComponent>, val drawnParts: Map<String, Set<String>>) {
    /** The group's components that are placeholders, by name. */
    val placeholders: Set<String> get() = components.filterIsInstance<Placeholder>().map { it.name }.toSet()

    companion object {
        /**
         * [group] with [implemented] (and their [drawnParts]) and a [Placeholder] for each of its
         * other components, in the group's order.
         */
        fun of(group: CatalogGroup, implemented: List<A2uiComponent>, drawnParts: Map<String, Set<String>>): PackGroup {
            val byName = implemented.associateBy { it.name }
            require(byName.keys.all { it in group.components }) { "${byName.keys - group.components.toSet()} are not in $group" }
            return PackGroup(group, group.components.map { byName[it] ?: Placeholder(it) }, drawnParts)
        }
    }
}

/**
 * A registered component not built yet: it accepts the catalog's properties for [name] and draws
 * nothing, so a surface that uses it still renders the rest. None is left after
 * catalog-base-components; parity fails on one, so it never ships.
 */
internal class Placeholder(override val name: String) : A2uiComponent {
    override val description: String = "$name (not built yet)"

    /** One list per name, so every pack's placeholder registers the same schemas. */
    override val properties: List<A2uiProperty<*>> = declared.getOrPut(name) {
        BaseProfile.components[name]?.let { rule ->
            rule.properties.keys.map { key -> A2uiProperty.any(key, key in rule.required, "") }
        }.orEmpty()
    }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) = Unit

    private companion object {
        val declared = mutableMapOf<String, List<A2uiProperty<*>>>()
    }
}
