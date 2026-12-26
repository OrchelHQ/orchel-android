package com.orchel.catalog.style

import com.orchel.catalog.drawn
import com.orchel.catalog.g1.exactSize
import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import com.orchel.catalog.g1.ExactData
import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exactOrMeasured
import com.orchel.catalog.g1.ownData
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.fontFamilyOf
import com.orchel.catalog.g1.LocalSurfaceViewport
import com.orchel.catalog.g1.NoGutter
import com.orchel.catalog.g1.pullGesture
import com.orchel.catalog.g1.mediaStatus
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g1.struck
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.lineHeightStyleOf
import com.orchel.catalog.media.MediaImage
import com.orchel.core.media.MediaSource
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.orchel.Draw
import kotlin.math.roundToInt

/*
 * sdk-style: the parts a `style` draws, the same under every drawer set because nothing in them comes
 * from the pack but the names the style gives (the pack's system colours, type styles and elevation
 * levels). Each is drawn on Compose foundation: no pack gap, padding, tone, stretch, gutter, minimum
 * touch size or font padding.
 */

/** OpenType's tabular figures (census-batch-1's `numerals: tabular`). */
internal const val TABULAR = "tnum"

/**
 * text-conformance: letters spaced apart or together are drawn one by one, never joined ("fi" as one
 * glyph), as the canvas and iOS draw them.
 */
private const val APART = "liga 0, clig 0"

/** How far past a whole dp words still are that dp wide: a float's rounding. */
private const val WHOLE = 0.001f

/** The font features of a text: every digit at one advance ([tabular]), its letters apart where it is [tracked]. */
private fun features(tabular: Boolean, tracked: Boolean): String? =
    listOfNotNull(TABULAR.takeIf { tabular }, APART.takeIf { tracked }).joinToString(", ").ifEmpty { null }

/**
 * census-batch-2: what Compose may synthesise in a styled text: a weight (every font here claims the
 * weight asked for, so in practice none), never a slant: italic is drawn only from an italic face.
 */
internal val NO_SLANT = FontSynthesis.Weight

/** A text with neither `type` nor `size`: Android's body size (16 sp). */
private const val DEFAULT_TEXT_SIZE = 16f

/** A ring with no `size`, and its stroke with no `thickness`. */
private const val DEFAULT_RING_SIZE = 48f
private const val DEFAULT_RING_THICKNESS = 4f

/** A bar with no `height`. */
private const val DEFAULT_BAR_HEIGHT = 4f

/** An icon with no `size`. */
private const val DEFAULT_ICON_SIZE = 24f

/**
 * A styled Row, Column or Box over its [children]: auto layout ([AutoLayout]) in the box [raw]
 * describes, each child placed by its own box keys ([ChildBox]). Its children are a container's
 * inside: no gutter to bleed through, no viewport to fill. A Column that is a Scaffold's body is at least
 * as tall as the body's slot ([LocalSurfaceViewport], design-run-fixes).
 */
@Composable
fun A2uiComponentScope.StyledStack(children: List<A2uiComponentReference>, raw: Map<*, *>, axis: StackAxis, modifier: Modifier) {
    val names = currentStyleNames()
    val box = remember(raw, names, axis) { StyleReader(names).box(raw).let { if (axis == StackAxis.STACK) it.stacked() else it } }
    val states = children.map { observeA2uiComponentState(it) }
    // A filled stack is a container to the screen reader (a tile): what it holds is read whole before the next one's.
    val viewport = LocalSurfaceViewport.current
    val sized = if (axis == StackAxis.COLUMN && viewport.isSpecified) modifier.heightIn(min = viewport) else modifier
    val contained = if (box.fill != null) sized.semantics { isTraversalGroup = true } else sized
    if (axis == StackAxis.ROW && box.scrollsHorizontally) return ScrollingRow(states, children.map { it.id to it.baseDataPath }, box, contained)
    StyledChildren(states, children.map { it.id to it.baseDataPath }, box, axis, contained.styledBox(box, behind = LocalBackdrop.current))
}

/**
 * census-batch-8: a Box's style places its layers as a Column's does, `justify` down and `align`
 * across (the contract's reading, so glass sits at a picture's foot); the stack layout places by
 * [BoxSpec.justify] across and [BoxSpec.align] down, so a Box's two are swapped into it (`between`
 * down is the start: a stack has no gaps to share).
 */
private fun BoxSpec.stacked(): BoxSpec = copy(
    justify = when (align) {
        CrossAlign.CENTER -> Justify.CENTER
        CrossAlign.END -> Justify.END
        CrossAlign.START, CrossAlign.BASELINE -> Justify.START
    },
    align = when (justify) {
        Justify.CENTER -> CrossAlign.CENTER
        Justify.END -> CrossAlign.END
        Justify.START, Justify.BETWEEN -> CrossAlign.START
    },
)

/**
 * census-batch-2: a row that scrolls sideways (`scroll: "horizontal"`). The row keeps its own box (its
 * width, height, sizes, fill, edge and shadow), clipped to it and its corners; inside, its children are
 * laid out at their own sizes past its width, with its padding and gap, the padding scrolling with
 * them, so the last child (and the padding after it) is reached by scrolling. A child that fills or
 * grows along it is refused by the check; here it hugs. Wrapping does not apply.
 */
@Composable
internal fun ScrollingRow(states: List<A2uiComponentState>, keys: List<Any?>, box: BoxSpec, modifier: Modifier) {
    // The row's own box: its size and decoration, always clipping, one child (the scrolled line) at its start.
    val frame = box.copy(padding = Edges.ZERO, gap = 0f, justify = Justify.START, align = CrossAlign.START, clip = true, wrap = false, scrollsHorizontally = false)
    // The line: the row's padding, gap, justify and align, hugging its children; as tall as the row where the row's height is known.
    val line = box.copy(
        width = null, minWidth = 0f, maxWidth = null, grow = null, aspect = null,
        height = if (box.height != null) StyleLength.Fill else null, minHeight = box.minHeight, maxHeight = null,
        fill = null, border = null, shadow = null, clip = false, radius = Corners.ZERO, wrap = false, scrollsHorizontally = false,
    )
    val scroll = androidx.compose.foundation.rememberScrollState()
    NoGutter {
        // A column, not a stack (layout-inputs): a stack's cell squeezes a line taller than the room it is offered, which the canvas never does.
        AutoLayout(StackAxis.COLUMN, frame, modifier.styledBox(frame), LocalRegionNode.current?.takeIf { it.type == "Row" }) {
            StyledChildren(
                states,
                keys,
                line,
                StackAxis.ROW,
                // It fills the frame's width and scrolls inside it, and its height where the frame has one of its own.
                Modifier.autoChild(ChildBox(1f, true, false, fromContent = true)).horizontalScroll(scroll),
            )
        }
    }
}

/** [states] laid out by [box] on [axis] in [modifier] (already carrying the box's decoration); [keys] keep each child's composition. */
@Composable
internal fun StyledChildren(
    states: List<A2uiComponentState>,
    keys: List<Any?>,
    box: BoxSpec,
    axis: StackAxis,
    modifier: Modifier,
    between: (@Composable (Int) -> Unit)? = null,
    rule: BoxSpec? = null,
) {
    // one-layout-engine: a part of the region holding it, where that region made a node for this container.
    val node = LocalRegionNode.current?.takeIf { it.type in STACKS }
    val reader = StyleReader(currentStyleNames())
    val nodes = states.mapIndexed { i, state ->
        key(keys[i]) {
            val component = (state as? A2uiComponentState.Success)?.component
            val mine = remember(component?.type) { RegionNode(component?.type ?: "none") }
            val raw = state.boxObject()
            val place = remember(raw, component?.type) { ChildBox.inRegion(state) }
            val spec = remember(raw, component?.type) { partBox(component?.type, component?.properties?.styleObject() != null, raw, reader) }
            SideEffect {
                // A container, a text and a drawer with a size hook say themselves when they are drawn; the rest is said here.
                if (spec != null) mine.says(if (spec.second) NodeKind.BOX else NodeKind.OPAQUE, StackAxis.COLUMN, spec.first, spec.third ?: place)
                else if (mine.child !== place) {
                    mine.child = place
                    mine.dirty()
                }
            }
            mine
        }
    }
    val rules = remember(states.size, rule) {
        List(if (between == null || rule == null) 0 else (states.size - 1).coerceAtLeast(0)) {
            RegionNode("rule").also { n ->
                n.kind = NodeKind.BOX
                n.box = rule!!
                n.child = ChildBox(null, axis == StackAxis.COLUMN, axis == StackAxis.ROW)
            }
        }
    }
    NoGutter {
        CompositionLocalProvider(LocalSurfaceViewport provides Dp.Unspecified, LocalOrchelTextAlign provides TextAlign.Start) {
            // census-batch-8: in a stack, a child with a `backdrop` blurs the children drawn before it (each recorded into its own layer).
            val glass = if (axis == StackAxis.STACK) states.indexOfLast { it.boxObject()?.get("backdrop") != null } else -1
            val layers = remember(glass >= 0) { if (glass >= 0) BackdropLayers() else null }
            AutoLayout(axis, box, modifier, node) {
                states.forEachIndexed { index, state ->
                    if (index > 0 && between != null) {
                        val r = rules.getOrNull(index - 1)
                        if (r == null) between(index) else Box(Modifier.regionChild(r), propagateMinConstraints = true) { between(index) }
                    }
                    key(keys[index]) {
                        val part = Modifier.regionChild(nodes[index])
                        // Only a styled or looked component reads its node; a pack drawer's own children start regions of their own.
                        val reads = (state as? A2uiComponentState.Success)?.component?.properties?.let { it.styleObject() != null || it.lookObject() != null } == true
                        CompositionLocalProvider(LocalRegionNode provides nodes[index].takeIf { reads }) {
                            if (layers == null) {
                                Draw(state, part)
                            } else if (state.boxObject()?.get("backdrop") != null) {
                                CompositionLocalProvider(LocalBackdrop provides layers.below(index)) { Draw(state, part) }
                            } else {
                                // Nothing recorded here reads these layers, so nothing draws into itself.
                                val source = if (index < glass) Modifier.backdropSource(layers, index) else Modifier
                                CompositionLocalProvider(LocalBackdrop provides null) { Draw(state, part.then(source)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The styled stacks, whose drawers join the region holding them. */
private val STACKS = setOf("Row", "Column", "Box", "List")

/**
 * A part sized by its own numbers (true) or answering the engine itself (false: a text, a size hook or,
 * failing both, the framework's intrinsics), and how it fills; null for a container or a text, which say
 * themselves when they are drawn.
 */
private fun partBox(type: String?, styled: Boolean, raw: Map<*, *>?, reader: StyleReader): Triple<BoxSpec, Boolean, ChildBox?>? {
    type ?: return Triple(BoxSpec(), true, null)
    val at = if (raw == null) BoxSpec() else reader.box(raw)
    // A looked control: its look's own numbers where it writes them (a TextField's are its box's alone), the rest its own.
    // A Chart's `height` is its plot's; the labels and legend under it are its own too.
    if (!styled) return Triple(if (type == "TextField") BoxSpec(minWidth = at.minWidth, maxWidth = at.maxWidth) else BoxSpec(at.width, if (type == "Chart") null else at.height, at.minWidth, at.minHeight, at.maxWidth, at.maxHeight, aspect = at.aspect), false, null)
    return when (type) {
        "Icon" -> (reader.icon(raw!!).size ?: DEFAULT_ICON_SIZE).let { Triple(BoxSpec(StyleLength.Fixed(it), StyleLength.Fixed(it)), true, null) }
        "Image" -> Triple(at, true, null)
        "Meter" -> if ((raw!!["size"] ?: raw["thickness"]) != null) {
            (reader.ring(raw).size ?: DEFAULT_RING_SIZE).let { Triple(BoxSpec(StyleLength.Fixed(it), StyleLength.Fixed(it)), true, null) }
        } else {
            reader.bar(raw).let { b ->
                val c = ChildBox.ofBox(raw)
                Triple(BoxSpec(width = b.width, height = StyleLength.Fixed(b.height ?: DEFAULT_BAR_HEIGHT), maxWidth = at.maxWidth), true, ChildBox(c.grow, b.width == null && b.grow == null || c.fillWidth, false, c.maxWidth, null, c.alignSelf))
            }
        }
        "Row", "Column", "Box", "List", "Text" -> if (type == "Row" && raw!!["scroll"] == "horizontal") Triple(BoxSpec(minWidth = at.minWidth, maxWidth = at.maxWidth), false, null) else null
        else -> Triple(BoxSpec(minWidth = at.minWidth, maxWidth = at.maxWidth), false, null)
    }
}

/**
 * [type]'s text style: its family list (the written `font` first), size in sp, weight, line height
 * with the glyphs centred in each line box (half-leading), tracking in dp, and [fallback] where it
 * names no colour. Where the line height is smaller than the font's own the first and last lines
 * are trimmed to it ([lineHeightStyleOf]), so a box is exactly lines × line height, wrapped or not.
 */
internal fun styledTextStyle(type: TypeSpec, align: Justify, density: Density, fallback: Color, direction: LayoutDirection): TextStyle {
    val weight = FontWeight((type.weight ?: 400).coerceIn(1, 1000))
    val size = type.size ?: DEFAULT_TEXT_SIZE
    val lineHeight = type.lineHeight
    val base = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Fixed)
    return TextStyle(
        fontFamily = if (type.families.isEmpty()) null else fontFamilyOf(type.families, weight, type.italic, size),
        fontSize = size.sp,
        fontWeight = weight,
        // census-batch-2: italic from the family's italic face only, never a synthesised slant.
        fontStyle = if (type.italic) FontStyle.Italic else FontStyle.Normal,
        fontSynthesis = NO_SLANT,
        lineHeight = lineHeight?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
        // Tracking is a length (dp): sp at the window's font scale cancels the scale.
        letterSpacing = ((type.tracking ?: 0f) / density.fontScale).sp,
        color = type.color ?: fallback,
        // census-batch-8: a line under or through the words in their own colour is the platform's ([colouredLines] draws one of its own colour).
        textDecoration = type.decoration?.takeIf { platformDrawn(type.decorationColor, type.color ?: fallback) }?.decoration(),
        // census-batch-8: words keep their own direction (the first strong letter's), inside a box whose
        // start is the layout's: an English line in a right-to-left screen reads left to right, at its right.
        textDirection = TextDirection.Content,
        textAlign = when (align) {
            Justify.CENTER -> TextAlign.Center
            Justify.END -> if (direction == LayoutDirection.Rtl) TextAlign.Left else TextAlign.Right
            Justify.START, Justify.BETWEEN -> if (direction == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
        },
        lineHeightStyle = if (lineHeight == null) null else lineHeightStyleOf(base, type.families, size.toDouble(), lineHeight.toDouble()),
        // census-batch-1: `numerals: tabular`, every digit at one advance.
        fontFeatureSettings = features(type.tabular, (type.tracking ?: 0f) != 0f),
        // Glyph advances as the font gives them, never snapped to whole pixels: as a design tool measures text.
        textMotion = TextMotion.Animated,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
}

/**
 * A box exactly [lines]() × [type]'s line height tall with what it holds centred in it: Android never
 * lays a paragraph's outer lines inside a font taller than the line box unless told to trim, and this
 * keeps the box exact whatever the font (a family the binary lacks, before its height is known). The
 * line height scales as the text lays it out: under non-linear font scaling (text size past 1.03) a
 * line height in sp keeps its ratio to the font size, so it is the scaled size times that ratio, not
 * the line height scaled on its own (which is smaller at text size 2, and cut the text short).
 */
internal fun Modifier.exactLines(type: TypeSpec, lines: IntArray, density: Density, hug: Float = Float.NaN): Modifier {
    val lineHeight = type.lineHeight
    if (lineHeight == null && hug.isNaN()) return this
    val size = type.size ?: DEFAULT_TEXT_SIZE
    val linePx = if (lineHeight == null) Float.NaN else with(density) { size.sp.toPx() } * lineHeight / size
    return this then ExactLinesElement(linePx, lines, hug)
}

/**
 * The widest line of [text] in [style] as the font lays it out, in px, where the type is tracked (else
 * NaN): Compose hugs tracked text at its whole-pixel width plus half a pixel, rounded up again (its guard
 * against wrapping), up to 1.5 px wider than its words at a fractional density (the proof gate: a tag's
 * words 1.4 dp wide of the canvas at 2.625). [exactLines] gives the box this width rounded up once.
 */
@Composable
internal fun rememberTrackedHug(text: AnnotatedString, style: TextStyle, maxLines: Int?, tracked: Boolean): Float {
    if (!tracked) return Float.NaN
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
    return remember(text, style, maxLines, measurer) {
        val laid = measurer.measure(text, style, softWrap = true, maxLines = maxLines ?: Int.MAX_VALUE)
        (0 until laid.lineCount).maxOfOrNull { laid.getLineRight(it) - laid.getLineLeft(it) } ?: Float.NaN
    }
}

/** [exactLines]' node: the box its lines' height, which it reports exact ([com.orchel.catalog.g1.ExactSize], the proof gate). */
private class ExactLinesElement(val linePx: Float, val lines: IntArray, val hug: Float) : ModifierNodeElement<ExactLinesNode>() {
    override fun create() = ExactLinesNode(linePx, lines, hug)
    override fun update(node: ExactLinesNode) {
        node.linePx = linePx
        node.lines = lines
        node.hug = hug
    }
    override fun InspectorInfo.inspectableProperties() { name = "exactLines" }
    override fun equals(other: Any?): Boolean = other is ExactLinesElement && other.linePx.equals(linePx) && other.lines === lines && other.hug.equals(hug)
    override fun hashCode(): Int = (linePx.hashCode() * 31 + System.identityHashCode(lines)) * 31 + hug.hashCode()
}

private class ExactLinesNode(var linePx: Float, var lines: IntArray, var hug: Float) : Modifier.Node(), LayoutModifierNode, ParentDataModifierNode {
    val size = ExactSize()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        // A tracked text Compose hugs wider than its words takes their width rounded up once ([rememberTrackedHug]):
        // laid out and drawn as Compose lays it out (its glyphs where they were), its box the words' alone.
        // Its lines laid out whole whatever height it is given (one-layout-engine gives its box exact): the box is its lines'.
        val placeable = measurable.measure(if (linePx.isNaN()) constraints else constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val cap = if (hug.isNaN()) Int.MAX_VALUE else kotlin.math.ceil(hug).toInt().coerceAtLeast(constraints.minWidth)
        val hugged = cap != Int.MAX_VALUE && placeable.width > cap
        val width = if (hugged) cap else placeable.width
        size.width = if (hugged && cap != constraints.minWidth) exactOrMeasured(cap, hug) else Float.NaN
        if (linePx.isNaN()) {
            size.height = Float.NaN
            return layout(width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        val exact = lines[0].coerceAtLeast(1) * linePx
        val height = exact.roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        size.height = exactOrMeasured(height, exact)
        return layout(width, height) { placeable.placeRelative(0, (height - placeable.height) / 2) }
    }

    // one-layout-engine: its height at a width is its lines there (not the lines last laid out), each the
    // line height, as measure() makes it; its width is the text's, no wider than its words' hug.
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = linesHigh(measurable.minIntrinsicHeight(width))
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = linesHigh(measurable.maxIntrinsicHeight(width))
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = hugged(measurable.minIntrinsicWidth(height))
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = hugged(measurable.maxIntrinsicWidth(height))
    private fun hugged(w: Int) = if (hug.isNaN()) w else minOf(w, kotlin.math.ceil(hug).toInt())
    private fun linesHigh(text: Int): Int {
        if (linePx.isNaN() || linePx <= 0f) return text
        val count = kotlin.math.round(text / linePx).toInt().coerceAtLeast(1)
        return (count * linePx).roundToInt()
    }

    override fun Density.modifyParentData(parentData: Any?): Any = ExactData(parentData.ownData(), size)
}

/**
 * Text's width keys: `width` (fixed or fill), `minWidth` and (census-batch-1) `maxWidth`, which a
 * fixed, filling or hugging text never passes; its height is always its lines'.
 */
internal fun Modifier.textWidth(spec: TextSpec): Modifier {
    var m = ownSize(width = spec.width != StyleLength.Fill, height = true)
    val max = spec.maxWidth
    m = when (val w = spec.width) {
        is StyleLength.Fixed -> m.width(maxOf(w.dp, spec.minWidth).let { if (max != null) minOf(it, max) else it }.dp)
        // compile-fill: a filling text keeps its drawn length (`minWidth`) as its least.
        StyleLength.Fill -> (if (max != null) m.widthIn(max = max.dp) else m).fillRoom().widthIn(min = spec.minWidth.dp)
        null -> if (spec.minWidth > 0f || max != null) m.widthIn(min = spec.minWidth.dp, max = max?.dp ?: androidx.compose.ui.unit.Dp.Unspecified) else m
    }
    return m
}

/**
 * A text cut to its lines by design (census-batch-1): a styled Text whose `maxLines` lets it end in an
 * ellipsis. The render map still reports such a text `elided`; the cut-text checks pass it only where
 * this says so, and only as far as these lines.
 */
object DeclaredLines {
    val Key = androidx.compose.ui.semantics.SemanticsPropertyKey<Int>("OrchelMaxLines")
}

/**
 * A styled Text: one line as wide as its text without `width` (wrapping where it is offered less),
 * wrapping within a fixed width, its box exactly lines × line height; its runs in their own colour,
 * size or weight. [struck] (Text's `struck`) draws a line through it, read out as deleted. [spoken]
 * is A2UI's accessible name where one is written. [maxLines] (census-batch-1, Text's `maxLines` beside
 * a style): at most that many lines, the last ending in an ellipsis where the words do not fit.
 */
@Composable
fun StyledText(text: String, raw: Map<*, *>, struck: Boolean, spoken: String?, modifier: Modifier, maxLines: Int? = null) =
    WholeWords(text, raw) { fit -> StyledTextLines(text, raw, struck, spoken, modifier, maxLines, fit) }

@Composable
private fun StyledTextLines(text: String, raw: Map<*, *>, struck: Boolean, spoken: String?, modifier: Modifier, maxLines: Int?, fit: WordsFit) {
    val names = currentStyleNames()
    val spec = remember(raw, names) { StyleReader(names).text(raw) }
    val density = LocalDensity.current
    val fallback = LocalOrchelContentColor.current
    val direction = LocalLayoutDirection.current
    val style = remember(spec, density, fallback, struck, direction) {
        styledTextStyle(spec.type, spec.align, density, fallback, direction).let {
            if (struck) it.copy(textDecoration = TextDecoration.combine(listOfNotNull(it.textDecoration, TextDecoration.LineThrough))) else it
        }
    }
    val case = spec.type.case
    val coloured = remember(text, spec, case, style) { ArrayList<ColouredLine>() }
    val annotated = remember(text, spec.runs, case, spec.type, style) {
        coloured.clear()
        runsOf(opened(text), opened(text, spec.runs), case, spec.type.tabular, spec.type, style, coloured)
    }
    val lines = remember { IntArray(1) { 1 } }
    val laid = remember { arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(1) }
    val hug = rememberTrackedHug(annotated, style, maxLines, style.letterSpacing.value != 0f || spec.runs.isNotEmpty())
    LocalRegionNode.current?.takeIf { it.type == "Text" }?.let { SaysItself(it, spec, annotated, style, maxLines, density, fit) }
    BasicText(
        annotated,
        modifier.textWidth(spec)
            .readAsWritten(text, annotated.text)
            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
            .struck(struck)
            .then(if (maxLines != null) Modifier.semantics { this[DeclaredLines.Key] = maxLines } else Modifier)
            .then(LeastWordsModifier(fit, style.fontSize, annotated.text))
            .exactLines(spec.type, lines, density, hug)
            // Inside the line box, in the text's own coordinates.
            .colouredLines(coloured) { laid[0] },
        style = style,
        softWrap = true,
        overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
        maxLines = maxLines ?: Int.MAX_VALUE,
        onTextLayout = {
            lines[0] = it.lineCount
            laid[0] = it
            fit.laid(it)
        },
    )
}

/**
 * one-layout-engine: a styled text's own measure for its region, by the platform's text measurer,
 * outside any layout pass: as wide as its widest line (one line where there is room), as tall as its
 * lines at its line height, its first baseline for a row aligned by baseline.
 */
@Composable
private fun SaysItself(node: RegionNode, spec: TextSpec, text: AnnotatedString, style: TextStyle, maxLines: Int?, density: Density, fit: WordsFit) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 4)
    val words = remember(text, style, maxLines, density, measurer, spec, fit) {
        val size = spec.type.size ?: DEFAULT_TEXT_SIZE
        val line = spec.type.lineHeight?.let { with(density) { size.sp.toPx() } * it / size }
        val whole = LineBreaks(text.text).let { breaks -> (1 until text.text.length).none(breaks::before) }
        WordsMeasurer { room, least ->
            fun lay(width: Int) = measurer.measure(text, style, softWrap = true, maxLines = maxLines ?: Int.MAX_VALUE, overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip, constraints = Constraints(maxWidth = width), density = density)
            val most = if (room.isInfinite()) Constraints.Infinity else kotlin.math.ceil(room * density.density - 0.01f).toInt().coerceAtLeast(0)
            // A text no line may part (a time, a code: [LineBreaks]) is as narrow as all of it, as its intrinsics say.
            val laid = if (least) lay(Constraints.Infinity).let { if (whole) it else lay(kotlin.math.ceil(it.multiParagraph.intrinsics.minIntrinsicWidth).toInt()) } else lay(most)
            // text-conformance: a line's edges take the tracking after its last letter too, which the canvas leaves out:
            // tracked tighter, the line is that much wider than its edges say, or its last word would wrap.
            val after = with(density) { style.letterSpacing.toPx() }.coerceAtMost(0f)
            val wide = (0 until laid.lineCount).maxOfOrNull { laid.getLineRight(it) - laid.getLineLeft(it) - after } ?: 0f
            // Its longest word at the text size a row short of room asks ([LeastWords]), as its intrinsics answer.
            val asked = if (least) LeastWords.size?.let { fit.wider(style.fontSize, it) } ?: 1f else 1f
            // Words on their own lines are as wide as the canvas makes them, the next whole dp (every text box it draws
            // is), nor past the room; a text wrapped in its room is the room's.
            val own = wide * asked / density.density
            val width = if (laid.lineCount > 1 && !least) laid.size.width / density.density else kotlin.math.min(kotlin.math.max(own, kotlin.math.ceil(own - WHOLE)), kotlin.math.max(own, room))
            floatArrayOf(width, (if (line != null) laid.lineCount * line else laid.size.height.toFloat()) / density.density, laid.firstBaseline / density.density)
        }
    }
    SideEffect {
        if (node.words !== words) {
            node.words = words
            node.baseline = words.at(Float.POSITIVE_INFINITY, false)[2]
            node.dirty()
        }
        node.says(NodeKind.TEXT, StackAxis.COLUMN, BoxSpec(width = spec.width, minWidth = spec.minWidth, maxWidth = spec.maxWidth), node.child)
    }
}

/**
 * [text] with each run's colour, size and weight over its range, held inside the text, the glyphs in
 * [case] (t3-gaps). A case may change a range's length (a German sharp s upper-cases to two letters),
 * so each stretch between the runs' edges is cased on its own and the runs moved to the cased edges.
 * census-batch-2: a run's own `font` (the run's family, the text's after it) and `italic`, each from a
 * real face at the run's weight (else the text's, [type]).
 */
internal fun runsOf(
    text: String,
    runs: List<RunSpec>,
    case: LetterCase? = null,
    tabular: Boolean = false,
    type: TypeSpec? = null,
    style: TextStyle? = null,
    coloured: MutableList<ColouredLine>? = null,
): AnnotatedString {
    // census-batch-8: the text's own line in a colour of its own, over all of it.
    val whole = cased(text, case).length
    if (coloured != null && style != null && type?.decoration != null && !platformDrawn(type.decorationColor, style.color)) {
        coloured += ColouredLine(0, whole, type.decoration, type.decorationColor!!, style)
    }
    if (runs.isEmpty()) return AnnotatedString(cased(text, case))
    val edges = (runs.flatMap { listOf(it.start, it.start + it.length) } + listOf(0, text.length)).map { it.coerceIn(0, text.length) }.distinct().sorted()
    val drawn = StringBuilder()
    val at = HashMap<Int, Int>()
    for ((from, to) in edges.zipWithNext()) {
        at[from] = drawn.length
        drawn.append(cased(text.substring(from, to), case))
    }
    at[text.length] = drawn.length
    return AnnotatedString.Builder(drawn.toString()).apply {
        for (run in runs) {
            val start = at.getValue(run.start.coerceIn(0, text.length))
            val end = at.getValue((run.start + run.length).coerceIn(run.start.coerceIn(0, text.length), text.length))
            if (start == end) continue
            val italic = run.italic ?: type?.italic ?: false
            val faceWeight = FontWeight((run.weight ?: type?.weight ?: 400).coerceIn(1, 1000))
            val faceSize = run.size ?: type?.size
            // A run in its own face, or a run of another style or size in the text's: its family list at its weight, style and size.
            val family = when {
                run.font != null -> fontFamilyOf(listOf(run.font) + type?.families.orEmpty().filter { it != run.font }, faceWeight, italic, faceSize)
                (run.italic != null || run.size != null) && type != null && type.families.isNotEmpty() -> fontFamilyOf(type.families, faceWeight, italic, faceSize)
                else -> null
            }
            addStyle(
                SpanStyle(
                    color = run.color ?: Color.Unspecified,
                    fontSize = run.size?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                    fontWeight = run.weight?.let { FontWeight(it.coerceIn(1, 1000)) },
                    fontFamily = family,
                    fontStyle = run.italic?.let { if (it) FontStyle.Italic else FontStyle.Normal },
                    fontSynthesis = if (family != null || run.italic != null) NO_SLANT else null,
                    // A run keeps the text's tabular figures (census-batch-1).
                    fontFeatureSettings = if (tabular) features(true, (type?.tracking ?: 0f) != 0f) else null,
                    // census-batch-8: the run's own line in its colour; one of another colour is drawn over it.
                    textDecoration = run.decoration?.takeIf { platformDrawn(run.decorationColor, run.color ?: style?.color) }?.decoration(),
                ),
                start,
                end,
            )
            val line = run.decoration
            if (line != null && coloured != null && style != null && !platformDrawn(run.decorationColor, run.color ?: style.color)) {
                coloured += ColouredLine(start, end, line, run.decorationColor!!, style.copy(fontSize = run.size?.sp ?: style.fontSize, fontWeight = run.weight?.let { FontWeight(it.coerceIn(1, 1000)) } ?: style.fontWeight, fontFamily = family ?: style.fontFamily))
            }
        }
    }.toAnnotatedString()
}

/**
 * Words in [type] (a looked control's label, description, title or placeholder, a Meter's value): its
 * box exactly lines x line height, one line as wide as its text where it is offered that, wrapping
 * between words where it is offered less, never cut short by an ellipsis (as iOS draws them; a word
 * wider than the whole width it is offered breaks at the usual text size, and at a larger one the words
 * draw smaller instead, [WholeWords]). census-batch-4: with
 * [maxLines] (a looked ListItem's `headlineLines` and `supportingLines`), at most that many lines, the
 * last ending in an ellipsis, declared to the render map as [DeclaredLines].
 */
@Composable
internal fun StyledWords(text: String, type: TypeSpec, modifier: Modifier = Modifier, align: Justify = Justify.START, maxLines: Int? = null) =
    WholeWords(text, type) { fit -> StyledWordsLines(text, type, modifier, align, maxLines, fit) }

@Composable
private fun StyledWordsLines(text: String, type: TypeSpec, modifier: Modifier, align: Justify, maxLines: Int?, fit: WordsFit) {
    val density = LocalDensity.current
    val fallback = LocalOrchelContentColor.current
    val direction = LocalLayoutDirection.current
    val style = remember(type, density, fallback, align, direction) { styledTextStyle(type, align, density, fallback, direction) }
    val lines = remember { IntArray(1) { 1 } }
    val drawn = remember(text, type.case) { cased(opened(text), type.case) }
    val laid = remember { arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(1) }
    // census-batch-8: the words' line in a colour of its own.
    val coloured = remember(drawn, type, style) {
        val line = type.decoration
        if (line != null && !platformDrawn(type.decorationColor, style.color)) listOf(ColouredLine(0, drawn.length, line, type.decorationColor!!, style)) else emptyList()
    }
    val hug = rememberTrackedHug(remember(drawn) { AnnotatedString(drawn) }, style, maxLines, style.letterSpacing.value != 0f)
    SaysWords(text)
    BasicText(
        drawn,
        modifier.readAsWritten(text, drawn)
            .then(if (maxLines != null) Modifier.semantics { this[DeclaredLines.Key] = maxLines } else Modifier)
            .then(LeastWordsModifier(fit, style.fontSize, drawn))
            .exactLines(type, lines, density, hug)
            .colouredLines(coloured) { laid[0] },
        style = style,
        softWrap = true,
        overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
        maxLines = maxLines ?: Int.MAX_VALUE,
        onTextLayout = {
            lines[0] = it.lineCount
            laid[0] = it
            fit.laid(it)
        },
    )
}

/**
 * A text drawn in a letter case (t3-gaps), or with a break after its hyphens ([opened]), reads as [written]: the screen reader, the render map's
 * `text` and a test's text find the words as written, never the cased glyphs. Written over the text's
 * own semantics (a modifier ahead of the text's own node writes last), so its layout result, which the
 * render map's `elided` reads, is kept.
 */
internal fun Modifier.readAsWritten(written: String, drawn: String): Modifier =
    if (written == drawn) this else semantics { text = AnnotatedString(written) }

/**
 * A styled Icon: the glyph in a `size` square in `color` (else the colour of the text around it),
 * nothing round it. The app's own glyph ([asset]) is tinted only when the style gives a colour.
 * Decorative and hidden without a [description].
 */
@Composable
fun StyledIcon(name: String?, asset: String?, filled: Boolean, description: String?, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val spec = remember(raw, names) { StyleReader(names).icon(raw) }
    val size = (spec.size ?: DEFAULT_ICON_SIZE).dp
    // Its exact side reported, so a row centres its neighbours in exact px (the proof gate).
    val named = modifier.ownSize().exactSize(size.value, size.value).semantics {
        if (description == null) hideFromAccessibility() else contentDescription = description
    }
    if (asset != null) {
        val image = rememberMediaImage(asset, setOf(MediaSource.ASSET))
        val painter = image.painter ?: return Box(named.semantics { mediaStatus = image.status })
        Image(painter, contentDescription = null, modifier = named.semantics { mediaStatus = image.status }, contentScale = ContentScale.Fit, colorFilter = spec.color?.let(ColorFilter::tint))
        return
    }
    val painter = catalogIcon(name ?: return, size, filled) ?: return
    Image(painter, contentDescription = null, modifier = named, colorFilter = ColorFilter.tint(spec.color ?: LocalOrchelContentColor.current))
}

/**
 * A styled Image: its box (size, min sizes), the picture clipped to its radius and fitted by [fit],
 * over its `ground` colour until it arrives and where it fails or is refused. Named by its
 * [description]; decorative and hidden without one.
 */
@Composable
fun StyledImage(url: String, description: String?, fit: ContentScale, muted: Boolean, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val spec = remember(raw, names) { StyleReader(names).image(raw) }
    val image = rememberMediaImage(url)
    val shape = spec.radius.shape()
    val name = description?.takeIf { it.isNotBlank() }
    val loaded = image.status == MediaImage.Status.LOADED
    val ground = spec.ground.takeIf { !loaded }
    Box(
        modifier
            .boxSize(spec.width, spec.height, spec.minWidth, spec.minHeight, spec.maxWidth, spec.maxHeight)
            // census-batch-2: the hugging axis follows the known one by `aspect`.
            .aspectFollow(spec.aspect, spec.width, spec.height)
            // census-batch-1: its shadow on its shape (one radius or four corners), the picture and ground clipped to it.
            // census-batch-3: with an `outset` nothing is drawn or clipped at the box; the picture passes it.
            // proof-rehearsal: reported as its anatomy's `image`, as on iOS, where the build check holds it.
            .then(if (spec.outset > 0f) Modifier else Modifier.designedBox("image", spec.radius, ground, plainFill(spec.groundSource), null, spec.shadow, clip = true))
            .semantics {
                mediaStatus = image.status
                if (name != null) {
                    contentDescription = name
                    role = Role.Image
                } else {
                    hideFromAccessibility()
                }
            },
    ) {
        image.painter?.takeIf { loaded }?.let {
            Image(it, contentDescription = null, modifier = Modifier.outset(spec.outset), contentScale = fit, colorFilter = if (muted) GREY else null)
        }
    }
}

/**
 * census-batch-3: the picture fills its Image's box grown by [by] dp on every side: laid out in the box
 * itself (it takes no room past it) and placed that far up and to the start, so `fit` places the
 * picture in the grown box and nothing clips it but a clipping parent.
 */
private fun Modifier.outset(by: Float): Modifier = layout { measurable, c ->
    val o = if (by > 0f) by.dp.roundToPx() else 0
    val w = if (c.hasBoundedWidth) c.maxWidth else c.minWidth
    val h = if (c.hasBoundedHeight) c.maxHeight else c.minHeight
    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w + 2 * o, h + 2 * o))
    layout(w, h) { placeable.place(-o, -o) }
}

/**
 * census-batch-2: a leaf part's `aspect` (width ÷ height): where its height hugs and its width is known
 * (fixed, filled or grown: exact constraints by here) the height is the width over the ratio; where its
 * width hugs and its height is known, the width is the height times it. Within the constraints; nothing
 * where neither or both are known (the check refuses both set).
 */
internal fun Modifier.aspectFollow(aspect: Float?, width: StyleLength?, height: StyleLength?): Modifier {
    val ratio = aspect ?: return this
    return this then AspectFollow(ratio, width, height)
}

/** [aspectFollow]: the hugging axis from the known one by [ratio], in its measure and (one-layout-engine) its intrinsics. */
private class AspectFollow(private val ratio: Float, private val width: StyleLength?, private val height: StyleLength?) : androidx.compose.ui.layout.LayoutModifier {
    override fun MeasureScope.measure(measurable: androidx.compose.ui.layout.Measurable, constraints: androidx.compose.ui.unit.Constraints): androidx.compose.ui.layout.MeasureResult {
        val c = constraints
        val (w, h) = when {
            height == null && c.hasFixedWidth && !c.hasFixedHeight ->
                c.maxWidth to (c.maxWidth / ratio).roundToInt().coerceIn(c.minHeight, c.maxHeight)
            width == null && c.hasFixedHeight && !c.hasFixedWidth ->
                (c.maxHeight * ratio).roundToInt().coerceIn(c.minWidth, c.maxWidth) to c.maxHeight
            else -> null to null
        }
        val placeable = measurable.measure(if (w != null && h != null) androidx.compose.ui.unit.Constraints.fixed(w, h) else c)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    private fun androidx.compose.ui.layout.IntrinsicMeasureScope.high(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, asked: Int, most: Boolean): Int {
        // Its own written width over the one asked (a size modifier outside passes the asked one on).
        val at = (width as? StyleLength.Fixed)?.dp?.dp?.roundToPx() ?: asked
        return when {
        height == null && at != androidx.compose.ui.unit.Constraints.Infinity -> (at / ratio).roundToInt()
        most -> measurable.maxIntrinsicHeight(at)
        else -> measurable.minIntrinsicHeight(at)
        }
    }

    private fun androidx.compose.ui.layout.IntrinsicMeasureScope.wide(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, asked: Int, most: Boolean): Int {
        val at = (height as? StyleLength.Fixed)?.dp?.dp?.roundToPx() ?: asked
        return when {
        width == null && at != androidx.compose.ui.unit.Constraints.Infinity -> (at * ratio).roundToInt()
        most -> measurable.maxIntrinsicWidth(at)
        else -> measurable.minIntrinsicWidth(at)
        }
    }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, width: Int) = high(measurable, width, false)
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, width: Int) = high(measurable, width, true)
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicWidth(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, height: Int) = wide(measurable, height, false)
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicWidth(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, height: Int) = wide(measurable, height, true)
}

private val GREY = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * A leaf part's size keys (an Image's, a bar's): fixed, fill or hugging (nothing to hug: 0), with min
 * sizes and (census-batch-1) max sizes, which fixed and filling sizes never pass.
 */
internal fun Modifier.boxSize(width: StyleLength?, height: StyleLength?, minWidth: Float, minHeight: Float, maxWidth: Float? = null, maxHeight: Float? = null): Modifier {
    var m = ownSize(width = width != StyleLength.Fill, height = height != StyleLength.Fill)
    m = when (width) {
        is StyleLength.Fixed -> m.width(maxOf(width.dp, minWidth).let { if (maxWidth != null) minOf(it, maxWidth) else it }.dp)
        StyleLength.Fill -> (if (maxWidth != null) m.widthIn(max = maxWidth.dp) else m).fillRoom().widthIn(min = minWidth.dp)
        null -> m.widthIn(min = minWidth.dp)
    }
    m = when (height) {
        is StyleLength.Fixed -> m.height(maxOf(height.dp, minHeight).let { if (maxHeight != null) minOf(it, maxHeight) else it }.dp)
        StyleLength.Fill -> (if (maxHeight != null) m.heightIn(max = maxHeight.dp) else m).fillMaxHeight().heightIn(min = minHeight.dp)
        null -> m.heightIn(min = minHeight.dp)
    }
    return m
}

/**
 * A styled Meter, the same under every drawer set: [circular] a ring ([StyledRing]), else a bar
 * ([StyledBar]), from the pack-neutral [reading] (its value shown and said, low and high).
 */
@Composable
internal fun StyledMeter(reading: com.orchel.catalog.g3.MeterReading, circular: Boolean, raw: Map<*, *>, modifier: Modifier) {
    val facts = MeterFacts(reading.label, reading.shown, reading.spoken, reading.value.drawn(), reading.min.drawn(), reading.max.drawn(), reading.fraction)
    if (circular) StyledRing(facts, raw, modifier) else StyledBar(facts, raw, modifier)
}

/** What a Meter is: its label, its value as shown and as said, where it is in its range. */
class MeterFacts(val label: String, val shown: String, val spoken: String, val value: Float, val min: Float, val max: Float, val fraction: Float)

/**
 * The one node a styled Meter is: its label as its name and its value (with low or high) as its
 * state, with its range; never a bare "progress".
 */
private fun Modifier.meterSemantics(facts: MeterFacts): Modifier = semantics(mergeDescendants = true) {
    contentDescription = facts.label
    stateDescription = facts.spoken
    progressBarRangeInfo = ProgressBarRangeInfo(facts.value.coerceIn(facts.min, facts.max), facts.min..facts.max)
}

/**
 * A styled circular Meter: a `size` square, the track's full circle and the value's arc from 12
 * o'clock clockwise, each `thickness` wide inside the diameter, its value at the centre in the
 * `label` style (no label style, no text).
 */
@Composable
fun StyledRing(facts: MeterFacts, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val spec = remember(raw, names) { StyleReader(names).ring(raw) }
    val size = (spec.size ?: DEFAULT_RING_SIZE).dp
    val fallback = LocalOrchelContentColor.current
    Box(modifier.ownSize().size(size).meterSemantics(facts), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = (spec.thickness ?: DEFAULT_RING_THICKNESS).dp.toPx()
            val inset = stroke / 2
            val arc = Size(this.size.width - stroke, this.size.height - stroke)
            spec.track?.let { drawArc(it, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(stroke)) }
            if (facts.fraction > 0f) {
                drawArc(spec.color ?: fallback, -90f, 360f * facts.fraction, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(stroke, cap = if (spec.round) StrokeCap.Round else StrokeCap.Butt))
            }
        }
        spec.label?.let { StyledWords(facts.shown, it, Modifier.clearAndSetSemantics {}, Justify.CENTER) }
    }
}

/**
 * A styled linear Meter: a bar `height` tall (4 dp absent) and as wide as `width` (the parent's inner
 * width absent: a bar has no content to hug), the track from min to max and the value's bar over it
 * from the start, both in `radius`. Its label is spoken, never drawn.
 */
@Composable
fun StyledBar(facts: MeterFacts, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val spec = remember(raw, names) { StyleReader(names).bar(raw) }
    val fallback = LocalOrchelContentColor.current
    val width = spec.width ?: StyleLength.Fill
    Canvas(
        modifier
            .boxSize(width, StyleLength.Fixed(spec.height ?: DEFAULT_BAR_HEIGHT), 0f, 0f)
            .meterSemantics(facts),
    ) {
        val r = spec.radius.dp.toPx().coerceAtMost(size.height / 2)
        spec.track?.let { drawRoundRect(it, cornerRadius = CornerRadius(r, r)) }
        val filled = size.width * facts.fraction
        if (filled > 0f) {
            val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
            drawRoundRect(spec.color ?: fallback, topLeft = Offset(if (rtl) size.width - filled else 0f, 0f), size = Size(filled, size.height), cornerRadius = CornerRadius(r, r))
        }
    }
}

/**
 * A styled List: its rows (its own children or its template's) in the List's box, the container's
 * keys round them, a rule between each two rows where it says `divider` (laid out between them, its
 * `gap` on each side, set in from its start edge by `inset`), and the list's collection info. Its
 * rows are laid out eagerly.
 */
@Composable
fun A2uiComponentScope.StyledList(
    children: List<A2uiComponentReference>,
    horizontal: Boolean,
    raw: Map<*, *>,
    empty: String?,
    modifier: Modifier,
    refresh: com.orchel.catalog.g1.ListRefresh? = null,
    pull: com.orchel.catalog.g1.PullState? = null,
) {
    val names = currentStyleNames()
    val reader = remember(names) { StyleReader(names) }
    val box = remember(raw, names) { reader.box(raw) }
    val divider = remember(raw, names) { reader.divider(raw["divider"]) }
    val states = if (children.isEmpty() && empty != null) listOf(observeA2uiComponentState(empty)) else children.map { observeA2uiComponentState(it) }
    val keys: List<Any?> = if (children.isEmpty() && empty != null) listOf(empty) else children.map { it.id to it.baseDataPath }
    val listed = modifier.styledBox(box).semantics {
        if (children.isNotEmpty()) collectionInfo = if (horizontal) CollectionInfo(1, children.size) else CollectionInfo(children.size, 1)
    }
    val rule: (@Composable (Int) -> Unit)? = divider?.takeIf { children.isNotEmpty() }?.let { d ->
        { _: Int -> Rule(d, horizontal) }
    }
    val ruleBox = divider?.let { d -> remember(d, horizontal) { if (horizontal) BoxSpec(width = StyleLength.Fixed(d.width)) else BoxSpec(height = StyleLength.Fixed(d.width)) } }
    if (refresh == null || pull == null) return StyledChildren(states, keys, box, if (horizontal) StackAxis.ROW else StackAxis.COLUMN, listed, rule, ruleBox)
    // Its refresh is behaviour and stays: the pull and its accessibility action, with a plain ring in the content colour (the look names none).
    val threshold = with(LocalDensity.current) { REFRESH_PULL.dp.toPx() }
    val ink = LocalOrchelContentColor.current
    Box(Modifier.pullGesture(pull, com.orchel.catalog.g1.LocalSurfaceScroll.current, threshold, enabled = !refresh.refreshing, onRefresh = refresh.refresh).semantics { customActions = refresh.customActions }) {
        StyledChildren(states, keys, box, if (horizontal) StackAxis.ROW else StackAxis.COLUMN, listed, rule, ruleBox)
        if (refresh.refreshing) {
            Box(Modifier.align(Alignment.TopCenter)) { com.orchel.catalog.orchel.g3.OrchelBusyRing(ink, REFRESH_RING.dp) }
        } else if (refresh.pull > 0f) {
            Canvas(Modifier.align(Alignment.TopCenter).size(REFRESH_RING.dp)) {
                val stroke = REFRESH_STROKE.dp.toPx()
                drawArc(ink, -90f, 360f * refresh.pull.coerceAtMost(1f), useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

/** A styled List's refresh: the pull that raises it, and its ring's size and stroke. */
private const val REFRESH_PULL = 56f
private const val REFRESH_RING = 24f
private const val REFRESH_STROKE = 2.5f

/** A list's rule: across the list, [DividerSpec.width] thick, set in by its inset at the start. Drawn, never read. */
@Composable
private fun Rule(divider: DividerSpec, horizontal: Boolean) {
    val across = if (horizontal) ChildBox(null, false, true) else ChildBox(null, true, false)
    val modifier = Modifier.autoChild(across).semantics { hideFromAccessibility() }
    if (horizontal) {
        Box(modifier.padding(top = divider.inset.dp).width(divider.width.dp).background(divider.color))
    } else {
        Box(modifier.padding(start = divider.inset.dp).height(divider.width.dp).background(divider.color))
    }
}
