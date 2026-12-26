package com.orchel.catalog.g1

import com.orchel.catalog.whole
import com.orchel.catalog.g2.takesInput
import com.orchel.catalog.orchel.a2uiAccessibility
import com.orchel.catalog.style.ChildBox
import com.orchel.catalog.style.StackAxis
import com.orchel.catalog.style.StyledIcon
import com.orchel.catalog.style.StyledList
import com.orchel.catalog.style.StyledStack
import com.orchel.catalog.style.StyledText
import com.orchel.catalog.style.boxObject
import com.orchel.catalog.style.LookListItem
import com.orchel.catalog.style.LookBadge
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.style.LookCard
import com.orchel.catalog.g2.takesInput
import com.orchel.catalog.style.styleObject
import com.orchel.core.files.StoredFiles
import com.orchel.core.pack.AvatarTones

import android.provider.Settings
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import com.orchel.catalog.Recipe
import com.orchel.catalog.recipe
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalNavigationSelection
import com.orchel.catalog.selects
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import com.orchel.catalog.style.lookOpacity
import com.orchel.catalog.PartStyle
import com.orchel.catalog.partSurface
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import com.orchel.catalog.VisibleProperty
import com.orchel.catalog.boundButtonAction
import com.orchel.catalog.boundAction
import com.orchel.catalog.AvatarColors
import com.orchel.catalog.LocalRecipes
import com.orchel.catalog.ToneColors
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.orchel.Draw
import com.orchel.catalog.media.MediaImage
import com.orchel.core.profile.BaseProfile

/*
 * What every pack's layout and content components (group G1, catalog-base-components) share, so a
 * pack changes how they look and never what they accept or do: each component's property schema,
 * exactly the catalog's (`base-v1` catalog.json), what its properties mean, and the semantics the
 * contract asks of it. No Material here; each pack's `material/g1/` or `orchel/g1/` file draws.
 */

/** The test tag of a G1 component's root, by component name (`orchel:Grid`); tests find components by it. */
fun g1Tag(component: String): String = "orchel:$component"

/** Where an image part's loading stands (Image, Avatar), for tests; accessibility services do not read it. */
val MediaStatusKey = SemanticsPropertyKey<MediaImage.Status>("OrchelMediaStatus")

var SemanticsPropertyReceiver.mediaStatus by MediaStatusKey

/**
 * An icon's own picture ([image], an `asset`) that has not arrived: its room ([sized]) while it is
 * loading, saying so ([mediaStatus]) and named by its [description] as the picture will be, so the
 * render worker waits for it and nothing moves when it comes; nothing when it is unavailable.
 */
@Composable
internal fun LoadingAsset(image: MediaImage, sized: Modifier, description: String?) {
    if (image.status != MediaImage.Status.LOADING) return
    androidx.compose.foundation.layout.Box(sized.semantics {
        if (description != null) contentDescription = description
        mediaStatus = MediaImage.Status.LOADING
    })
}

/**
 * This style at the size it has at the default font scale, for the few characters drawn inside a
 * fixed-size shape (an avatar's initials, a step marker's number): the shape does not grow with the
 * font, so the text must not either, or it is cut at twice the font scale. The text there is never
 * the only carrier of its meaning: the avatar is named by its description, the step announced as
 * "Step n of m".
 */
@Composable
fun TextStyle.unscaled(): TextStyle {
    val density = LocalDensity.current
    if (density.fontScale == 1f) return this
    // The sp that draws at the size's own dp under this font scale: Android scales text past 1.03 by a
    // curve (non-linear font scaling), not by the scale, so dividing by it drew the text smaller than
    // designed (an avatar's 16 sp initials at text size 2 drew about 12 dp; t3-gaps).
    fun TextUnit.atDefaultScale(): TextUnit = if (isSpecified && type == TextUnitType.Sp) with(density) { value.dp.toSp() } else this
    return copy(fontSize = fontSize.atDefaultScale(), lineHeight = lineHeight.atDefaultScale())
}

/** Whether the system's animator duration scale is 0 (Remove animations): motion then stays static (FR-K-27). */
@Composable
fun reducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/**
 * A skeleton's fill: [base] in [shape], with a [highlight] band sweeping across it once a little
 * over a second, or [base] alone when motion is reduced (contract floor `motion.reduceMotion: static`).
 */
@Composable
fun Modifier.skeletonFill(base: Color, highlight: Color, shape: Shape): Modifier {
    val animated = !reducedMotion()
    val sweep = if (animated) {
        rememberInfiniteTransition(label = "skeleton").animateFloat(0f, 1f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "sweep")
    } else {
        null
    }
    return clip(shape).drawBehind {
        drawRect(base)
        val progress = sweep?.value ?: return@drawBehind
        val band = size.width
        val x = -band + 2 * band * progress
        drawRect(Brush.linearGradient(listOf(Color.Transparent, highlight, Color.Transparent), start = Offset(x, 0f), end = Offset(x + band, 0f)))
    }
}

/** `weight`, the property every component has. */
internal val Weight = A2uiBasicCatalogV1.WeightProperty

private fun enumProperty(key: String, values: List<String>, description: String) = A2uiProperty.stringEnum(key, values, false, description)

/** A wire enum: its catalog value; [of] reads it, [default] when absent or unknown. */
interface Wire {
    val wire: String
}

private inline fun <reified E> wireOf(value: String?, default: E): E where E : Enum<E>, E : Wire =
    enumValues<E>().firstOrNull { it.wire == value } ?: default

/** The value [value] names, or null when it names none. */
private inline fun <reified E : Enum<E>> wireOrNull(value: String?): E? = enumValues<E>().firstOrNull { (it as Wire).wire == value }

private inline fun <reified E> wires(): List<String> where E : Enum<E>, E : Wire = enumValues<E>().map { it.wire }

// -- Layout ---------------------------------------------------------------------------------------

/** `Box.contentAlignment`: where the stacked children sit. */
enum class BoxAlignment(override val wire: String, val alignment: Alignment) : Wire {
    TopStart("topStart", Alignment.TopStart),
    TopCenter("topCenter", Alignment.TopCenter),
    TopEnd("topEnd", Alignment.TopEnd),
    CenterStart("centerStart", Alignment.CenterStart),
    Center("center", Alignment.Center),
    CenterEnd("centerEnd", Alignment.CenterEnd),
    BottomStart("bottomStart", Alignment.BottomStart),
    BottomCenter("bottomCenter", Alignment.BottomCenter),
    BottomEnd("bottomEnd", Alignment.BottomEnd),
}

/**
 * `Box` (parts `container`, `children`): its children stacked on top of each other in order, the
 * later on top, aligned by `contentAlignment` (top start by default). Not announced; the children are.
 */
abstract class BoxContract : A2uiComponent {
    final override val name = "Box"
    override val description = "Stacks its children on top of each other, the later on top, aligned by contentAlignment."
    override val properties: List<A2uiProperty<*>> get() = listOf(Children, ContentAlignment, ToneProperty, StackPaddingProperty, Shape, FillProperty, BleedProperty, CornersProperty, Weight)

    /**
     * catalog-range: `tone` (a fill from the pack's tones, its content colours inside), `padding` (a
     * stack step) and `shape` (the pack's radii, the content clipped to them), from the `Box` recipe's
     * `container` details, the same in every pack ([ContainerLook]).
     */
    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val children = properties.bindChildReferences(Children) ?: emptyList()
        // sdk-style: a styled Box stacks its children in auto layout's box, placed by `justify` and `align`, and nothing of the pack's.
        properties.styleObject()?.let { return StyledStack(children, it, StackAxis.STACK, modifier.testTag(g1Tag(name))) }
        // catalog-reach: `fill`, `bleed` and `corners` ([SurfaceReach]); `bleed: edges` holds only where the body's top Column marked [modifier].
        val look = ContainerLook.of(properties, Defaults.boxPadding, Shape, Defaults.boxShape) { tone ->
            SurfaceReach.of(properties, tone, modifier, Defaults.boxFill, Defaults.boxBleed, Defaults.boxCorners)
        }
        val scrim = scrimTone(children)
        NoGutter {
            val box = modifier.testTag(g1Tag(name)).then(look.modifier(name))
            look.Content { Draw(children, wireOf(properties.get(ContentAlignment), Defaults.boxContentAlignment).alignment, box, scrim) }
        }
    }

    /**
     * catalog-range: an Image child with a `scrim` (`bottom` or `full`) lays the recipe's scrim over the
     * picture "for text placed over the picture in a Box"; the children after it in this Box, drawn on
     * top of it, take the scrim as their surface tone, as a toned container's children do: its fill
     * the `Image` recipe's `scrim`, its content colours the pack's `text.onMedia` (the text role for
     * text over media, as a Video's controls are drawn), so `strong` text over a scrim is light in light
     * and dark appearances alike. Null when no child is a scrimmed Image.
     */
    @Composable
    private fun A2uiComponentScope.scrimTone(children: List<A2uiComponentReference>): BoxScrim? {
        val from = children.indexOfFirst { reference ->
            val state = observeA2uiComponentState(reference)
            val component = (state as? A2uiComponentState.Success)?.component ?: return@indexOfFirst false
            component.type == "Image" && component.properties.get(ImageLook.Scrim).let { it != null && it != ImageScrim.None.wire }
        }
        if (from < 0) return null
        val onMedia = LocalOrchelColors.current.text.onMedia
        return BoxScrim(from, ToneColors(recipe("Image").part("scrim").background, onMedia, onMedia))
    }

    /**
     * Draws [children] stacked, each through [scrim]'s [BoxScrim.Layer] (`null` draws them as they
     * are), so the children over a scrimmed Image take its tone.
     */
    @Composable
    abstract fun A2uiComponentScope.Draw(children: List<A2uiComponentReference>, alignment: Alignment, modifier: Modifier, scrim: BoxScrim?)

    companion object {
        /** Optional: a styled Box may be childless (base@14's `atLeastOne` of `children` and `style`). */
        val Children = A2uiProperty.childList("children", false, "The children, stacked in order.")
        val ContentAlignment = enumProperty("contentAlignment", wires<BoxAlignment>(), "Where the children sit in the box.")
        val Shape = enumProperty("shape", wires<BoxShape>(), "Corners from the pack's radii; the content is clipped to them.")
    }
}

/** A Box's scrimmed Image (catalog-range): its child index [from] and the [tone] the children after it take. */
class BoxScrim(val from: Int, val tone: ToneColors) {
    /** Child [index] of the Box: over the scrim (after [from]) it is drawn on [tone]; otherwise as it is. */
    @Composable
    fun Layer(index: Int, content: @Composable () -> Unit) {
        if (index <= from) return content()
        CompositionLocalProvider(LocalSurfaceTone provides tone, LocalOrchelContentColor provides tone.content, content = content)
    }
}

/** Child [index] through [scrim], or as it is with none. */
@Composable
fun BoxScrim?.Layer(index: Int, content: @Composable () -> Unit) = if (this == null) content() else Layer(index, content)

/**
 * A stack step (design-foundations): `spacing` on Row, Column, List and Grid, and `Spacer.size`, each
 * a step of the pack's `sys.layout.stack` (`none` is 0). [part] is the step's detail part in the
 * stacks' recipes (`containerLarge`), [spacerPart] in Spacer's (`spaceLarge`).
 */
enum class StackStep(override val wire: String, val part: String, val spacerPart: String) : Wire {
    None("none", "containerNone", "space"),
    XSmall("xsmall", "containerXsmall", "spaceXsmall"),
    Small("small", "containerSmall", "spaceSmall"),
    Medium("medium", "containerMedium", "spaceMedium"),
    Large("large", "containerLarge", "spaceLarge"),
    XLarge("xlarge", "containerXlarge", "spaceXlarge"),
    ;

    companion object {
        /** The step [wire] names; null when absent or unknown, which takes the container's default. */
        fun of(wire: String?): StackStep? = entries.firstOrNull { it.wire == wire }
    }
}

/** `Grid.spacing`: the gap between rows and columns, a stack step. */
typealias GridSpacing = StackStep

/**
 * `spacing` on Row, Column and List (design-foundations): the gap between the children. A per-size
 * map was resolved by the renderer before the value got here. Declared on the AndroidX typed Row and
 * Column by the packs' drawers ([StackSpacing.properties]), as `visible` is by [com.orchel.catalog.Conditional].
 */
object StackSpacing {
    val Property = A2uiProperty.stringEnum("spacing", StackStep.entries.map { it.wire }, false, "The gap between the children: a stack step.")

    /** [declared] with `spacing` added, for a typed AndroidX component whose own list lacks it. */
    fun properties(declared: List<A2uiProperty<*>>): List<A2uiProperty<*>> = declared.filterNot { it.key == Property.key } + Property

    /**
     * The `spacing` the stack being drawn declared: each Row, Column and List provides its own (null
     * when absent) around its typed content, so a nested stack never reads its parent's.
     */
    val Local = compositionLocalOf<StackStep?> { null }
}

/**
 * The gap a stack draws its children with: [step]'s detail part of [component]'s recipe, or when no
 * step is given the recipe's [defaultPart] (`container`: Column `medium`, Row `small`, a vertical List
 * `none`; `containerHorizontal`: a horizontal List `small`).
 */
@Composable
@ReadOnlyComposable
fun stackGap(component: String, step: StackStep?, defaultPart: String = "container"): Dp =
    recipe(component).part(step?.part ?: defaultPart).gap

/**
 * `Grid` (parts `container`, `children`): equal columns (`columns`, 1 to 6, 2 by default) filled row
 * by row, laid out eagerly (never lazily) in the surface's own scroll, as a `List` is. Not
 * announced; its children are read in order, row by row. `columns: "auto"` (window-size) takes as many
 * as the pack's minimum item width allows in the width the grid is given ([autoColumns]); a per-size
 * map was resolved by the renderer before the value got here.
 */
abstract class GridContract : A2uiComponent {
    final override val name = "Grid"
    override val description = "Equal columns filled row by row with the children, in order."
    override val properties: List<A2uiProperty<*>> get() = listOf(Children, Columns, Spacing, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val children = properties.bindChildReferences(Children) ?: emptyList()
        val spacing = StackStep.of(properties.get(Spacing)) ?: Defaults.gridSpacing
        val raw = properties.get(Columns)
        if (raw == BaseProfile.AUTO_COLUMNS) {
            val minItem = LocalOrchelTokens.current.layout.minItemWidth
            BoxWithConstraints(modifier.fillMaxWidth()) {
                Draw(children, autoColumns(maxWidth, minItem), spacing, Modifier.testTag(g1Tag(name)))
            }
        } else {
            val columns = (raw as? Number)?.toInt()?.coerceIn(1, 6) ?: Defaults.gridColumns
            Draw(children, columns, spacing, modifier.testTag(g1Tag(name)))
        }
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(children: List<A2uiComponentReference>, columns: Int, spacing: GridSpacing, modifier: Modifier)

    companion object {
        val Children = A2uiProperty.childList("children", true, "The cells, in reading order.")
        /** A number, or `"auto"`: read as either, so a property of two types takes the engine's `any`. */
        val Columns = A2uiProperty.any("columns", false, "The number of equal columns, 1 to 6, or auto.")

        /** `"auto"`: max(1, min(6, floor([available] / [minItem]))). The Studio's web preview uses the same formula. */
        fun autoColumns(available: Dp, minItem: Dp): Int =
            if (minItem.value <= 0f || !available.isSpecified || available == Dp.Infinity) 1
            else (available.value / minItem.value).toInt().coerceIn(1, 6)
        val Spacing = enumProperty("spacing", wires<StackStep>(), "The gap between rows and columns.")
    }
}

/**
 * `List` (parts `container`, `items`, `empty`): A2UI's List (children, direction, align,
 * accessibility, weight) with the catalog's `empty` (catalog-base-blocks). Each pack draws the
 * items ([Draw]); while the bound list has no items and `empty` names a component, the contract
 * draws that component alone in the list's place instead, the same under every pack, and never
 * otherwise. A list still waiting for its data is not ready, so the empty state never stands in
 * for a loading list.
 *
 * The empty state is announced as itself: none of the list's semantics (its collection info, its
 * accessibility label) sit over it, so a screen reader reads the message, not "list, 0
 * items" before it. Without `empty`, an empty list draws nothing, as it always did.
 *
 * catalog-range: `variant` (`plain`, or the platform's grouped list, `grouped` or `inset`; each row
 * reads its place from [LocalListSegment]) and `refresh` (pull to refresh, [ListRefresh]: the pull is
 * the shared [pullGesture], the indicator the pack's, held until the action answers; also a custom
 * accessibility action of the list).
 */
abstract class ListContract : A2uiComponent {
    final override val name = "List"
    override val description = "The items of a fixed or bound list in a column or row; the empty component in their place when a bound list has none."
    override val properties: List<A2uiProperty<*>>
        get() = listOf(
            A2uiBasicCatalogV1.List.AccessibilityProperty, Weight, A2uiBasicCatalogV1.List.ChildrenProperty,
            A2uiBasicCatalogV1.List.DirectionProperty, A2uiBasicCatalogV1.List.AlignProperty, Empty, StackSpacing.Property,
            ListVariant.Property, Refresh,
        )

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean =
        properties.bindChildReferences(A2uiBasicCatalogV1.List.ChildrenProperty) != null

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val children = properties.bindChildReferences(A2uiBasicCatalogV1.List.ChildrenProperty) ?: return
        val direction = properties.get(A2uiBasicCatalogV1.List.DirectionProperty) ?: Defaults.listDirection
        val align = properties.get(A2uiBasicCatalogV1.List.AlignProperty) ?: Defaults.listAlign
        val empty = properties.get(Empty)
        val pull = remember { PullState() }
        val refresh = listRefresh(properties, pull.fraction)
        // sdk-style: a styled List is its rows in auto layout's box with its divider, laid out eagerly; nothing of the variant, spacing or recipe, its refresh kept.
        properties.styleObject()?.let { style ->
            val listed = modifier.a2uiAccessibility(properties.bind(A2uiBasicCatalogV1.List.AccessibilityProperty), clickable = false)
            return StyledList(children, direction == A2uiBasicCatalogV1.List.Direction.Horizontal, style, empty, listed, refresh, pull)
        }
        if (children.isEmpty() && empty != null) {
            EmptyState(empty, direction, align, modifier)
        } else {
            CompositionLocalProvider(StackSpacing.Local provides (StackStep.of(properties.get(StackSpacing.Property)) ?: Defaults.listSpacing)) {
                val variant = if (direction == A2uiBasicCatalogV1.List.Direction.Vertical) ListVariant.of(properties.get(ListVariant.Property)) else ListVariant.Plain
                val list = ListLook(variant, refresh, pull)
                Draw(children, direction, align, properties.bind(A2uiBasicCatalogV1.List.AccessibilityProperty), list, modifier)
            }
        }
    }

    /** The items (past [LIST_EAGER_MOST] only those in view), with the collection info a screen reader announces positions by, in [look]'s variant and with its refresh. */
    @Composable
    abstract fun A2uiComponentScope.Draw(
        children: List<A2uiComponentReference>,
        direction: A2uiBasicCatalogV1.List.Direction,
        align: A2uiBasicCatalogV1.List.Align,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        look: ListLook,
        modifier: Modifier,
    )

    /**
     * The `empty` component alone, placed as the list's single item would be: across a vertical
     * list by `align` (stretch fills its width), along a horizontal one's height. No pack styling of
     * its own: what the empty state looks like is the component it names.
     */
    @Composable
    private fun A2uiComponentScope.EmptyState(id: String, direction: A2uiBasicCatalogV1.List.Direction, align: A2uiBasicCatalogV1.List.Align, modifier: Modifier) {
        val vertical = direction == A2uiBasicCatalogV1.List.Direction.Vertical
        val stretch = align == A2uiBasicCatalogV1.List.Align.Stretch
        val alignment = when (align) {
            A2uiBasicCatalogV1.List.Align.Center -> if (vertical) Alignment.TopCenter else Alignment.CenterStart
            A2uiBasicCatalogV1.List.Align.End -> if (vertical) Alignment.TopEnd else Alignment.BottomStart
            A2uiBasicCatalogV1.List.Align.Start, A2uiBasicCatalogV1.List.Align.Stretch -> Alignment.TopStart
        }
        val fill = when {
            !stretch -> Modifier
            vertical -> Modifier.fillMaxWidth()
            else -> Modifier.fillMaxHeight()
        }
        Box(modifier.then(if (vertical) Modifier.fillMaxWidth() else Modifier), contentAlignment = alignment) {
            Draw(observeA2uiComponentState(id), fill)
        }
    }

    companion object {
        val Empty = A2uiProperty.componentId("empty", false, "The component drawn in place of the items when the bound list has no items; absent, an empty list draws nothing.")
        val Refresh = A2uiProperty.action("refresh", false, "Pull to refresh: surface.refresh or a declared action.")
    }
}

/** A List's catalog-range look: its [variant] (plain for a horizontal list) and its [refresh] with the [pull] that drives it. */
class ListLook(val variant: ListVariant, val refresh: ListRefresh?, val pull: PullState) {
    companion object {
        val PLAIN = ListLook(ListVariant.Plain, null, PullState())
    }
}

/** `Spacer.size`: a stack step the pack's recipe holds, or all the room left along the parent's axis. */
enum class SpacerSize(override val wire: String, val part: String) : Wire {
    XSmall("xsmall", "spaceXsmall"), Small("small", "spaceSmall"), Medium("medium", "spaceMedium"), Large("large", "spaceLarge"),
    XLarge("xlarge", "spaceXlarge"), Fill("fill", "space"),
}

/**
 * `Spacer` (part `space`): empty space of the size's step in both axes, hidden from accessibility.
 * `fill` takes all the room left along a Row's or Column's axis: the packs' Row and Column give a
 * filling spacer a weight of 1 ([isFillSpacer]), since a child cannot weigh itself in Compose.
 */
abstract class SpacerContract : A2uiComponent {
    final override val name = "Spacer"
    override val description = "Empty space of a size's step, or all the room left along a Row's or Column's axis."
    override val properties: List<A2uiProperty<*>> get() = listOf(Size, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) =
        Draw(wireOf(properties.get(Size), Defaults.spacerSize), modifier.testTag(g1Tag(name)))

    @Composable
    abstract fun A2uiComponentScope.Draw(size: SpacerSize, modifier: Modifier)

    companion object {
        val Size = enumProperty("size", wires<SpacerSize>(), "The space: a spacing step, or fill.")
    }
}

/** Whether this child is a Spacer of size `fill`, which its Row or Column weighs 1. */
fun A2uiComponentState.isFillSpacer(): Boolean {
    val component = (this as? A2uiComponentState.Success)?.component ?: return false
    return component.type == "Spacer" && component.properties.get(SpacerContract.Size) == SpacerSize.Fill.wire
}

/** Whether this child is a horizontal Divider, the rule a Row gives the width its other children leave. */
fun A2uiComponentState.isHorizontalDivider(): Boolean {
    val component = (this as? A2uiComponentState.Success)?.component ?: return false
    if (component.type != "Divider") return false
    return (component.properties.get(A2uiBasicCatalogV1.Divider.AxisProperty) ?: A2uiBasicCatalogV1.Divider.Axis.Default) == A2uiBasicCatalogV1.Divider.Axis.Horizontal
}

/**
 * A child's share of the free space in a Row or Column: its own `weight`, else 1 for a filling
 * spacer or a stretched justify, and in a Row ([inRow]) for a horizontal Divider, which takes what
 * the other children leave as iOS's stack and the canvas draw it (canvas-parts-dividers).
 */
fun A2uiComponentState.layoutWeight(stretchJustify: Boolean, inRow: Boolean = false): Float? {
    // sdk-style: a styled or looked child's `grow` is its weight in a pack's Row or Column, as on iOS.
    val own = boxObject()?.let { ChildBox.of(this).grow } ?: (this as? A2uiComponentState.Success)?.component?.properties?.get(A2uiBasicCatalogV1.WeightProperty)?.toFloat()
    return own ?: if (isFillSpacer() || stretchJustify || (inRow && isHorizontalDivider())) 1f else null
}


/** A child's `style`, when it has one. */
private fun A2uiComponentState.styleOf(): Map<*, *>? = (this as? A2uiComponentState.Success)?.component?.properties?.styleObject()

private fun A2uiComponentState.isConditional(): Boolean =
    (this as? A2uiComponentState.Success)?.component?.properties?.contains(VisibleProperty) == true

/** `Card.variant`: the container's look. Outlined by default, as the card always was. */
enum class CardVariant(override val wire: String) : Wire {
    Elevated("elevated"), Filled("filled"), Outlined("outlined"),
}

/** `Card.padding` (catalog-range): the container's inner space; [detail] names its part detail (`containerPaddingCompact`). */
enum class CardPadding(override val wire: String, val detail: String) : Wire {
    None("none", "PaddingNone"), Compact("compact", "PaddingCompact"), Default("default", "PaddingDefault"),
}

/**
 * A Card's look beyond its variant (catalog-range): its [padding], its [tone] (which replaces the
 * variant's fill, text and icons inside taking its content colours) and [onClick] when it has an
 * `action`: the whole card is then one button with the platform's press feedback, named by its
 * content ([com.orchel.core.contract.CardContract]).
 */
class CardLook(val padding: CardPadding, val tone: ToneColors?, val onClick: (() -> Unit)?, val reach: SurfaceReach = SurfaceReach.NONE)

/**
 * `Card` (parts `container`, `body`): A2UI's Card (child, accessibility, weight) with the catalog's
 * `variant`, and `action`, `padding` and `tone` (catalog-range, [CardLook]). Read as one group, named
 * by its body; with an action, one button named by its body.
 */
abstract class CardContract : A2uiComponent {
    final override val name = "Card"
    override val description = "A bounded surface, elevated, filled or outlined, around its single child."
    override val properties: List<A2uiProperty<*>>
        get() = listOf(A2uiBasicCatalogV1.Card.AccessibilityProperty, Weight, A2uiBasicCatalogV1.Card.ChildProperty, Variant, Action, Enabled, Padding, ToneProperty, FillProperty, BleedProperty, CornersProperty)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val child = properties.get(A2uiBasicCatalogV1.Card.ChildProperty) ?: return
        val action = boundAction(properties, Action.key)
        val current by rememberUpdatedState(action)
        val scope = this
        // census-batch-8: a looked card draws its box by its look under every drawer set, keeping its child, action and what is spoken.
        properties.lookObject()?.let { raw ->
            val enabled = takesInput(properties, Enabled)
            NoGutter {
                LookCard(child, if (action != null) ({ current?.let(scope::dispatchAction) }) else null, enabled, properties.bind(A2uiBasicCatalogV1.Card.AccessibilityProperty), raw, modifier.testTag(g1Tag(name)))
            }
            return
        }
        val tone = surfaceTone(properties.get(ToneProperty))
        val look = CardLook(
            padding = wireOf(properties.get(Padding), Defaults.cardPadding),
            tone = tone,
            onClick = if (action != null) ({ current?.let(scope::dispatchAction) }) else null,
            // catalog-reach: `fill`, `bleed` and `corners`; `bleed: edges` holds only where the body's top Column marked [modifier].
            reach = SurfaceReach.of(properties, tone, modifier, Defaults.cardFill, Defaults.cardBleed, Defaults.cardCorners),
        )
        // A card has no gutter to bleed through (design-foundations): its inset rules what is inside.
        // It draws its own surface, so what is inside takes its tone, or none (a card on a toned box).
        NoGutter {
            CompositionLocalProvider(LocalSurfaceTone provides look.tone) {
                Draw(child, wireOf(properties.get(Variant), Defaults.cardVariant), properties.bind(A2uiBasicCatalogV1.Card.AccessibilityProperty), look, modifier.testTag(g1Tag(name)))
            }
        }
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(childId: String, variant: CardVariant, accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?, look: CardLook, modifier: Modifier)

    companion object {
        val Variant = enumProperty("variant", wires<CardVariant>(), "The container's look: elevated, filled or outlined.")
        val Action = A2uiProperty.action("action", false, "The whole card is one button raising this.")
        val Padding = enumProperty("padding", wires<CardPadding>(), "The container's inner space: none, compact or default.")

        /** census-batch-8: with an `action`, as Button's `enabled`: anything but true disables it. */
        val Enabled = com.orchel.catalog.g2.G2Properties.enabled()
    }
}

/** A `Scaffold`'s children by id: [body] always, the rest when written (`top`, `floating` and `drawer`, catalog-range). */
class ScaffoldParts(
    val body: String,
    val bottom: String?,
    val navigation: String?,
    val top: String?,
    val floating: String?,
    val drawer: String? = null,
    /** sdk-style: the parts that draw their own look ([ScaffoldBare]). */
    val bare: ScaffoldBare = ScaffoldBare.NONE,
)

/**
 * `Scaffold` (parts `body`, `bottom`, `floating`), at the root only (`SCAFFOLD_NOT_ROOT`): a body that scrolls and
 * a bottom that stays below it ([ScaffoldLayout]). The surface doesn't scroll around one. `navigation`
 * (window-size) names a `NavigationBar`: a bottom bar below `bottom` at compact width, a navigation
 * rail at the start edge at medium and expanded, with the same `selected` path. `top` (catalog-range)
 * names a bar pinned above the body, `floating` a button in the bottom trailing corner over it, and
 * `drawer` a NavigationDrawer from the leading edge, opened by a TopAppBar's `menu` and the edge drag;
 * its open state is the scaffold's own (`com.orchel.catalog.g4.LocalScaffoldDrawer`).
 */
abstract class ScaffoldContract : A2uiComponent {
    final override val name = "Scaffold"
    final override val description = "The whole surface: a body that scrolls and a bottom that stays, above the keyboard and the system bars."
    final override val properties: List<A2uiProperty<*>> = listOf(BODY, BOTTOM, NAVIGATION, TOP, FLOATING, DRAWER, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val body = properties.get(BODY) ?: return
        val bottom = properties.get(BOTTOM)
        val navigation = properties.get(NAVIGATION)
        val top = properties.get(TOP)
        val drawnBody = observeA2uiComponentState(body)
        val bare = ScaffoldBare(
            body = drawnBody.styleOf() != null,
            column = (drawnBody as? A2uiComponentState.Success)?.component?.type == "Column",
            bottom = bottom != null && observeA2uiComponentState(bottom).styleOf() != null,
            navigation = navigation != null && (observeA2uiComponentState(navigation) as? A2uiComponentState.Success)?.component?.properties?.lookObject() != null,
            top = top != null && (observeA2uiComponentState(top) as? A2uiComponentState.Success)?.component?.properties?.lookObject() != null,
        )
        Draw(ScaffoldParts(body, bottom, navigation, top, properties.get(FLOATING), properties.get(DRAWER), bare), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(parts: ScaffoldParts, modifier: Modifier)

    private companion object {
        val TOP = A2uiProperty.componentId("top", false, "A TopAppBar or SearchBar above the body.")
        val FLOATING = A2uiProperty.componentId("floating", false, "A Button in the bottom trailing corner.")
        val DRAWER = A2uiProperty.componentId("drawer", false, "A NavigationDrawer.")
        val BODY = A2uiProperty.componentId("body", true, "The content, which scrolls when it is taller than the space left.")
        val BOTTOM = A2uiProperty.componentId("bottom", false, "What stays put below the body.")
        val NAVIGATION = A2uiProperty.componentId(
            "navigation",
            false,
            "A NavigationBar: at the bottom at compact width, a navigation rail at the start edge at medium and expanded.",
        )
    }
}

// -- Content --------------------------------------------------------------------------------------

/** `Text.step` (core-components): a step of the pack's type scale; [detail] names its part detail (`label2xl`). */
enum class TextStep(override val wire: String, val detail: String) : Wire {
    X2s("2xs", "2xs"), Xs("xs", "Xs"), Sm("sm", "Sm"), Base("base", "Base"), Lg("lg", "Lg"), Xl("xl", "Xl"),
    X2l("2xl", "2xl"), X3l("3xl", "3xl"), X4l("4xl", "4xl"), X5l("5xl", "5xl"), X6l("6xl", "6xl"),
}

/** `Text.tone` and `Icon.tone` (core-components): a text role, never a colour; [detail] names its part detail (`labelMuted`). */
enum class TextTone(override val wire: String, val detail: String) : Wire {
    Strong("strong", "Strong"), Sub("sub", "Sub"), Muted("muted", "Muted"), Brand("brand", "Brand"),
    Error("error", "Error"), Success("success", "Success"), Warning("warning", "Warning"),
}

/**
 * How a Text's style is chosen beyond its variant (core-components): a [step] of the scale, its
 * [emphasized] or [bold] weight, and a [tone]. Read as details of the recipe's `label` part:
 * `label<Step>[Emphasized|Bold]` (the step wins over the variant), then `label<Tone>`. [struck]
 * (catalog-range) draws a line through the text and reads it out as deleted. [bold]
 * (type-step-styles) wins over [emphasized] and draws `label<Step>Bold` where the recipe holds it,
 * else `label<Step>Emphasized`, so a pack without a bold weight draws a bold text as an emphasized one.
 */
class TextLook(val step: TextStep?, val emphasized: Boolean, val tone: TextTone?, val struck: Boolean = false, val bold: Boolean = false) {
    /** The details [Recipe.part] reads after [part] in [recipe], in order; `labelStruck` last (catalog-range). */
    fun details(recipe: Recipe, part: String = "label"): Array<String> =
        arrayOf(stepDetail(recipe, part), tone?.detail.orEmpty(), if (struck) "Struck" else "")

    private fun stepDetail(recipe: Recipe, part: String): String {
        val step = step ?: return ""
        if (bold && recipe.holds(part + step.detail + "Bold")) return step.detail + "Bold"
        return step.detail + if (bold || emphasized) "Emphasized" else ""
    }

    companion object {
        val PLAIN = TextLook(null, false, null)
    }
}

/**
 * `Text` (part `label`): A2UI's Text (text, variant, accessibility, weight) with the catalog's
 * `maxLines` (1 to 10), and `step`, `emphasized`, `bold` (type-step-styles) and `tone` (core-components, [TextLook]). A clamped
 * text ends in an ellipsis and keeps its full text as its accessible name (contract floor
 * `textScale.overflow: truncateWithFullTextInName`).
 */
abstract class TextContract : A2uiComponent {
    final override val name = "Text"
    override val description = "Text in the variant's style; h1 to h5 are headings."
    override val properties: List<A2uiProperty<*>>
        get() = listOf(
            A2uiBasicCatalogV1.Text.AccessibilityProperty, Weight, A2uiBasicCatalogV1.Text.TextProperty,
            A2uiBasicCatalogV1.Text.VariantProperty, MaxLines, Step, Emphasized, Bold, Tone, Struck, Expandable,
        )

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean =
        properties.bind(A2uiBasicCatalogV1.Text.TextProperty) != null

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val text = properties.bind(A2uiBasicCatalogV1.Text.TextProperty) ?: return
        // Said by the looked control it is drawn in (a button's label), on the control's own node.
        com.orchel.catalog.style.SaysWords(spokenName(properties.bind(A2uiBasicCatalogV1.Text.AccessibilityProperty), text) ?: text)
        // sdk-style: a styled Text is its style's type in a box exactly lines x line height; nothing from variant, step, tone or the recipe.
        properties.styleObject()?.let { style ->
            val spoken = spokenName(properties.bind(A2uiBasicCatalogV1.Text.AccessibilityProperty), text)
            // census-batch-1: `maxLines` beside a style cuts the text to its lines with an ellipsis.
            return StyledText(text, style, properties.get(Struck) == true, spoken, modifier.testTag(g1Tag(name)), properties.get(MaxLines)?.toInt()?.coerceIn(1, 10))
        }
        Draw(
            text = text,
            variant = properties.get(A2uiBasicCatalogV1.Text.VariantProperty) ?: Defaults.textVariant,
            maxLines = properties.get(MaxLines)?.toInt()?.coerceIn(1, 10),
            accessibility = properties.bind(A2uiBasicCatalogV1.Text.AccessibilityProperty),
            look = TextLook(
                step = properties.get(Step)?.let { wireOrNull<TextStep>(it) },
                emphasized = properties.get(Emphasized) ?: false,
                tone = properties.get(Tone)?.let { wireOrNull<TextTone>(it) },
                struck = properties.get(Struck) == true,
                bold = properties.get(Bold) == true,
            ),
            modifier = modifier,
            expandable = properties.get(Expandable) == true,
        )
    }

    /**
     * [maxLines] null: as many lines as the text takes. [look] is read over the variant's style.
     * [expandable] (catalog-range): with [maxLines], a More and Less control below a text that
     * overflows them ([Expandable]).
     */
    @Composable
    abstract fun A2uiComponentScope.Draw(
        text: String,
        variant: A2uiBasicCatalogV1.Text.Variant,
        maxLines: Int?,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        look: TextLook,
        modifier: Modifier,
        expandable: Boolean,
    )

    companion object {
        val MaxLines = A2uiProperty.number("maxLines", false, "At most this many lines, 1 to 10; the rest is cut with an ellipsis.")
        val Step = enumProperty("step", wires<TextStep>(), "A step of the pack's type scale; it wins over the variant.")
        val Emphasized = A2uiProperty.boolean("emphasized", false, "The step's emphasized weight; read with step only.")
        val Bold = A2uiProperty.boolean("bold", false, "The step's bold weight, heavier than emphasized; wins over emphasized; read with step only.")
        val Tone = enumProperty("tone", wires<TextTone>(), "A text role: strong, sub, muted, brand, error, success or warning.")
        val Struck = A2uiProperty.boolean("struck", false, "A line through the text, read out as deleted.")
        val Expandable = A2uiProperty.boolean("expandable", false, "With maxLines, a More and Less control.")

        /** `h1` to `h5`, which announce as headings whatever space a pack gives them. */
        fun isHeading(variant: A2uiBasicCatalogV1.Text.Variant): Boolean = when (variant) {
            A2uiBasicCatalogV1.Text.Variant.H1, A2uiBasicCatalogV1.Text.Variant.H2, A2uiBasicCatalogV1.Text.Variant.H3,
            A2uiBasicCatalogV1.Text.Variant.H4, A2uiBasicCatalogV1.Text.Variant.H5 -> true
            A2uiBasicCatalogV1.Text.Variant.Caption, A2uiBasicCatalogV1.Text.Variant.Body -> false
        }

        /** A2UI's attributes on a text, as Material's A2UI text reads them: label, text and description without repeats; null when neither is set. */
        fun spokenName(attributes: A2uiBasicCatalogV1.AccessibilityAttributes?, text: String): String? {
            val label = attributes?.label?.takeIf { it.isNotBlank() }
            val description = attributes?.description?.takeIf { it.isNotBlank() }
            if (label == null && description == null) return null
            return buildList {
                if (label != null) add(label)
                if (text.isNotBlank() && !text.equals(label, ignoreCase = true)) add(text)
                if (description != null && !description.equals(text, ignoreCase = true) && !description.equals(label, ignoreCase = true)) add(description)
            }.joinToString(" - ")
        }
    }
}

/** `Icon.size` and `Avatar.size` (core-components adds `xsmall` and `xlarge`); [detail] names the size's part detail (`glyphXsmall`). */
enum class G1Size(override val wire: String, val detail: String) : Wire {
    XSmall("xsmall", "Xsmall"), Small("small", "Small"), Medium("medium", "Medium"), Large("large", "Large"), XLarge("xlarge", "Xlarge"),
}

/**
 * What an Icon draws (catalog-range): a catalog [name] in the pack's set, its [filled] form where the
 * set has one; or the app's own glyph, an `orchel-asset://` [asset] compiled into the app, in place
 * of a name. Exactly one is set.
 */
class IconGlyph(val name: String?, val asset: String?, val filled: Boolean)

/**
 * `Icon` (part `glyph`): an icon of the project's set by its own name, drawn from the
 * release's icons part (sdk-icons-from-data; nothing compiled in) at the size step the pack's recipe holds
 * (`glyph<Size>`), tinted with its `tone` (`glyph<Tone>`) or else the content colour. With a
 * `description` it is an image named by it; without one it is decorative and hidden. catalog-range:
 * `filled` takes the icon's filled partner where the release carries one, else its line form, and `asset` draws the app's own glyph at the
 * icon's size, tinted only when a `tone` is given. On a toned surface the glyph takes the tone's
 * content colour, as text does.
 */
abstract class IconContract : A2uiComponent {
    final override val name = "Icon"
    override val description = "A named icon from the catalog's set, or the app's own glyph; decorative unless it has a description."
    override val properties: List<A2uiProperty<*>> get() = listOf(Name, Description, Size, Tone, Filled, Asset, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val icon = properties.get(Name)?.takeIf(BaseProfile::isIconName)
        val asset = properties.get(Asset)?.takeIf { icon == null && it.startsWith(ORCHEL_ASSET) }
        if (icon == null && asset == null) return
        val description = properties.bind(Description)?.takeIf { it.isNotBlank() }
        // Said by the looked control it is drawn in (an icon button's name), on the control's own node.
        com.orchel.catalog.style.SaysWords(description, described = true)
        // sdk-style: a styled Icon is the glyph in its style's square and colour.
        properties.styleObject()?.let { return StyledIcon(icon, asset, properties.get(Filled) == true, description, it, modifier.testTag(g1Tag(name))) }
        val tone = properties.get(Tone)?.let { wireOrNull<TextTone>(it) }
        Draw(IconGlyph(icon, asset, properties.get(Filled) == true), description, wireOf(properties.get(Size), Defaults.iconSize), tone, modifier.testTag(g1Tag(name)))
    }

    /**
     * [glyph]'s name is a catalog name; the drawer takes it from the pack's set at the size it draws
     * ([com.orchel.catalog.icons.catalogIcon]). Its asset is drawn through the shared media loader
     * (assets only, [com.orchel.catalog.media.rememberMediaImage]).
     */
    @Composable
    abstract fun A2uiComponentScope.Draw(glyph: IconGlyph, description: String?, size: G1Size, tone: TextTone?, modifier: Modifier)

    companion object {
        private const val ORCHEL_ASSET = "orchel-asset://"

        // catalog-range: one of name and asset (PROPERTY_ONE_OF, the validator's), so neither is required here.
        val Name = A2uiProperty.string("name", false, "The icon, by its catalog name; exactly one of name and asset.")
        val Description = A2uiProperty.dynamicString("description", false, "What the icon means; absent, it is decorative.")
        val Size = enumProperty("size", wires<G1Size>(), "xsmall, small, medium, large or xlarge.")
        val Tone = enumProperty("tone", wires<TextTone>(), "The text role the glyph takes; absent, the colour of the text beside it.")
        val Filled = A2uiProperty.boolean("filled", false, "The filled form where the icon set has one.")
        val Asset = A2uiProperty.string("asset", false, "The app's own glyph, an orchel-asset:// name, in place of name.")
    }
}

/** `Image.variant`'s frame from its recipe's `image` part: its size, and the full width when it holds no width (`header`). */
fun Modifier.imageFrame(part: PartStyle): Modifier =
    // A size the variant gives is the picture's own: a stretching Row or Column leaves it so (renderer-parity).
    ownSize(width = part.width != Dp.Unspecified, height = part.height != Dp.Unspecified)
        .then(if (part.width == Dp.Unspecified) Modifier.fillMaxWidth() else Modifier).size(part.width, part.height)

/** The contract state where a picture's loading stands (Image, Avatar): a refused or unknown source is `failed`. */
val MediaImage.Status.recipeState: String
    get() = when (this) {
        MediaImage.Status.LOADING -> "loading"
        MediaImage.Status.LOADED -> "loaded"
        MediaImage.Status.FAILED, MediaImage.Status.REFUSED -> "failed"
    }

/** `Image.fit` as a content scale (A2UI's default fit when absent); `fill` stretches, as A2UI defines it. */
fun contentScaleOf(fit: A2uiBasicCatalogV1.Image.Fit): ContentScale = when (fit) {
    A2uiBasicCatalogV1.Image.Fit.Cover -> ContentScale.Crop
    A2uiBasicCatalogV1.Image.Fit.Contain -> ContentScale.Fit
    A2uiBasicCatalogV1.Image.Fit.None -> ContentScale.None
    A2uiBasicCatalogV1.Image.Fit.ScaleDown -> ContentScale.Inside
    A2uiBasicCatalogV1.Image.Fit.Fill -> ContentScale.FillBounds
}

/**
 * An Avatar's catalog-range marks: [ring] round the picture in the brand colour or a status family's
 * (the recipe's `ring<Brand>`, `ring<Family>`), and [status], a dot on its bottom end edge in the
 * family's colour (`status<Family>`) whose name is read out as the avatar's state.
 */
class AvatarMarks(val ring: String?, val status: StatusFamily?, val colors: AvatarColors? = null) {
    /**
     * catalog-reach `tone`: the frame [part] in the tone's fill (or, for `auto`, its palette entry's,
     * reach-fit) and its initials or symbol [label] in its content colour; as they are with no tone (`neutral`).
     */
    fun frame(part: PartStyle): PartStyle = colors?.let { part.recoloured(background = it.fill, sources = mapOf("background" to it.fillSource)) } ?: part

    /** See [frame]. */
    fun initials(part: PartStyle): PartStyle = colors?.let { part.recoloured(content = it.content, sources = mapOf("content" to it.contentSource)) } ?: part

    /** The `ring` part's detail: `Brand` or the family's. */
    val ringDetail: String? get() = ring?.let { wire -> if (wire == "brand") "Brand" else StatusFamily.of(wire)?.detail }

    /** What the avatar's state reads: the status family's name. */
    val spokenStatus: String? get() = status?.wire?.replaceFirstChar { it.uppercase() }

    companion object {
        val NONE = AvatarMarks(null, null)
    }
}

/**
 * `Avatar` (parts `container`, `image`, `initials`): a round frame of the pack's size step with the
 * picture from an asset (`url`, assets only), or the initials drawn locally while it loads, when it
 * fails or when there is none. Named by its description, else decorative. catalog-range: `ring` and
 * `status` ([AvatarMarks]).
 */
abstract class AvatarContract : A2uiComponent {
    final override val name = "Avatar"
    override val description = "A round picture of a person or thing from an asset, or its initials."
    override val properties: List<A2uiProperty<*>> get() = listOf(Url, Initials, Description, Size, Ring, Status, Tone, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val initials = properties.bind(Initials)?.trim()?.take(3)?.takeIf { it.isNotEmpty() }
        val url = pictureOf(properties)
        // Said by the looked control it is drawn in (an account button's name), on the control's own node.
        com.orchel.catalog.style.SaysWords(properties.bind(Description)?.takeIf { it.isNotBlank() }, described = true)
        // census-batch-8: a looked avatar is drawn by its look under every drawer set.
        properties.lookObject()?.let { raw ->
            val marks = AvatarMarks(properties.get(Ring), StatusFamily.of(properties.get(Status)), avatarColors(properties.get(Tone), initials))
            return com.orchel.catalog.style.LookAvatar(url, initials, properties.bind(Description)?.takeIf { it.isNotBlank() }, marks, raw, modifier.testTag(g1Tag(name)))
        }
        Draw(
            url = url,
            initials = initials,
            description = properties.bind(Description)?.takeIf { it.isNotBlank() },
            size = wireOf(properties.get(Size), G1Size.Medium),
            // catalog-reach `tone`: a surface tone, or `auto`'s entry of the pack's avatar palette picked from
            // the initials (reach-fit; the core's [AvatarTones.index], shared with iOS).
            marks = AvatarMarks(properties.get(Ring), StatusFamily.of(properties.get(Status)), avatarColors(properties.get(Tone), initials)),
            modifier = modifier.testTag(g1Tag(name)),
        )
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(url: String?, initials: String?, description: String?, size: G1Size, marks: AvatarMarks, modifier: Modifier)

    /**
     * The picture's source (proof-lists, base@14): absent, none; given, written or bound (a List row's
     * own picture), an `orchel-asset://` name or a file the backend sent (app-files), and anything else or a path that holds nothing the empty
     * source, which the media loader refuses: the initials, as a picture that fails.
     */
    @Composable
    private fun A2uiComponentScope.pictureOf(properties: A2uiComponentProperties): String? {
        if (!properties.contains(Url)) return null
        return properties.bind(Url)?.takeIf { it.startsWith(ORCHEL_ASSET) || StoredFiles.idOf(it) != null }.orEmpty()
    }

    companion object {
        private const val ORCHEL_ASSET = "orchel-asset://"

        val Url = A2uiProperty.dynamicString("url", false, "The picture: an orchel-asset:// name compiled into the app, written or bound.")
        val Initials = A2uiProperty.dynamicString("initials", false, "Up to three letters drawn when there is no picture.")
        val Description = A2uiProperty.dynamicString("description", false, "Who or what the avatar shows; absent, it is decorative.")
        val Size = enumProperty("size", wires<G1Size>(), "xsmall, small, medium, large or xlarge.")
        val Ring = enumProperty("ring", listOf("brand") + wires<StatusFamily>(), "A ring round the picture, in the brand colour or a status family's.")
        val Status = enumProperty("status", wires<StatusFamily>(), "A dot on the avatar's edge in the family's colour, its name read out.")
        val Tone = enumProperty("tone", listOf(AvatarTones.NEUTRAL, AvatarTones.AUTO) + AvatarTones.EXPLICIT, "The circle in a surface tone's fill; auto draws an entry of the pack's avatar palette picked from the initials.")
    }
}

/**
 * The colours an Avatar of [tone] with [initials] draws in: for `auto`, the pack's avatar palette entry
 * the initials pick (reach-fit); for an explicit surface tone, that tone's fill and content; null for
 * `neutral`, absent or a name the pack lacks (the avatar's own recipe colours).
 */
@Composable
@ReadOnlyComposable
fun avatarColors(tone: String?, initials: String?): AvatarColors? {
    if (tone == AvatarTones.AUTO) return LocalRecipes.current.avatarColors(initials)
    val name = AvatarTones.surfaceTone(tone) ?: return null
    val colors = surfaceTone(name) ?: return null
    return AvatarColors(colors.fill, colors.content, "tones.$name.fill", "tones.$name.content")
}

/**
 * An Avatar with its [marks] (catalog-range), for every pack: [avatar] drawn with a ring outside its
 * frame in [ring]'s border (a gap of half the ring's width between), and the status dot in [status]'s
 * size, fill and edge at the frame's bottom end corner, over it. [modifier] is the whole's.
 */
@Composable
fun MarkedAvatar(marks: AvatarMarks, ring: PartStyle?, status: PartStyle?, shape: Shape, modifier: Modifier, avatar: @Composable (Modifier) -> Unit) {
    val ringed = if (ring != null && ring.hasBorder) Modifier.drawBehind {
        val width = ring.borderWidth.toPx()
        val outline = shape.createOutline(androidx.compose.ui.geometry.Size(size.width + 2 * width, size.height + 2 * width), layoutDirection, this)
        translate(-width, -width) { drawOutline(outline, ring.border, style = androidx.compose.ui.graphics.drawscope.Stroke(width)) }
    } else Modifier
    if (marks.status == null || status == null) return avatar(modifier.then(ringed))
    Box(modifier) {
        avatar(ringed)
        Box(Modifier.align(Alignment.BottomEnd).size(status.width, status.height).partSurface(status))
    }
}

/** `Badge.variant`. */
enum class BadgeVariant(override val wire: String) : Wire {
    Dot("dot"), Count("count"), Label("label"),

    /** catalog-range: an icon and a few words on the tone's fill, at the pack's tag size (`badgeTag`). */
    Tag("tag"),
}

/**
 * A status family (core-components): `Badge.tone`, `Banner.tone` and `Toast.tone` take the pack's ten.
 * [detail] names the family's part detail (`badgeFeature`, `haloWarning`).
 */
enum class StatusFamily(override val wire: String, val detail: String) : Wire {
    Neutral("neutral", "Neutral"), Info("info", "Info"), Error("error", "Error"), Warning("warning", "Warning"), Away("away", "Away"),
    Success("success", "Success"), Feature("feature", "Feature"), Verified("verified", "Verified"), Highlighted("highlighted", "Highlighted"), Stable("stable", "Stable"),
    ;

    companion object {
        /** The family [wire] names; null when absent or unknown. */
        fun of(wire: String?): StatusFamily? = entries.firstOrNull { it.wire == wire }
    }
}

/** `Badge.tone`: a status family. */
typealias BadgeTone = StatusFamily

/**
 * A Badge's anchor on its child: one node of the child's name and the badge's words. An unlabelled dot
 * adds no words, so the child is left as it is: a merge there would be a screen-reader stop with
 * nothing to say when the child is decorative (Android's accessibility audit, a11y-audits).
 */
fun Modifier.badgeAnchor(spec: BadgeSpec): Modifier =
    if (spec.spoken != null) semantics(mergeDescendants = true) {} else this

/** `Badge.style` (core-components): `soft` (the family's container) or `solid` (its fill). */
enum class BadgeStyle(override val wire: String) : Wire {
    Soft("soft"), Solid("solid"),
}

/**
 * A Badge as drawn: what it shows ([shown], null for a dot) and what it adds to its anchor's name
 * ([spoken], null for an unlabelled dot). A count over 999 shows `999+` and is spoken in full.
 */
class BadgeSpec(
    val child: String?,
    val variant: BadgeVariant,
    val tone: BadgeTone,
    val shown: String?,
    val spoken: String?,
    val style: BadgeStyle = BadgeStyle.Soft,
    /** A tag's glyph before its text (catalog-range), a catalog icon name; null for none and on every other variant. */
    val icon: String? = null,
) {
    /** The details the drawer reads after `badge`: `badgeTag` for a tag, `badge<Family>`, then `badge<Family>Solid` when solid. */
    val details: Array<String>
        get() = arrayOf(if (variant == BadgeVariant.Tag) "Tag" else "", tone.detail, if (style == BadgeStyle.Solid) tone.detail + "Solid" else "")

    /**
     * The badge [part] where it is drawn (catalog-reach fix 1): a soft badge with text (a count, label or
     * tag; not a dot) on a toned surface takes the tone's `control` fill and `controlContent`; as it is otherwise.
     */
    @Composable
    @ReadOnlyComposable
    fun toned(part: PartStyle): PartStyle {
        if (style != BadgeStyle.Soft || variant == BadgeVariant.Dot) return part
        val colors = com.orchel.catalog.g2.controlColors() ?: return part
        return part.recoloured(background = colors.fill, content = colors.content, tone = colors.tone)
    }
}

/**
 * `Badge` (parts `anchor`, `badge`): a toned dot, count or label, alone or on its `child`. On a
 * child, the count or label is merged into the child's name (the child's name, then the badge);
 * alone, it is text. The variant is `count` when a count is given, else `label` when a text is,
 * else `dot`, unless written. A `tag` (catalog-range) is an `icon` and its text in the tone, at the
 * pack's tag size, spoken as its text.
 */
abstract class BadgeContract : A2uiComponent {
    final override val name = "Badge"
    override val description = "A small toned dot, count or label, alone or on its child."
    override val properties: List<A2uiProperty<*>> get() = listOf(Child, Text, Count, Variant, Tone, Style, Icon, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val text = properties.bind(Text)?.takeIf { it.isNotBlank() }
        val count = properties.bind(Count)?.whole()?.coerceAtLeast(0)
        val inferred = when {
            count != null -> BadgeVariant.Count
            text != null -> BadgeVariant.Label
            else -> BadgeVariant.Dot
        }
        val variant = wireOf(properties.get(Variant), inferred)
        val (shown, spoken) = when (variant) {
            BadgeVariant.Count -> (count ?: 0).let { (if (it > 999) "999+" else "$it") to "$it" }
            BadgeVariant.Label, BadgeVariant.Tag -> (text ?: "") to text
            BadgeVariant.Dot -> null to text
        }
        val icon = properties.get(Icon)?.takeIf { variant == BadgeVariant.Tag && BaseProfile.isIconName(it) }
        val spec = BadgeSpec(properties.get(Child), variant, wireOf(properties.bind(Tone), BadgeTone.Neutral), shown, spoken, wireOf(properties.get(Style), BadgeStyle.Soft), icon)
        // census-batch-5: a looked badge draws its look under every drawer set, whatever its variant.
        properties.lookObject()?.let { return LookBadge(spec, it, modifier.testTag(g1Tag(name))) }
        Draw(spec, modifier.testTag(g1Tag(name)))
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(spec: BadgeSpec, modifier: Modifier)

    companion object {
        val Child = A2uiProperty.componentId("child", false, "The component the badge sits on; absent, the badge stands alone.")
        val Text = A2uiProperty.dynamicString("text", false, "The label, up to 24 characters.")
        val Count = A2uiProperty.dynamicNumber("count", false, "The count, 0 to 9999.")
        val Variant = enumProperty("variant", wires<BadgeVariant>(), "dot, count, label or tag.")
        /** catalog-range: a literal family or a path to one (the validator holds a bound value to a string). */
        val Tone = A2uiProperty.dynamicString("tone", false, "A status family: neutral, info, error, warning, away, success, feature, verified, highlighted or stable; or a path to one.")
        val Style = enumProperty("style", wires<BadgeStyle>(), "soft (the family's container) or solid (its fill).")
        val Icon = A2uiProperty.string("icon", false, "The glyph before a tag's text; only with tag.")
    }
}

/** `Skeleton.shape`. */
enum class SkeletonShape(override val wire: String) : Wire {
    Text("text"), Rect("rect"), Circle("circle"),
}

/**
 * `Skeleton` (part `placeholder`): a placeholder shape or lines of text (`lines`, 1 to 6) that shimmer,
 * statically when motion is reduced. Decorative: hidden from accessibility (the container it stands
 * in for carries the one polite "loading").
 */
abstract class SkeletonContract : A2uiComponent {
    final override val name = "Skeleton"
    override val description = "A shimmering placeholder shape or lines of text while content loads."
    override val properties: List<A2uiProperty<*>> get() = listOf(Shape, Lines, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val shape = wireOf(properties.get(Shape), SkeletonShape.Text)
        val lines = if (shape == SkeletonShape.Text) properties.get(Lines)?.toInt()?.coerceIn(1, 6) ?: 1 else 1
        // census-batch-6: a looked placeholder draws its look under every drawer set, shimmering as the pack's.
        properties.lookObject()?.let { return com.orchel.catalog.style.LookSkeleton(shape, lines, it, modifier.testTag(g1Tag(name))) }
        Draw(shape, lines, modifier.testTag(g1Tag(name)))
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(shape: SkeletonShape, lines: Int, modifier: Modifier)

    companion object {
        val Shape = enumProperty("shape", wires<SkeletonShape>(), "text, rect or circle.")
        val Lines = A2uiProperty.number("lines", false, "Lines of a text skeleton, 1 to 6.")
    }
}

/**
 * A ListItem as drawn: its texts, its leading and trailing children by id, [onClick] when it has an
 * action (the row is then one tap target with a merged name), and [trailingAction], the trailing
 * Button's own action offered as a custom action of the row (contract `customActions`).
 */
class ListItemSpec(
    val headline: String,
    val supporting: String?,
    val overline: String?,
    val leading: String?,
    val trailing: String?,
    val onClick: (() -> Unit)?,
    val trailingAction: Pair<String, () -> Unit>?,
    /**
     * The item whose surface is open in the detail pane beside this list (canonical-layouts), or whose
     * `selected` is true (catalog-range): it reads as selected and each pack draws the recipe's
     * `selected` state.
     */
    val selected: Boolean = false,
    /**
     * The gutter in effect where the row is drawn (design-foundations; brief section 5, rule 2): more
     * than 0 on a surface, 0 inside a container (a Card, a sheet), where the container's inset rules.
     * On a surface the drawer set decides the anatomy: the `orchel` drawers draw a rounded cell on the
     * gutter that takes its own inset and holds its press highlight; Material's bleed the row through
     * the gutter to the screen's edge with its text on the gutter, as Material's rows are.
     */
    val gutter: Dp = 0.dp,
    /** A leading glyph drawn in a tile (core-components); [leading] wins when both are given. */
    val icon: String? = null,
    /** A trailing chevron (core-components); [trailing] wins when both are given. */
    val chevron: Boolean = false,
    /** The most lines the headline takes (catalog-range, 1 to 3); null for as many as it needs. */
    val headlineLines: Int? = null,
    /** The most lines the supporting text takes (catalog-range, 1 to 4); null for as many as it needs. */
    val supportingLines: Int? = null,
    /** The actions a swipe reveals (catalog-range); null for none. */
    val swipe: SwipeSpec? = null,
    /**
     * census-batch-4 `enabled`: false, the row takes no press and raises nothing (its action, its
     * trailing control's custom action and its swipe actions are left out), is announced disabled and
     * is drawn at the pack's disabled opacity (a looked row, its look's `disabled` partner).
     */
    val enabled: Boolean = true,
) {
    /** This row with no action, as a pack draws it disabled (census-batch-4): nothing to press. */
    fun copyDisabled(): ListItemSpec = ListItemSpec(
        headline, supporting, overline, leading, trailing, null, null, selected, gutter, icon, chevron, headlineLines, supportingLines, null, enabled = false,
    )

    /**
     * The row's custom accessibility actions: the trailing Button's, then each swipe action (catalog-range),
     * in one list, since a node keeps the last list it is given.
     */
    val customActions: List<androidx.compose.ui.semantics.CustomAccessibilityAction>
        get() = listOfNotNull(trailingAction?.let { (label, action) -> androidx.compose.ui.semantics.CustomAccessibilityAction(label) { action(); true } }) +
            swipe?.customActions.orEmpty()
}

/**
 * [this] split into its semantics (the `semantics` elements: a trigger's expand, collapse, long click
 * and "Show menu" action, the selected mark, the test tag) and the rest (layout, parent data, focus,
 * pointer input), in order. A row whose drawer draws its node inside a wrapper (Material's `ListItem`
 * merges its texts on its own node, inside the box that bleeds it) puts the rest on the wrapper and the
 * semantics on that node, so a screen reader meets one row carrying its text and every action.
 */
fun Modifier.splitSemantics(): Pair<Modifier, Modifier> =
    foldIn(Pair<Modifier, Modifier>(Modifier, Modifier)) { (semantics, rest), element ->
        if (element is androidx.compose.ui.semantics.SemanticsModifier) semantics.then(element) to rest else semantics to rest.then(element)
    }

/**
 * `ListItem` (parts `container`, `leading`, `overline`, `headline`, `supporting`, `trailing`): a row
 * at least the interactive size tall. With an `action` it is one tap target (Enter and Space too)
 * whose name merges its texts; the action is bound in the item's data context as a Button's is.
 * catalog-range: `selected` (the recipe's `selected` state, read out as selected), `headlineLines` and
 * `supportingLines` (the texts clamped with an ellipsis, their full text still the row's name) and
 * `swipe` ([SwipeSpec]: revealed by a swipe, each also a custom accessibility action and an entry of
 * a long-press menu; a full swipe raises the edge's outermost action).
 */
abstract class ListItemContract : A2uiComponent {
    final override val name = "ListItem"
    override val description = "A row of a headline, optional overline and supporting text, leading and trailing parts, and an optional action."
    override val properties: List<A2uiProperty<*>>
        get() = listOf(Headline, Supporting, Overline, Leading, Trailing, Action, Icon, Chevron, Selected, HeadlineLines, SupportingLines, SwipeSpec.Property, Enabled, Weight)

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean = properties.bind(Headline) != null

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val headline = properties.bind(Headline) ?: return
        // A2UI's `get` throws for an absent property the Button declares required, so ask first.
        val action = if (properties.contains(Action)) boundButtonAction(properties) else null
        val current by rememberUpdatedState(action)
        val scope = this
        val trailing = properties.get(Trailing)
        // The row is selected when it is the destination open beside the list (canonical-layouts) or its
        // `selected` says so (catalog-range); each pack draws the recipe's `selected` state.
        val selected = LocalNavigationSelection.current.selects(action) || (properties.contains(Selected) && properties.bind(Selected) == true)
        val tint = if (!selected) Modifier else Modifier.semantics { this.selected = true }
        // The gutter the row is drawn in (design-foundations): the drawer set decides cell or bleed.
        val gutter = LocalGutter.current
        // census-batch-4 `enabled`: anything but true disables; a disabled row raises nothing.
        val enabled = takesInput(properties, Enabled)
        val live by rememberUpdatedState(enabled)
        val spec = ListItemSpec(
            headline = headline,
            supporting = properties.bind(Supporting)?.takeIf { it.isNotBlank() },
            overline = properties.bind(Overline)?.takeIf { it.isNotBlank() },
            leading = properties.get(Leading),
            trailing = trailing,
            onClick = if (action != null) ({ if (live) current?.let(scope::dispatchAction) }) else null,
            trailingAction = trailing?.let { trailingButtonAction(it) }?.takeIf { enabled },
            selected = selected,
            gutter = gutter,
            icon = properties.get(Icon)?.takeIf { properties.get(Leading) == null && BaseProfile.isIconName(it) },
            chevron = trailing == null && properties.get(Chevron) == true,
            headlineLines = properties.get(HeadlineLines)?.toInt()?.coerceIn(1, 3),
            supportingLines = properties.get(SupportingLines)?.toInt()?.coerceIn(1, 4),
            swipe = SwipeSpec.of(scope, properties)?.takeIf { enabled },
            enabled = enabled,
        )
        val marked = modifier.testTag(g1Tag(name)).then(tint)
        val look = properties.lookObject()
        val faded = LocalOrchelTokens.current.opacity.disabled
        // census-batch-4: a disabled row disables what it holds (its leading and trailing controls take no
        // input and are announced disabled), as the platforms' own disabled rows do.
        androidx.compose.runtime.CompositionLocalProvider(com.orchel.catalog.g2.LocalHeldEnabled provides enabled) {
            when {
                // census-batch-4: a looked row draws its look under every drawer set, its swipe in the pack's own drawing.
                look != null -> LookListItem(spec, look, marked) { swipe, shape, outer, cell -> Swiped(swipe, shape, outer, cell) }
                enabled -> Draw(spec, marked)
                // Disabled under a pack: no press (its action left out), announced disabled, at the pack's
                // disabled opacity, drawn as one group so nothing it draws past its bounds is clipped.
                else -> Draw(spec.copyDisabled(), marked.semantics { disabled() }.lookOpacity(faded))
            }
        }
    }

    /**
     * census-batch-4: the pack's own swipe drawing round a looked row ([cell], given the modifier the
     * row's node takes and the long press that opens the pack's menu of the actions), clipped to
     * [shape]. A pack with no swipe of its own draws the row unswiped.
     */
    @Composable
    open fun A2uiComponentScope.Swiped(swipe: SwipeSpec, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, cell: @Composable (Modifier, (() -> Unit)?) -> Unit) {
        cell(modifier, null)
    }

    @Composable
    abstract fun A2uiComponentScope.Draw(spec: ListItemSpec, modifier: Modifier)

    /** The trailing child's own action when it is a Button with one, labelled by its accessibility label or "More". */
    @Composable
    private fun A2uiComponentScope.trailingButtonAction(id: String): Pair<String, () -> Unit>? {
        val component = (observeA2uiComponentState(id) as? A2uiComponentState.Success)?.component
        if (component?.type != "Button") return null
        val action = boundButtonAction(component.properties) ?: return null
        val label = component.properties.bind(A2uiBasicCatalogV1.Button.AccessibilityProperty)?.label?.takeIf { it.isNotBlank() } ?: "More"
        val current by rememberUpdatedState(action)
        val scope = this
        return label to { scope.dispatchAction(current) }
    }

    companion object {
        val Headline = A2uiProperty.dynamicString("headline", true, "The primary text.")
        val Supporting = A2uiProperty.dynamicString("supporting", false, "Secondary text under the headline.")
        val Overline = A2uiProperty.dynamicString("overline", false, "A small line above the headline.")
        val Leading = A2uiProperty.componentId("leading", false, "A leading icon, avatar or image, by id.")
        val Trailing = A2uiProperty.componentId("trailing", false, "A trailing control or meta text, by id.")
        val Action = A2uiProperty.action("action", false, "What tapping the row does.")
        val Icon = A2uiProperty.string("icon", false, "A leading glyph in a tile; leading wins when both are given.")
        val Chevron = A2uiProperty.boolean("chevron", false, "A trailing chevron; trailing wins when both are given.")
        val Selected = A2uiProperty.dynamicBoolean("selected", false, "The selected state, read out as selected.")
        val HeadlineLines = A2uiProperty.number("headlineLines", false, "The most lines the headline takes, 1 to 3.")
        val SupportingLines = A2uiProperty.number("supportingLines", false, "The most lines the supporting text takes, 1 to 4.")
        val Enabled = com.orchel.catalog.g2.G2Properties.enabled()
    }
}

/**
 * `Divider.label` (core-components): a short label in the middle of a horizontal rule ("or"); a
 * vertical rule draws none. AndroidX's typed Divider has no `label`, so each pack's Divider declares
 * it ([properties]) and reads it around the typed content ([Local]), as Row reads `spacing`.
 */
object DividerLabel {
    val Property = A2uiProperty.string("label", false, "A short label in the middle of a horizontal rule; a vertical rule draws none.")

    /** [declared] with `label` added. */
    fun properties(declared: List<A2uiProperty<*>>): List<A2uiProperty<*>> = declared.filterNot { it.key == Property.key } + Property

    /** The label of the Divider being drawn; null for none. */
    val Local = compositionLocalOf<String?> { null }

    /** A typed Divider's content with its `label` and `inset` provided. */
    @Composable
    fun A2uiComponentScope.Provide(divider: A2uiBasicCatalogV1.Divider, properties: A2uiComponentProperties, modifier: Modifier) {
        val axis = properties.get(A2uiBasicCatalogV1.Divider.AxisProperty) ?: A2uiBasicCatalogV1.Divider.Axis.Default
        val accessibility = properties.bind(A2uiBasicCatalogV1.Divider.AccessibilityProperty)
        val label = properties.get(Property)?.trim()?.takeIf { it.isNotEmpty() && axis == A2uiBasicCatalogV1.Divider.Axis.Horizontal }
        val inset = wireOf(properties.get(DividerInset.Property), DividerInset.None)
        CompositionLocalProvider(Local provides label, DividerInset.Local provides inset) { with(divider) { TypedContent(axis, accessibility, modifier) } }
    }
}

/**
 * `Divider.inset` (catalog-range): where a horizontal rule stops short, at the page margin: at its
 * start, or at both ends; [detail] names the `line` part's detail whose `paddingX` is the margin
 * (`lineInsetStart`). Declared by each pack's Divider beside `label` ([properties]) and read around
 * the typed content ([Local]). A vertical rule ignores it.
 */
enum class DividerInset(override val wire: String, val detail: String) : Wire {
    None("none", ""), Start("start", "InsetStart"), Both("both", "InsetBoth");

    companion object {
        val Property = A2uiProperty.stringEnum("inset", entries.map { it.wire }, false, "Where the line stops short, at the page margin: none, start or both.")

        /** [declared] with `label` and `inset` added. */
        fun properties(declared: List<A2uiProperty<*>>): List<A2uiProperty<*>> = DividerLabel.properties(declared).filterNot { it.key == Property.key } + Property

        /** The inset of the Divider being drawn. */
        val Local = compositionLocalOf { None }
    }
}
