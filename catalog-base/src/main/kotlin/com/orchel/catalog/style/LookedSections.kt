package com.orchel.catalog.style

import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exact
import com.orchel.catalog.g1.exactHeight
import com.orchel.catalog.g1.exactSize
import com.orchel.catalog.g1.exactWidth
import com.orchel.catalog.g1.feedsExact
import com.orchel.catalog.g1.reportsExact
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartLook
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.LocalBled
import com.orchel.catalog.g1.SkeletonShape
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g1.skeletonFill
import com.orchel.catalog.g2.ButtonGroupItem
import com.orchel.catalog.g2.ChildContent
import com.orchel.catalog.g2.LINK_TAG
import com.orchel.catalog.g2.LinkModel
import com.orchel.catalog.g2.LocalButtonGroupItem
import com.orchel.catalog.g2.SplitButtonModel
import com.orchel.catalog.g3.G3Child
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.StepsModel
import com.orchel.catalog.g3.TipTimer
import com.orchel.catalog.g3.TooltipAnchor
import com.orchel.catalog.g4.AccordionModel
import com.orchel.catalog.g4.CarouselModel
import com.orchel.catalog.g4.CarouselQuietAnnouncement
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.PeekPageSize
import com.orchel.catalog.g4.accordionHeader
import com.orchel.catalog.g4.carouselActions
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.reportLooks
import com.orchel.core.contract.StepState
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * census-batch-6: Accordion, Carousel, Steps, Tooltip, Toolbar, SplitButton, ButtonGroup, Skeleton, Link
 * and Countdown drawn by their `look`, as census-batch-5 draws its controls: each keeps its behaviour and
 * what is spoken from the same helpers its packs use (an accordion header's heading, expansion and the
 * platform's expand motion; the pager's scrolling, snapping and slide actions; each step's place and
 * state; a tip's place and timing; the split button's menu; a group's buttons; a skeleton's shimmer under
 * reduced motion; a link's host; a countdown's clock), takes its sizes and colours from the look, and
 * leaves out what the look does not say. The same under every drawer set.
 */

/** The test tags of census-batch-6's looked parts (with [LookParts]), which a ruler finds under the control's node. */
object SectionLookParts {
    const val SECTION = "look.section"
    const val HEADER = "look.header"
    const val CHEVRON = "look.chevron"
    const val BODY = "look.body"
    const val DIVIDER = "look.divider"
    const val ITEM = "look.item"
    const val PREVIOUS = "look.previous"
    const val NEXT = "look.next"
    const val STATUS = "look.status"
    const val DOTS = "look.dots"
    const val MARKER = "look.marker"
    const val CONNECTOR = "look.connector"
    const val CAPTION = "look.caption"
    const val BUBBLE = "look.bubble"
    const val ARROW = "look.arrow"
    const val TEXT = "look.text"
    const val CONTAINER = "look.container"
    const val PRIMARY = "look.primary"
    const val TRAILING = "look.trailing"
    const val PLACEHOLDER = "look.placeholder"
    const val BOX = "look.box"
    const val DIGITS = "look.digits"
    const val UNITS = "look.units"
    const val SEPARATOR = "look.separator"
}

/** A rule (a look's `divider`): its colour, thickness and the inset from both ends of its run. */
internal class RuleSpec(val color: Color, val thickness: Float, val inset: Float) {
    companion object {
        fun of(raw: Any?, reader: StyleReader): RuleSpec? {
            val map = raw as? Map<*, *> ?: return null
            val color = reader.names.colour(map["color"]) ?: return null
            return RuleSpec(color, StyleReader.number(map["thickness"]) ?: 1f, StyleReader.number(map["inset"]) ?: 0f)
        }
    }

    fun look(part: String) = PartLook(part, fill = color, source = mapOf("fill" to PROPERTY))
}

/** A vertical rule centred at [x] across [top]..[bottom], inset from both ends. */
private fun DrawScope.verticalRule(rule: RuleSpec, x: Float, top: Float, bottom: Float) {
    val t = rule.thickness.dp.toPx()
    val inset = rule.inset.dp.toPx()
    if (bottom - top - 2 * inset <= 0f) return
    drawRect(rule.color, Offset(x - t / 2f, top + inset), Size(t, bottom - top - 2 * inset))
}

/** The box keys a state names over a part's box: its fill, edge and shadow, each where given. */
private fun BoxSpec.over(raw: Map<*, *>?, reader: StyleReader): BoxSpec {
    if (raw == null) return this
    return copy(
        fill = reader.names.colour(raw["fill"]) ?: fill,
        fillSource = if (raw["fill"] != null) raw["fill"]?.let(reader::fillPaint) else fillSource,
        border = reader.border(raw["border"]) ?: border,
        shadow = if (raw.containsKey("shadow")) reader.names.shadow(raw["shadow"] ?: "none") ?: ShadowSpec.NONE else shadow,
        radius = StyleReader.number(raw["radius"])?.let { Corners.of(it) } ?: radius,
    )
}

/** A partner that replaces keys and fades nothing but by its own `opacity`; absent, the pack's disabled opacity over the part. */
private fun disabledState(raw: Map<*, *>?): StateSpec? = raw?.let { StateSpec(null, StyleReader.number(it["opacity"]) ?: 1f) }

// -- Accordion ---------------------------------------------------------------------------------------

/** An Accordion's look, read once. */
private class AccordionLook(raw: Map<*, *>, val reader: StyleReader) {
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val sectionRaw = raw["section"] as? Map<*, *>
    val section = sectionRaw?.let { reader.box(it).copy(clip = true) }
    private val headerRaw = raw["header"] as? Map<*, *>
    val header = reader.box(headerRaw.orEmpty(), Justify.START, CrossAlign.CENTER).copy(width = StyleLength.Fill)
    val title = reader.type(headerRaw?.get("title") as? Map<*, *>)
    private val chevronRaw = raw["chevron"] as? Map<*, *>
    val glyph = chevronRaw?.get("glyph") as? String ?: iconRole("expandMore")
    val chevronSize = StyleReader.number(chevronRaw?.get("size"))
    val chevronColour = reader.names.colour(chevronRaw?.get("color"))
    val chevronStart = chevronRaw?.get("side") == "start"
    val body = StyleReader.edges((raw["body"] as? Map<*, *>)?.get("padding")) ?: Edges.ZERO
    val divider = RuleSpec.of(raw["divider"], reader)
    val expanded = raw["expanded"] as? Map<*, *>
    val expandedSection = expanded?.get("section") as? Map<*, *>
    val expandedTitle = reader.names.colour(expanded?.get("title"))
    val expandedChevron = reader.names.colour(expanded?.get("chevron"))
    val expandedGlyph = expanded?.get("glyph") as? String
    val pressed = reader.state(raw["pressed"])
    val disabled = raw["disabled"] as? Map<*, *>
    val disabledTitle = reader.names.colour(disabled?.get("title"))
    val disabledChevron = reader.names.colour(disabled?.get("chevron"))
}

/**
 * An Accordion drawn by its [raw] look: its sections `gap` apart (a `divider` centred in each gap, or
 * taking its thickness where there is none), each its `section` box clipping its header and, while
 * expanded, its body (`body.padding` round the child); the header (least height, padding, gap, fill,
 * radius, edge, shadow) holding the title, filling the rest and wrapping, and the chevron on its `side`,
 * turned half a turn while expanded (or `expanded.glyph`, unturned); `expanded`, `pressed` and
 * `disabled` partners over the header. Each header keeps the pack's heading, button, expanded state and
 * actions, and the panel the pack's expand motion.
 */
@Composable
internal fun A2uiComponentScope.LookAccordion(model: AccordionModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { AccordionLook(raw, StyleReader(names)) }
    val reported = model.expanded.minOrNull() ?: 0
    ExactColumn(modifier.fillRoom()) {
        model.items.forEachIndexed { i, item ->
            val open = i in model.expanded
            if (i > 0) AccordionGap(look, i == 1)
            val sectionBox = look.section?.over(if (open) look.expandedSection else null, look.reader)
            val section = Modifier.fillRoom().testTag(SectionLookParts.SECTION)
                .then(if (sectionBox != null) Modifier.designedBox(if (i == reported) "section" else null, sectionBox.radius, sectionBox.fill, sectionBox.fillSource, sectionBox.border, sectionBox.shadow, clip = true) else Modifier)
            ExactColumn(section) {
                AccordionHeader(model, i, item.title, open, look, report = i == reported)
                val body = remember { ExactSize() }
                AnimatedVisibility(open, Modifier.fillRoom().reportsExact(body), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    ExactBox(Modifier.fillRoom().testTag(SectionLookParts.BODY).feedsExact(body), padding = look.body) { ChildById(item.panel) }
                }
            }
        }
    }
}

/** The room between two sections: the `gap`, with the divider centred in it (its own thickness where the gap is none). */
@Composable
private fun AccordionGap(look: AccordionLook, report: Boolean) {
    val rule = look.divider
    val height = if (look.gap > 0f || rule == null) look.gap else rule.thickness
    if (height <= 0f) return
    ExactCentred(Modifier.fillRoom().exactHeight(height)) {
        // The rule is its own node, at its own thickness, so the render map and the ruler read the line, not the gap.
        if (rule != null) Box(
            Modifier.fillRoom().exactPadding(horizontal = rule.inset).exactHeight(rule.thickness)
                .testTag(SectionLookParts.DIVIDER).then(if (report) Modifier.reportLooks { listOf(rule.look("divider")) } else Modifier)
                .drawBehind { drawRect(rule.color) },
        )
    }
}

@Composable
private fun AccordionHeader(model: AccordionModel, index: Int, title: String, open: Boolean, look: AccordionLook, report: Boolean) {
    val enabled = model.enabled
    val toggle = { model.toggle(index) }
    var box = look.header.over(if (open) look.expanded else null, look.reader)
    if (!enabled) box = box.over(look.disabled, look.reader)
    val titleInk = (if (!enabled) look.disabledTitle else null) ?: (if (open) look.expandedTitle else null) ?: look.title.color ?: LocalOrchelContentColor.current
    val chevronInk = (if (!enabled) look.disabledChevron else null) ?: (if (open) look.expandedChevron else null) ?: look.chevronColour ?: titleInk
    val face = ButtonFace(box, titleInk, look.pressed, if (look.disabled != null) disabledState(look.disabled) else null)
    val glyph = if (open) look.expandedGlyph ?: look.glyph else look.glyph
    val turn by animateFloatAsState(if (open && look.expandedGlyph == null) 180f else 0f, label = "chevron")
    LookedButtonFrame(
        face,
        enabled,
        toggle,
        Modifier.fillRoom().testTag(SectionLookParts.HEADER).accordionHeader(open, toggle, enabled),
        part = if (report) "header" else null,
    ) {
        // The header's row spans the header, its title taking the rest.
        AutoLayout(StackAxis.ROW, box.copy(width = StyleLength.Fill, fill = null, border = null, shadow = null, radius = Corners.ZERO)) {
            val chevron = @Composable {
                LookGlyph(glyph, look.chevronSize, chevronInk, Modifier.testTag(SectionLookParts.CHEVRON).rotate(turn).then(if (report) Modifier.inkLook("chevron", chevronInk, glyph) else Modifier))
            }
            if (look.chevronStart) chevron()
            StyledWords(title, look.title.copy(color = titleInk), Modifier.autoChild(FILL_REST).testTag(LookParts.TITLE).then(if (report) Modifier.inkLook("title", titleInk) else Modifier))
            if (!look.chevronStart) chevron()
        }
    }
}

/** Words that take the rest of their row. */
private val FILL_REST = ChildBox(1f, false, false)

// -- Carousel ----------------------------------------------------------------------------------------

/** A Carousel's look, read once. */
private class CarouselLook(raw: Map<*, *>, val reader: StyleReader) {
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    private val inset = raw["inset"] as? Map<*, *>
    val insetStart = StyleReader.number(inset?.get("start"))
    val insetEnd = StyleReader.number(inset?.get("end"))
    private val item = raw["item"] as? Map<*, *>
    val itemWidth: StyleLength? = StyleReader.length(item?.get("width"))
    val itemRadius = Corners.of(StyleReader.number(item?.get("radius")) ?: 0f)
    val itemFill = reader.names.colour(item?.get("fill"))
    val itemFillSource = item?.get("fill")?.let(reader::fillPaint)
    val itemBorder = reader.border(item?.get("border"))
    val itemHeight = StyleReader.number(item?.get("height"))
    val itemShadow = reader.names.shadow(item?.get("shadow"))
    val indicator = raw["indicator"] as? Map<*, *>
    val indicatorGap = StyleReader.number(raw["indicatorGap"]) ?: 0f
    val status = reader.type(raw["status"] as? Map<*, *>)
    val controlsRaw = raw["controls"] as? Map<*, *>
    val controlSize = StyleReader.number(controlsRaw?.get("size")) ?: 40f
    val controlBox = BoxSpec(
        width = StyleLength.Fixed(controlSize),
        height = StyleLength.Fixed(controlSize),
        justify = Justify.CENTER,
        align = CrossAlign.CENTER,
        fill = reader.names.colour(controlsRaw?.get("fill")),
        fillSource = controlsRaw?.get("fill")?.let(reader::fillPaint),
        radius = Corners.of(StyleReader.number(controlsRaw?.get("radius")) ?: 0f),
        border = reader.border(controlsRaw?.get("border")),
        shadow = reader.names.shadow(controlsRaw?.get("shadow")),
    )
    val icon = reader.icon(controlsRaw?.get("icon") as? Map<*, *>)
    val previous = controlsRaw?.get("previous") as? String ?: iconRole("chevronLeft")
    val next = controlsRaw?.get("next") as? String ?: iconRole("chevronRight")
    val pressed = reader.state(controlsRaw?.get("pressed"))
    val disabled = controlsRaw?.get("disabled") as? Map<*, *>
    val disabledIcon = reader.names.colour(disabled?.get("icon"))
}

/**
 * A Carousel drawn by its [raw] look, on the pack's pager (its scrolling, snapping, slide actions and
 * polite "Slide n of m"): items `gap` apart, `inset` before the first and after the last (absent, the
 * gutter), each `item.width` wide (`fill`: the carousel's less both insets) in its frame (radius, edge,
 * shadow) clipping its child; under them, `indicatorGap` below, the previous and next buttons at the row's
 * ends (each `controls` box round its glyph, disabled at its end) with the dots (`indicator`) or the
 * slide line (`status`) centred between.
 */
@Composable
internal fun A2uiComponentScope.LookCarousel(model: CarouselModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { CarouselLook(raw, StyleReader(names)) }
    val count = model.slides.size
    val state = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { page -> scope.launch { state.animateScrollToPage(page) } }
    val current = state.currentPage
    val bled = LocalBled.current
    val start = look.insetStart?.dp ?: bled
    val end = look.insetEnd?.dp ?: bled
    val width = look.itemWidth ?: if (model.snapPage) StyleLength.Fill else null
    val pageSize: PageSize = when (width) {
        is StyleLength.Fixed -> PageSize.Fixed(width.dp.dp)
        StyleLength.Fill -> PageSize.Fill
        else -> PeekPageSize
    }
    ExactColumn(modifier.fillRoom()) {
        // A look's item height is the pager's, reported exact (the proof gate).
        Box(Modifier.fillRoom().then(if (look.itemHeight != null) Modifier.exactHeight(look.itemHeight) else Modifier)) {
            HorizontalPager(
                state = state,
                modifier = Modifier.fillRoom().semantics {
                    role = Role.Carousel
                    collectionInfo = CollectionInfo(1, count)
                    customActions = carouselActions(state, go)
                },
                pageSize = pageSize,
                contentPadding = PaddingValues(start = start, end = end),
                pageSpacing = look.gap.dp,
                beyondViewportPageCount = count,
            ) { page ->
                // A look's item height is the frame's, its child filling it; absent, the item hugs its child.
                Box(
                    Modifier.fillRoom().then(if (look.itemHeight != null) Modifier.height(look.itemHeight.dp) else Modifier).testTag(SectionLookParts.ITEM)
                        .designedBox(if (page == 0) "item" else null, look.itemRadius, look.itemFill, look.itemFillSource, look.itemBorder, look.itemShadow, clip = true)
                        .semantics {
                            isTraversalGroup = true
                            collectionItemInfo = CollectionItemInfo(0, 1, page, 1)
                        },
                    propagateMinConstraints = look.itemHeight != null,
                ) { ChildRef(model.slides[page]) }
            }
            if (!model.controls && !model.showIndicator) CarouselQuietAnnouncement(current, count)
        }
        val dots = @Composable {
            LookDots(
                look.indicator.orEmpty(),
                count,
                current,
                Modifier.testTag(SectionLookParts.DOTS).semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite },
            )
        }
        if (model.controls) {
            // The controls span the carousel's width: the inset is the items' alone (the canvas's buttons sit at its edges).
            ExactRow(Modifier.fillRoom().exactPadding(top = look.indicatorGap), align = CrossAlign.CENTER) {
                CarouselButton(look, look.previous, G4Strings.PREVIOUS_SLIDE, current > 0, SectionLookParts.PREVIOUS, "previous") { go(current - 1) }
                ExactCentred(Modifier.autoChild(FILL_REST)) {
                    if (model.showIndicator) dots()
                    else StyledWords(G4Strings.slide(current, count), look.status, Modifier.testTag(SectionLookParts.STATUS).politeStatus().inkLook("status", look.status.color), maxLines = 1)
                }
                CarouselButton(look, look.next, G4Strings.NEXT_SLIDE, current < count - 1, SectionLookParts.NEXT, "next") { go(current + 1) }
            }
        } else if (model.showIndicator) {
            ExactCentred(Modifier.fillRoom().exactPadding(top = look.indicatorGap)) { dots() }
        }
    }
}

/** A carousel's previous or next button: the `controls` box round its glyph, its `disabled` partner at its end. */
@Composable
private fun CarouselButton(look: CarouselLook, glyph: String, name: String, enabled: Boolean, tag: String, part: String, onClick: () -> Unit) {
    val box = if (enabled) look.controlBox else look.controlBox.over(look.disabled, look.reader)
    val ink = (if (!enabled) look.disabledIcon else null) ?: look.icon.color ?: LocalOrchelContentColor.current
    val face = ButtonFace(box, ink, look.pressed, disabledState(look.disabled))
    LookedButtonFrame(face, enabled, onClick, Modifier.testTag(tag).semantics { contentDescription = name }, part = part) {
        AutoLayout(StackAxis.STACK, box.copy(fill = null, border = null, shadow = null)) { LookGlyph(glyph, look.icon.size, ink) }
    }
}

// -- Steps -------------------------------------------------------------------------------------------

/** A step's look in one state (`states.<state>` over the look's). */
private class StepFace(
    val size: Float,
    val radius: Corners,
    val fill: Color?,
    val fillSource: FillPaint?,
    val border: BorderSpec?,
    val shadow: ShadowSpec?,
    val content: String,
    val glyph: String?,
    val text: TypeSpec,
    val icon: IconSpec,
    val title: TypeSpec,
    val description: TypeSpec,
    val caption: TypeSpec,
    val connector: Color?,
)

/** A Steps' look, read once. */
private class StepsLook(raw: Map<*, *>, private val reader: StyleReader) {
    private val marker = raw["marker"] as? Map<*, *>
    private val states = raw["states"] as? Map<*, *>
    private val connectorRaw = raw["connector"] as? Map<*, *>
    val thickness = StyleReader.number(connectorRaw?.get("thickness")) ?: 2f
    val connectorGap = StyleReader.number(connectorRaw?.get("gap")) ?: 0f
    val connectorRadius = StyleReader.number(connectorRaw?.get("radius")) ?: 0f
    val connectorColour = reader.names.colour(connectorRaw?.get("color"))
    val title = reader.type(raw["title"] as? Map<*, *>)
    val description = reader.type(raw["description"] as? Map<*, *>)
    val caption = reader.type(raw["caption"] as? Map<*, *>)
    val labelGap = StyleReader.number(raw["labelGap"]) ?: 0f
    val textGap = StyleReader.number(raw["textGap"]) ?: 0f
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val alignStart = raw["align"] == "start"

    private val faces = HashMap<StepState, StepFace>()

    fun face(state: StepState): StepFace = faces.getOrPut(state) {
        val s = states?.get(state.wire) as? Map<*, *>
        val markerBox = reader.box(marker.orEmpty()).over(s, reader)
        val text = reader.type(marker?.get("text") as? Map<*, *>)
        val icon = reader.icon(marker?.get("icon") as? Map<*, *>)
        StepFace(
            size = StyleReader.number(s?.get("size")) ?: StyleReader.number(marker?.get("size")) ?: 24f,
            radius = Corners.of(StyleReader.number(marker?.get("radius")) ?: 0f),
            fill = markerBox.fill,
            fillSource = markerBox.fillSource,
            border = markerBox.border,
            shadow = markerBox.shadow,
            content = s?.get("content") as? String ?: if (state == StepState.DONE || state == StepState.ERROR) "glyph" else "number",
            glyph = s?.get("glyph") as? String ?: when (state) {
                StepState.DONE -> iconRole("check")
                StepState.ERROR -> iconRole("error")
                else -> null
            },
            text = reader.names.colour(s?.get("text"))?.let { text.copy(color = it) } ?: text,
            icon = reader.names.colour(s?.get("icon"))?.let { icon.copy(color = it) } ?: icon,
            title = reader.names.colour(s?.get("title"))?.let { title.copy(color = it) } ?: title,
            description = reader.names.colour(s?.get("description"))?.let { description.copy(color = it) } ?: description,
            caption = reader.names.colour(s?.get("caption"))?.let { caption.copy(color = it) } ?: caption,
            connector = reader.names.colour(s?.get("connector")) ?: connectorColour,
        )
    }
}

/** Where a looked Steps' markers were placed, read when its connectors are drawn. */
private class MarkerPlaces(n: Int) {
    val rects = Array(n) { Rect.Zero }
}

/**
 * Steps drawn by their [raw] look: each step's marker (its state's size, fill, edge, shadow and content:
 * the number, a glyph or nothing) and words (title, description and caption, `textGap` apart, in the
 * state's colours), `labelGap` from the marker; the connector from each marker to the next on their
 * centre line (`gap` from each marker's edge), in the colour of the step it leaves. Across, the steps
 * share the width equally, the words under the marker (`align`); down, the words beside the markers,
 * each step at least its marker's height and `gap` from the next. Each step is the pack's one node,
 * "Step n of m: title, state", in a list of known size.
 */
@Composable
internal fun LookSteps(model: StepsModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { StepsLook(raw, StyleReader(names)) }
    val n = model.titles.size
    val places = remember(n) { MarkerPlaces(n) }
    val density = LocalDensity.current
    val connectors = Modifier.drawBehind {
        for (i in 0 until n - 1) {
            val a = places.rects[i]
            val b = places.rects[i + 1]
            val color = look.face(model.stateOf(i)).connector ?: continue
            val t = look.thickness.dp.toPx()
            val g = look.connectorGap.dp.toPx()
            val r = look.connectorRadius.dp.toPx()
            if (model.vertical) {
                val top = a.bottom + g
                val bottom = b.top - g
                if (bottom > top) drawRoundRect(color, Offset(a.center.x - t / 2f, top), Size(t, bottom - top), CornerRadius(r, r))
            } else {
                val (left, right) = if (a.center.x <= b.center.x) (a.right + g) to (b.left - g) else (b.right + g) to (a.left - g)
                if (right > left) drawRoundRect(color, Offset(left, a.center.y - t / 2f), Size(right - left, t), CornerRadius(r, r))
            }
        }
    }
    val reports = Modifier.reportLooks {
        val first = look.face(model.stateOf(0))
        val currentIndex = (0 until n).firstOrNull { model.stateOf(it) == StepState.CURRENT }
        listOfNotNull(
            partLookOf("marker", first.radius, first.fill, first.fillSource, first.border, first.shadow),
            currentIndex?.let { look.face(StepState.CURRENT).let { c -> partLookOf("current", c.radius, c.fill, c.fillSource, c.border, c.shadow) } },
            first.connector?.takeIf { n > 1 }?.let { PartLook("connector", fill = it, source = mapOf("fill" to PROPERTY)) },
            PartLook("title", ink = first.title.color, source = if (first.title.color != null) mapOf("ink" to PROPERTY) else emptyMap()),
        )
    }
    val list = Modifier.semantics { collectionInfo = CollectionInfo(rowCount = n, columnCount = 1) }
    val own = remember { ExactSize() }
    Layout(
        content = {
            for (i in 0 until n) {
                val face = look.face(model.stateOf(i))
                StepMarker(face, i, Modifier.onPlaced { places.rects[i] = it.boundsInParent() })
                StepWords(model, i, face, look, if (model.vertical) Justify.START else if (look.alignStart) Justify.START else Justify.CENTER)
            }
        },
        modifier = modifier.fillRoom().then(list).then(reports).then(connectors).reportsExact(own),
        measurePolicy = object : MeasurePolicy {
            // Its height at a width from its parts' own (one-layout-engine: a region asks it before placing it).
            fun height(measurables: List<IntrinsicMeasurable>, width: Int): Int {
                if (width == Constraints.Infinity || n == 0) return 0
                val d = density.density
                val mw = FloatArray(n) { measurables[2 * it].maxIntrinsicWidth(Constraints.Infinity).toFloat() }
                val mh = FloatArray(n) { measurables[2 * it].maxIntrinsicHeight(mw[it].roundToInt()).toFloat() }
                val labelGap = look.labelGap * d
                return if (model.vertical) {
                    val words = (width - (mw.max() + labelGap).roundToInt()).coerceAtLeast(0)
                    val heights = FloatArray(n) { maxOf(mh[it], measurables[2 * it + 1].maxIntrinsicHeight(words).toFloat()) }
                    (heights.sum() + look.gap * d * (n - 1)).roundToInt()
                } else {
                    val share = width.toFloat() / n
                    val wh = FloatArray(n) { measurables[2 * it + 1].maxIntrinsicHeight((share * (it + 1)).roundToInt() - (share * it).roundToInt()).toFloat() }
                    (if (look.alignStart) (0 until n).maxOf { mh[it] + labelGap + wh[it] } else mh.max() + labelGap + wh.max()).roundToInt()
                }
            }

            fun width(measurables: List<IntrinsicMeasurable>, least: Boolean): Int {
                if (n == 0) return 0
                fun w(i: Int) = if (least) measurables[i].minIntrinsicWidth(Constraints.Infinity) else measurables[i].maxIntrinsicWidth(Constraints.Infinity)
                val markers = (0 until n).maxOf { w(2 * it) }
                val words = (0 until n).maxOf { w(2 * it + 1) }
                return if (model.vertical) markers + (look.labelGap * density.density).roundToInt() + words else n * maxOf(markers, words)
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = height(measurables, width)
            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = height(measurables, width)
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = width(measurables, true)
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = width(measurables, false)

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                // Every size and gap in exact px, rounded once where a part is placed (the proof gate).
                val width = constraints.maxWidth
                val labelGap = look.labelGap * density.density
                fun h(i: Int, p: androidx.compose.ui.layout.Placeable) = measurables[i].exact(p.height, width = false)
                fun w(i: Int, p: androidx.compose.ui.layout.Placeable) = measurables[i].exact(p.width, width = true)
                own.width = width.toFloat()
                return if (model.vertical) {
                    val markers = (0 until n).map { measurables[2 * it].measure(Constraints()) }
                    val mw = FloatArray(n) { w(2 * it, markers[it]) }
                    val mh = FloatArray(n) { h(2 * it, markers[it]) }
                    val column = mw.max()
                    val wordsWidth = (width - (column + labelGap).roundToInt()).coerceAtLeast(0)
                    val words = (0 until n).map { measurables[2 * it + 1].measure(Constraints(minWidth = wordsWidth, maxWidth = wordsWidth)) }
                    val wh = FloatArray(n) { h(2 * it + 1, words[it]) }
                    val gap = look.gap * density.density
                    val heights = FloatArray(n) { maxOf(mh[it], wh[it]) }
                    val total = heights.sum() + gap * (n - 1).coerceAtLeast(0)
                    own.height = total
                    layout(width, total.roundToInt()) {
                        var y = 0f
                        for (i in 0 until n) {
                            markers[i].placeRelative(((column - mw[i]) / 2f).roundToInt(), y.roundToInt())
                            words[i].placeRelative((column + labelGap).roundToInt(), y.roundToInt())
                            y += heights[i] + gap
                        }
                    }
                } else {
                    val share = width.toFloat() / n
                    val markers = (0 until n).map { measurables[2 * it].measure(Constraints()) }
                    val mw = FloatArray(n) { w(2 * it, markers[it]) }
                    val mh = FloatArray(n) { h(2 * it, markers[it]) }
                    val words = (0 until n).map { val s = (share * (it + 1)).roundToInt() - (share * it).roundToInt(); measurables[2 * it + 1].measure(Constraints(minWidth = s, maxWidth = s)) }
                    val wh = FloatArray(n) { h(2 * it + 1, words[it]) }
                    // Centred, the markers share one centre line and the words start under the tallest. census-batch-8:
                    // at their share's start (`align: start`) each step is a column of its own, as the Canvas draws it:
                    // its marker at the top (a larger current one no lower), the connector's gap in from the share's
                    // start, its words its label gap under its own marker at the share's start.
                    val gapBefore = if (look.alignStart) look.connectorGap * density.density else 0f
                    val line = mh.max()
                    val height = if (look.alignStart) (0 until n).maxOfOrNull { mh[it] + labelGap + wh[it] } ?: 0f
                    else line + labelGap + (wh.maxOrNull() ?: 0f)
                    own.height = height
                    layout(width, height.roundToInt()) {
                        for (i in 0 until n) {
                            val x = share * i
                            val mx = if (look.alignStart) x + gapBefore else x + (share - mw[i]) / 2f
                            if (look.alignStart) {
                                markers[i].placeRelative(mx.roundToInt(), 0)
                                words[i].placeRelative(x.roundToInt(), (mh[i] + labelGap).roundToInt())
                            } else {
                                markers[i].placeRelative(mx.roundToInt(), ((line - mh[i]) / 2f).roundToInt())
                                words[i].placeRelative(x.roundToInt(), (line + labelGap).roundToInt())
                            }
                        }
                    }
                }

            }
        },
    )
}

/** A step's marker: its box in its state and the number, the glyph or nothing; one node with the step's words. */
@Composable
private fun StepMarker(face: StepFace, index: Int, modifier: Modifier) {
    Box(
        modifier.exactSize(face.size, face.size).testTag(SectionLookParts.MARKER).clearAndSetSemantics { }
            .designedBox(null, face.radius, face.fill, face.fillSource, face.border, face.shadow),
        contentAlignment = Alignment.Center,
    ) {
        when (face.content) {
            "glyph" -> face.glyph?.let { LookGlyph(it, face.icon.size, face.icon.color ?: face.text.color, Modifier.testTag(LookParts.ICON)) }
            "number" -> StyledWords("${index + 1}", face.text, Modifier.testTag(PickerLookParts.VALUE), maxLines = 1)
        }
    }
}

/** A step's words: title, description and caption `textGap` apart, one node with the step's marker. */
@Composable
private fun StepWords(model: StepsModel, index: Int, face: StepFace, look: StepsLook, align: Justify) {
    val item = model.items[index]
    val horizontal = when (align) {
        Justify.CENTER -> Alignment.CenterHorizontally
        else -> Alignment.Start
    }
    ExactColumn(
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = model.spoken(index)
            collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
        },
        gap = look.textGap,
        align = horizontal.cross(),
    ) {
        // Down, the words fill the rest of the row beside their marker; across, they hug, centred in their share.
        val fill = if (model.vertical) Modifier.fillRoom() else Modifier
        StyledWords(model.titles[index], face.title, fill.testTag(LookParts.TITLE), align = align)
        item.description?.let { StyledWords(it, face.description, fill.testTag(LookParts.DESCRIPTION), align = align) }
        item.caption?.let { StyledWords(it, face.caption, fill.testTag(SectionLookParts.CAPTION), align = align) }
    }
}

// -- Tooltip -----------------------------------------------------------------------------------------

/** A Tooltip's look, read once. */
private class TooltipLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw)
    val maxWidth = StyleReader.number(raw["maxWidth"])
    val text = reader.type(raw["text"] as? Map<*, *>)
    private val arrow = raw["arrow"] as? Map<*, *>
    val arrowWidth = StyleReader.number(arrow?.get("width"))?.takeIf { arrow != null } ?: 0f
    val arrowHeight = StyleReader.number(arrow?.get("height"))?.takeIf { arrow != null } ?: 0f
    val offset = StyleReader.number(raw["offset"]) ?: 0f
}

/**
 * A Tooltip whose bubble is drawn by its [raw] look: its greatest width, padding, fill, radius, edge,
 * shadow and words, and an arrow (`arrow`'s base and height) on its side toward the anchor, pointing at
 * the anchor's centre, `offset` from the anchor's edge. Which side and its alignment to the screen's
 * edges are the overlay's, when and for how long the pack's (a long press, the timer, drawn open on the
 * canvas); its words are also the anchor's description.
 */
@Composable
internal fun A2uiComponentScope.LookTooltip(properties: A2uiComponentProperties, anchorId: String, raw: Map<*, *>, modifier: Modifier) {
    val tip = properties.bind(G3Properties.tipText).orEmpty()
    val recipe = recipe("Tooltip", null, setOf("open"))
    var open by remember { mutableStateOf(false) }
    OpensWhenDrawnOpen { open = true }
    val trigger = rememberOverlayTrigger()
    // A looked Tooltip is a frame of its anchor's size (the canvas's): the long press still answers at the
    // platform's touch size, which Compose's pointer input extends round a smaller node without moving the layout.
    TooltipAnchor(tip, trigger, 0.dp, 0.dp, onShow = { open = true }, modifier = modifier) { G3Child(anchorId) }
    TipTimer(open) { open = false }
    Overlay(open, onDismiss = { open = false }, kind = OverlayKind.TOOLTIP, trigger = trigger, below = raw["side"] == "below") {
        val names = currentStyleNames()
        val look = remember(raw, names) { TooltipLook(raw, StyleReader(names)) }
        val outer = recipe.part("tipOuter")
        // Where the bubble landed against its anchor: below it (the arrow on top) or above (at the bottom), and the anchor's centre across it.
        var below by remember { mutableStateOf(false) }
        var pointAt by remember { mutableStateOf<Float?>(null) }
        val reach = look.arrowHeight + look.offset
        val fill = look.box.fill ?: Color.Transparent
        Box(
            Modifier
                .padding(horizontal = outer.paddingX)
                .then(if (look.maxWidth != null) Modifier.widthIn(max = look.maxWidth.dp) else Modifier)
                .overlayPanel()
                .padding(top = if (below) reach.dp else 0.dp, bottom = if (below) 0.dp else reach.dp)
                .onGloballyPositioned { c ->
                    val bubble = c.boundsInWindow()
                    val at = trigger.bounds ?: return@onGloballyPositioned
                    below = bubble.top >= at.center.y
                    pointAt = at.center.x - bubble.left
                }
                // The arrow over the bubble's shadow (drawn after it, as the canvas's arrow layer follows its box).
                .drawWithContent {
                    drawContent()
                    val x = pointAt ?: return@drawWithContent
                    if (look.arrowWidth <= 0f || look.arrowHeight <= 0f) return@drawWithContent
                    val w = look.arrowWidth.dp.toPx()
                    val h = look.arrowHeight.dp.toPx()
                    val cx = x.coerceIn(w / 2f, (size.width - w / 2f).coerceAtLeast(w / 2f))
                    val path = Path().apply {
                        if (below) {
                            moveTo(cx - w / 2f, 0f); lineTo(cx, -h); lineTo(cx + w / 2f, 0f)
                        } else {
                            moveTo(cx - w / 2f, size.height); lineTo(cx, size.height + h); lineTo(cx + w / 2f, size.height)
                        }
                        close()
                    }
                    drawPath(path, fill)
                }
                .testTag(SectionLookParts.BUBBLE)
                .reportLooks {
                    listOfNotNull(
                        partLookOf("bubble", look.box.radius, look.box.fill, look.box.fillSource, look.box.border, look.box.shadow),
                        if (look.arrowWidth > 0f && look.arrowHeight > 0f) PartLook("arrow", fill = look.box.fill, source = if (look.box.fill != null) mapOf("fill" to PROPERTY) else emptyMap()) else null,
                        PartLook("text", ink = look.text.color, source = if (look.text.color != null) mapOf("ink" to PROPERTY) else emptyMap()),
                    )
                },
        ) {
            AutoLayout(StackAxis.ROW, look.box.copy(width = null), Modifier.styledBox(look.box.copy(width = null), null)) {
                StyledWords(tip, look.text, Modifier.autoChild(FILL_REST).testTag(SectionLookParts.TEXT))
            }
        }
    }
}

// -- Toolbar -----------------------------------------------------------------------------------------

/**
 * A Toolbar drawn by its [raw] look: the bar (width, least height, padding, fill, radius, edge, shadow)
 * holding its controls in order, `gap` apart along it by `justify` and centred across it, each with its
 * own look. One group read in order; a hugging bar scrolls sideways when its controls do not fit.
 */
@Composable
internal fun A2uiComponentScope.LookToolbar(children: List<A2uiComponentReference>, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val box = remember(raw, names) { StyleReader(names).box(raw, Justify.START, CrossAlign.CENTER).copy(align = CrossAlign.CENTER) }
    val scope = this
    val drawn = rememberDrawnBox()
    val bar = @Composable { m: Modifier ->
        AutoLayout(StackAxis.ROW, box, m.testTag(SectionLookParts.CONTAINER).styledBox(box).drawnHere(drawn).drawnAt(drawn)) {
            for (child in children) key(child.id, child.baseDataPath) {
                val state = scope.observeA2uiComponentState(child)
                scope.ChildRef(child, Modifier.autoChild(ChildBox.of(state)))
            }
        }
    }
    if (box.width == null) {
        // The bar's exact size handed through the scrolling row (the proof gate).
        val relay = remember { ExactSize() }
        Row(modifier.fillRoom().semantics { isTraversalGroup = true }.horizontalScroll(rememberScrollState()).reportsExact(relay)) { bar(Modifier.feedsExact(relay)) }
    } else {
        bar(modifier.semantics { isTraversalGroup = true }.then(if (box.width == StyleLength.Fill) Modifier.fillRoom() else Modifier))
    }
}

// -- SplitButton -------------------------------------------------------------------------------------

/** A SplitButton's look, read once. */
private class SplitLook(raw: Map<*, *>, val reader: StyleReader) {
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val divider = RuleSpec.of(raw["divider"], reader)
    val primary = ButtonFace((raw["primary"] as? Map<*, *>).orEmpty(), reader)
    val trailing = ButtonFace((raw["trailing"] as? Map<*, *>).orEmpty(), reader)
    private val chevron = raw["chevron"] as? Map<*, *>
    val glyph = chevron?.get("glyph") as? String ?: iconRole("expandMore")
    val chevronSize = StyleReader.number(chevron?.get("size"))
    val chevronColour = reader.names.colour(chevron?.get("color"))
    val chevronDisabled = reader.names.colour(chevron?.get("disabled"))
    val expanded = raw["expanded"] as? Map<*, *>
    val expandedChevron = reader.names.colour(expanded?.get("chevron"))
    val expandedGlyph = expanded?.get("glyph") as? String
}

/**
 * A SplitButton's two parts drawn by its [raw] look, `gap` apart with the `divider` centred between them:
 * the main part (`primary`, a ButtonLook round its child) and the menu part (`trailing` round the
 * chevron; while its menu is open, `expanded` over it and the chevron turned half a turn or
 * `expanded.glyph`), each with its pressed and disabled partners. Each keeps the pack's behaviour: the
 * main action, the menu part named More options with its expanded state, anchoring the pack's menu.
 */
@Composable
internal fun LookSplitButton(model: SplitButtonModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { SplitLook(raw, StyleReader(names)) }
    val places = remember { mutableStateListOf(Rect.Zero, Rect.Zero) }
    val rule = look.divider
    val trailing = if (model.open) look.trailing.copy(box = look.trailing.box.over(look.expanded, look.reader)) else look.trailing
    val chevronInk = (if (!model.enabled) look.chevronDisabled else null) ?: (if (model.open) look.expandedChevron else null) ?: look.chevronColour
    val glyph = if (model.open) look.expandedGlyph ?: look.glyph else look.glyph
    val turn by animateFloatAsState(if (model.open && look.expandedGlyph == null) 180f else 0f, label = "chevron")
    ExactRow(
        modifier
            .reportLooks { listOfNotNull(rule?.look("divider"), PartLook("chevron", ink = chevronInk, glyph = com.orchel.catalog.icons.iconKeyName(glyph), source = buildMap { if (chevronInk != null) put("ink", PROPERTY); put("glyph", PROPERTY) })) }
            .drawWithContent {
                drawContent()
                if (rule == null) return@drawWithContent
                val (a, b) = places[0] to places[1]
                verticalRule(rule, (a.right + b.left) / 2f, minOf(a.top, b.top), maxOf(a.bottom, b.bottom))
            },
        gap = look.gap,
        align = CrossAlign.CENTER,
    ) {
        LookedButtonFrame(look.primary, model.enabled, model.onPrimary, Modifier.testTag(SectionLookParts.PRIMARY).onPlaced { places[0] = it.boundsInParent() }, part = "primary") {
            AutoLayout(StackAxis.ROW, look.primary.box.copy(fill = null, border = null, shadow = null)) {
                ChildContent(model.label, Modifier.autoChild(ChildBox.of(model.label)))
            }
        }
        LookedButtonFrame(
            trailing,
            model.enabled,
            model.toggle,
            Modifier.testTag(SectionLookParts.TRAILING).overlayTrigger(model.trigger).semantics { model.trailingSemantics(this) }.onPlaced { places[1] = it.boundsInParent() },
            part = "trailing",
        ) { ink ->
            AutoLayout(StackAxis.ROW, trailing.box.copy(fill = null, border = null, shadow = null)) {
                LookGlyph(glyph, look.chevronSize, chevronInk ?: ink, Modifier.testTag(SectionLookParts.CHEVRON).rotate(turn))
            }
        }
    }
}

// -- ButtonGroup -------------------------------------------------------------------------------------

/** A looked ButtonGroup's word to one of its buttons: its place, the inner corners, the words' colour and the selected partner. */
internal class ButtonGroupFace(
    private val item: ButtonGroupItem,
    private val innerRadius: Float?,
    private val content: Color?,
    private val selected: Map<*, *>?,
    private val reader: StyleReader,
    private val selections: SnapshotStateMap<Int, Boolean>,
) {
    /** The button says whether it is selected, so no divider is painted beside it. */
    fun report(isSelected: Boolean) {
        if (selections[item.index] != isSelected) selections[item.index] = isSelected
    }

    /** [face] in the group: the selected partner's keys over a selected button's look, the group's words' colour over an unselected one's, a connected group's inner corners. */
    fun over(face: ButtonFace, isSelected: Boolean): ButtonFace {
        var box = face.box
        var ink = face.content
        if (isSelected && selected != null) {
            box = box.over(selected, reader)
            ink = reader.names.colour(selected["content"]) ?: ink
        } else if (!isSelected && content != null) {
            ink = content
        }
        val inner = innerRadius
        if (item.connected && inner != null && item.count > 1) {
            val r = box.radius
            box = box.copy(
                radius = when {
                    item.first -> Corners(r.topLeft, inner, inner, r.bottomLeft)
                    item.last -> Corners(inner, r.topRight, r.bottomRight, inner)
                    else -> Corners.of(inner)
                },
            )
        }
        return face.copy(box = box, content = ink)
    }
}

/** The group face the Button being drawn takes; null outside a looked ButtonGroup. */
internal val LocalButtonGroupFace = staticCompositionLocalOf<ButtonGroupFace?> { null }

/**
 * A ButtonGroup drawn by its [raw] look: the container (padding, gap, fill, radius, edge, shadow) round
 * its buttons in a row, each with its own look; `connected`, the corners where two meet at `innerRadius`;
 * a `divider` centred in each gap except beside a selected button; `content` over every unselected
 * button's words and `selected` over a selected button's look. A traversal group.
 */
@Composable
internal fun A2uiComponentScope.LookButtonGroup(references: List<A2uiComponentReference>, connected: Boolean, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val reader = remember(names) { StyleReader(names) }
    val box = remember(raw, names) { reader.box(raw, Justify.START, CrossAlign.CENTER) }
    val rule = remember(raw, names) { RuleSpec.of(raw["divider"], reader) }
    val innerRadius = StyleReader.number(raw["innerRadius"])
    val content = remember(raw, names) { names.colour(raw["content"]) }
    val selectedRaw = raw["selected"] as? Map<*, *>
    val selections = remember { mutableStateMapOf<Int, Boolean>() }
    val count = references.size
    val places: SnapshotStateList<Rect> = remember(count) { mutableStateListOf<Rect>().apply { repeat(count) { add(Rect.Zero) } } }
    val states = references.map { observeA2uiComponentState(it) }
    val fills = states.any { ChildBox.of(it).let { c -> c.fillWidth || c.grow != null } }
    val shown = if (fills) box.copy(width = StyleLength.Fill) else box
    val firstSelected = (0 until count).firstOrNull { selections[it] == true }
    val scope = this
    AutoLayout(
        StackAxis.ROW,
        shown,
        modifier.testTag(SectionLookParts.CONTAINER).semantics { isTraversalGroup = true }
            .then(if (fills) Modifier.fillRoom() else Modifier)
            .styledBox(shown, null)
            .reportLooks {
                // One report for the node: the container, the divider and the selected partner.
                listOfNotNull(
                    partLookOf("container", shown.radius, shown.fill, shown.fillSource, shown.border, shown.shadow),
                    rule?.look("divider")?.takeIf { count > 1 },
                    firstSelected?.let { selectedRaw?.let { s -> box.copy(fill = null, border = null, shadow = null).over(s, reader) }?.let { b -> partLookOf("selected", b.radius, b.fill, b.fillSource, b.border, b.shadow) } },
                )
            }
            .drawWithContent {
                drawContent()
                if (rule == null) return@drawWithContent
                for (i in 0 until count - 1) {
                    if (selections[i] == true || selections[i + 1] == true) continue
                    val a = places[i]
                    val b = places[i + 1]
                    verticalRule(rule, (a.right + b.left) / 2f, minOf(a.top, b.top), maxOf(a.bottom, b.bottom))
                }
            },
    ) {
        states.forEachIndexed { index, state ->
            key(references[index].id, references[index].baseDataPath) {
                val item = remember(index, count, connected) { ButtonGroupItem(index, count, connected) }
                val face = ButtonGroupFace(item, innerRadius, content, selectedRaw, reader, selections)
                CompositionLocalProvider(LocalButtonGroupItem provides item, LocalButtonGroupFace provides face) {
                    scope.ChildRef(references[index], Modifier.autoChild(ChildBox.of(state)).onPlaced { places[index] = it.boundsInParent() })
                }
            }
        }
    }
}

// -- Skeleton ----------------------------------------------------------------------------------------

/**
 * A Skeleton drawn by its [raw] look: lines (`lineHeight` high, `lineGap` apart, the last `lastLine` of
 * the others' width), a rectangle (`width` by `height`) or a circle (`height` across), in `fill` with
 * `radius`, the pack's sweep in `shimmer` (static under reduced motion); what the look does not say the
 * pack's. Hidden from accessibility.
 */
@Composable
internal fun LookSkeleton(shape: SkeletonShape, lines: Int, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val recipe = recipe("Skeleton", states = setOf("busy"))
    val part = recipe.part(when (shape) {
        SkeletonShape.Text -> "placeholderText"
        SkeletonShape.Rect -> "placeholderRect"
        SkeletonShape.Circle -> "placeholderCircle"
    })
    val fill = names.colour(raw["fill"]) ?: part.background
    val shimmer = names.colour(raw["shimmer"]) ?: part.overlay
    val radius = StyleReader.number(raw["radius"])
    val corners = radius?.let { Corners.of(it) }
    val form = corners?.shape() ?: if (shape == SkeletonShape.Circle) androidx.compose.foundation.shape.CircleShape else part.shape
    val width = StyleReader.length(raw["width"])
    val height = StyleReader.number(raw["height"])
    val hidden = modifier.clearAndSetSemantics { hideFromAccessibility() }
    val report = Modifier.testTag(SectionLookParts.PLACEHOLDER).reportLooks {
        listOfNotNull(partLookOf("placeholder", corners ?: Corners.ZERO, fill, if (raw["fill"] != null) raw["fill"]?.let(StyleReader(names)::fillPaint) else null, null, null))
    }
    val sized = { m: Modifier, own: androidx.compose.ui.unit.Dp ->
        when (width) {
            StyleLength.Fill -> m.fillRoom()
            is StyleLength.Fixed -> m.width(width.dp.dp)
            else -> if (own.value.isFinite() && own.value > 0f) m.width(own) else m
        }
    }
    when (shape) {
        SkeletonShape.Text -> {
            val packLine = with(LocalDensity.current) { part.type.lineHeight.toDp() }
            val lineHeight = StyleReader.number(raw["lineHeight"])?.dp ?: (packLine * 0.66f)
            val lineGap = StyleReader.number(raw["lineGap"])?.dp ?: (packLine / 3)
            val last = StyleReader.number(raw["lastLine"]) ?: 0.6f
            ExactColumn(sized(hidden.ownSize(width = width != StyleLength.Fill && (width != null || part.width.value.isFinite()), height = false), part.width), gap = lineGap.value) {
                for (line in 0 until lines) {
                    val share = if (line == lines - 1 && lines > 1) last else 1f
                    // Each line spans the column and draws its share of it from the start.
                    Box(Modifier.fillRoom().exactHeight(lineHeight.value)) {
                        Box(Modifier.fillMaxWidth(share).fillMaxHeight().then(if (line == 0) report else Modifier.testTag(SectionLookParts.PLACEHOLDER)).skeletonFill(fill, shimmer, form))
                    }
                }
            }
        }
        SkeletonShape.Rect -> {
            val h = height?.dp ?: part.height
            val own = width != StyleLength.Fill
            ExactBox(sized(hidden.ownSize(own, true), part.width)) { Box(sized(report, part.width).exactHeight(h.value).skeletonFill(fill, shimmer, form)) }
        }
        SkeletonShape.Circle -> {
            val d = height?.dp ?: part.height
            ExactBox(hidden.ownSize(true, true)) { Box(report.exactSize(d.value, d.value).skeletonFill(fill, shimmer, form)) }
        }
    }
}

// -- Link --------------------------------------------------------------------------------------------


/**
 * Presses on [this] and its children told to [interactions] without consuming them: a Link's words carry
 * a `LinkAnnotation` (so it is announced as a link), whose own pointer handling takes the touch before the
 * row's `clickable` sees it, so the row's pressed partner would never show. Read in the initial pass.
 */
private fun Modifier.sharesPresses(interactions: MutableInteractionSource): Modifier = pointerInput(interactions) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val press = PressInteraction.Press(down.position)
        interactions.tryEmit(press)
        var up: PointerInputChange? = null
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) { up = change; break }
        }
        interactions.tryEmit(if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press))
    }
}

/**
 * A Link drawn by its [raw] look: its words in `text` (no underline), an optional glyph after them
 * (`icon`, `gap` from them), pressed in `pressed`'s colour and opacity (absent, the platform's press
 * feedback), disabled in `disabled`'s (absent, at the pack's disabled opacity). It keeps the pack's
 * link: the words exposed as a link, the row the target naming the host, a refused URL plain text.
 */
@Composable
internal fun LookLink(model: LinkModel, enabled: Boolean, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val reader = remember(names) { StyleReader(names) }
    val text = remember(raw, names) { reader.type(raw["text"] as? Map<*, *>) }
    val iconRaw = raw["icon"] as? Map<*, *>
    val glyph = iconRaw?.let { it["glyph"] as? String ?: iconRole("openInNew") }
    val iconSize = StyleReader.number(iconRaw?.get("size"))
    val iconColour = names.colour(iconRaw?.get("color"))
    val iconGap = StyleReader.number(iconRaw?.get("gap")) ?: 0f
    val pressedRaw = raw["pressed"] as? Map<*, *>
    val disabledRaw = raw["disabled"] as? Map<*, *>
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val host = model.host?.takeIf { enabled }
    val opacity = LocalOrchelTokens.current.opacity
    val base = text.color ?: LocalOrchelContentColor.current
    val ink = when {
        !enabled -> names.colour(disabledRaw?.get("color")) ?: base
        pressed -> names.colour(pressedRaw?.get("color")) ?: base
        else -> base
    }
    val glyphInk = when {
        !enabled -> names.colour(disabledRaw?.get("color")) ?: iconColour ?: base
        pressed -> names.colour(pressedRaw?.get("color")) ?: iconColour ?: base
        else -> iconColour ?: base
    }
    val alpha = when {
        !enabled -> if (disabledRaw == null) opacity.disabled else StyleReader.number(disabledRaw["opacity"]) ?: 1f
        pressed -> StyleReader.number(pressedRaw?.get("opacity")) ?: 1f
        else -> 1f
    }
    val ring = packFocusRing("Link", "label")
    val target = if (host != null) {
        Modifier.lookFocusRing(focusVisible(interactions), ring, Corners.ZERO).sharesPresses(interactions).clickable(
            interactionSource = interactions,
            // Absent `pressed`, the platform's press feedback; given, the look's colours alone.
            indication = if (pressedRaw == null) recipe("Link").indication("label") else null,
            onClickLabel = com.orchel.catalog.extension.linkClickLabel(host),
            onClick = model.open,
        )
    } else {
        Modifier.semantics(mergeDescendants = true) { if (!enabled) disabled() }
    }
    val density = LocalDensity.current
    val drawnText = remember(model.text, host, text.case) {
        val shown = cased(model.text, text.case)
        if (host == null) buildAnnotatedString { append(shown) }
        else buildAnnotatedString { withLink(LinkAnnotation.Clickable(LINK_TAG, null) { model.open() }) { append(shown) } }
    }
    val direction = LocalLayoutDirection.current
    val style = remember(text, density, ink, direction) { styledTextStyle(text, Justify.START, density, ink, direction).copy(color = ink) }
    val lines = remember { IntArray(1) { 1 } }
    ExactRow(
        modifier.ownSize().then(target).lookOpacity(alpha),
        gap = iconGap,
        align = CrossAlign.CENTER,
    ) {
        BasicText(
            drawnText,
            Modifier.testTag(SectionLookParts.TEXT).readAsWritten(model.text, drawnText.text).exactLines(text, lines, density).inkLook("text", ink),
            style = style,
            onTextLayout = { lines[0] = it.lineCount },
        )
        if (glyph != null) LookGlyph(glyph, iconSize, glyphInk, Modifier.testTag(LookParts.ICON).inkLook("icon", glyphInk, glyph))
    }
}

// -- Countdown ---------------------------------------------------------------------------------------

/** A Countdown's look, read once. */
private class CountdownLook(raw: Map<*, *>, reader: StyleReader) {
    val digits = reader.type(raw["digits"] as? Map<*, *>)
    val units = reader.type(raw["units"] as? Map<*, *>)
    val unitGap = StyleReader.number(raw["unitGap"]) ?: 0f
    val unitBelow = raw["unitSide"] == "below"
    /** design-run-fixes: where a word after its figures stands across them: their boxes' middles level, else their feet. */
    val unitAlign = if (raw["unitAlign"] == "center") CrossAlign.CENTER else CrossAlign.END
    private val separatorRaw = raw["separator"] as? Map<*, *>
    val separator = (separatorRaw?.get("text") as? Map<*, *>)?.let { reader.type(it) } ?: digits
    val separatorHidden = separatorRaw?.get("hidden") == true
    private val boxRaw = raw["box"] as? Map<*, *>
    val box = boxRaw?.let { reader.box(it, Justify.CENTER, CrossAlign.CENTER) }
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val done = (raw["done"] as? Map<*, *>)?.let { reader.type(it) } ?: digits
}

/**
 * A Countdown drawn by its [raw] look: in `clock`, each group of figures (in its `box` where given) with
 * the separator between two (absent `hidden`), `gap` on each side of it; in `units`, each unit's figures
 * and word (`unitGap` apart, after them, at their foot or centred on them by `unitAlign`, or under them) in its box, `gap` apart; from zero, `doneText` in
 * `done`. One line: wider than its room (a large text size), it draws smaller, whole ([wholeLine]). Kept by the
 * device's clock as the pack's; its time in words is what is spoken. A clock's figures
 * keep their order right to left.
 */
@Composable
internal fun LookCountdown(text: String, clock: Boolean, units: List<Pair<String, String>>, done: String?, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { CountdownLook(raw, StyleReader(names)) }
    val shown = modifier.ownSize().clearAndSetSemantics { }
    if (done != null) {
        StyledWords(done, look.done, shown.testTag(SectionLookParts.DIGITS).inkLook("digits", look.done.color))
        return
    }
    val boxed = @Composable { first: Boolean, content: @Composable () -> Unit ->
        val box = look.box
        if (box == null) content()
        else AutoLayout(StackAxis.STACK, box, Modifier.testTag(SectionLookParts.BOX).styledBox(box, if (first) "group" else null)) { content() }
    }
    val groups: List<@Composable (Boolean) -> Unit> = if (clock) {
        text.split(':').map { figures ->
            @Composable { first: Boolean ->
                boxed(first) { StyledWords(figures, look.digits, Modifier.testTag(SectionLookParts.DIGITS).then(if (first) Modifier.inkLook("digits", look.digits.color) else Modifier), maxLines = 1) }
            }
        }
    } else {
        units.map { (figures, word) ->
            @Composable { first: Boolean ->
                boxed(first) {
                    val digits = @Composable { StyledWords(figures, look.digits, Modifier.testTag(SectionLookParts.DIGITS).then(if (first) Modifier.inkLook("digits", look.digits.color) else Modifier), maxLines = 1) }
                    val unit = @Composable { StyledWords(word, look.units, Modifier.testTag(SectionLookParts.UNITS).then(if (first) Modifier.inkLook("units", look.units.color) else Modifier), maxLines = 1) }
                    if (look.unitBelow) {
                        ExactColumn(gap = look.unitGap, align = CrossAlign.CENTER) { digits(); unit() }
                    } else {
                        ExactRow(gap = look.unitGap, align = look.unitAlign) { digits(); unit() }
                    }
                }
            }
        }
    }
    val row = @Composable {
        ExactRow(shown.wholeLine(), gap = look.gap, align = CrossAlign.CENTER) {
            groups.forEachIndexed { i, group ->
                if (i > 0 && clock && !look.separatorHidden) {
                    StyledWords(":", look.separator, Modifier.testTag(SectionLookParts.SEPARATOR).then(if (i == 1) Modifier.inkLook("separator", look.separator.color) else Modifier), maxLines = 1)
                }
                group(i == 0)
            }
        }
    }
    // A clock's figures keep their own order right to left (hours before minutes), as a clock is read; its place mirrors.
    if (clock) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) { row() } else row()
}
