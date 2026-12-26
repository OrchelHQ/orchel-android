package com.orchel.catalog.style

import com.orchel.catalog.orZero
import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exact
import com.orchel.catalog.g1.exactHeight
import com.orchel.catalog.g1.exactSize
import com.orchel.catalog.g1.feedsExact
import com.orchel.catalog.g1.reportsExact
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.catalog.PartLook
import com.orchel.catalog.g4.ChartModel
import com.orchel.catalog.g4.ChartPoint
import com.orchel.catalog.g4.ChartType
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.TableModel
import com.orchel.catalog.g4.displayValue
import com.orchel.catalog.g4.keptLabels
import com.orchel.catalog.recipe
import com.orchel.catalog.reportLooks
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * census-batch-7: Table, Chart, NavigationDrawer, Video, AudioPlayer and ImageViewer drawn by their
 * `look`, as census-batch-6 draws its sections: each keeps its behaviour and what is spoken from the
 * same helpers its packs use (a table's grid read cell by cell with its column's header; a chart's
 * description, values and stressed point; the drawer's items, selection, opening, scrim and gesture; the
 * players' Media3 playback and seek; the viewer's pinch, pan and zoom actions), takes its sizes and
 * colours from the look and leaves out what the look does not say. The same under every drawer set.
 */

/** The test tags of census-batch-7's looked parts, which a ruler finds under the control's node. */
object MediaLookParts {
    const val TABLE = "look.table"
    const val HEADER_ROW = "look.headerRow"
    const val ROW = "look.row"
    const val CELL = "look.cell"
    const val HEADER_RULE = "look.headerRule"
    const val RULE = "look.rule"
    const val COLUMN_RULE = "look.columnRule"
    const val PLOT = "look.plot"
    const val MARK = "look.mark"
    const val HIGHLIGHT = "look.highlight"
    const val AXIS = "look.axis"
    const val AXIS_LABEL = "look.axisLabel"
    const val GRID = "look.grid"
    const val VALUE = "look.value"
    const val LEGEND = "look.legend"
    const val SWATCH = "look.swatch"
    const val PANEL = "look.panel"
    const val DRAWER_HEADER = "look.drawerHeader"
    const val ITEM = "look.drawerItem"
    const val HEADING = "look.heading"
    const val DIVIDER = "look.drawerDivider"
    const val BADGE = "look.badge"
    const val SURFACE = "look.surface"
    const val PLAY = "look.play"
    const val CONTROLS = "look.controls"
    const val BUTTON = "look.button"
    const val TIME = "look.time"
    const val CAPTION = "look.caption"
    const val STATUS = "look.status"
    const val FRAME = "look.frame"
    const val PLACEHOLDER = "look.placeholder"
}

/**
 * A box part of a census-batch-7 look: its fill, radius, edge and shadow. With [clip] its content is
 * clipped and its edge left to [EdgeOver], drawn over what it clips, as the Canvas draws a frame's
 * stroke over its children; the render map still reads the edge from this part.
 */
internal fun Modifier.lookBox(part: String?, box: BoxSpec, clip: Boolean = false, corners: Corners = box.radius): Modifier {
    if (!clip || box.border == null) return designedBox(part, corners, box.fill, box.fillSource, box.border, box.shadow, clip)
    val reported = if (part == null) this else reportLooks { listOfNotNull(partLookOf(part, corners, box.fill, box.fillSource, box.border, box.shadow)) }
    return reported.designedBox(null, corners, box.fill, box.fillSource, null, box.shadow, clip = true)
}

/** A clipping look box's edge, the last child of its box, over what the box clips. */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.EdgeOver(box: BoxSpec, corners: Corners = box.radius) {
    val border = box.border ?: return
    Box(Modifier.matchParentSize().insideBorder(border, corners.shape()))
}

// -- Table -------------------------------------------------------------------------------------------

/** A TableLook's column: a fixed [width], a [grow] share, or neither (its widest cell); its words' [align]. */
private class ColumnSpec(val width: Float?, val grow: Float?, val align: Justify?)

/** A Table's look, read once. */
private class TableLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw)
    private val headerRaw = raw["header"] as? Map<*, *>
    val header = reader.box(headerRaw.orEmpty())
    val headerText = reader.type(headerRaw?.get("text") as? Map<*, *>)
    val headerRule = RuleSpec.of(headerRaw?.get("rule"), reader)
    private val rowRaw = raw["row"] as? Map<*, *>
    val row = reader.box(rowRaw.orEmpty())
    val rowText = reader.type(rowRaw?.get("text") as? Map<*, *>)
    val alternate = (raw["alternate"] as? Map<*, *>)?.let { reader.box(it) }
    val rowRule = RuleSpec.of(raw["rowRule"], reader)
    val columnRule = RuleSpec.of(raw["columnRule"], reader)
    val columns = (raw["columns"] as? List<*>).orEmpty().map { c ->
        val m = c as? Map<*, *>
        ColumnSpec(StyleReader.number(m?.get("width")), StyleReader.number(m?.get("grow")), StyleReader.justify(m?.get("align")))
    }

    fun column(i: Int): ColumnSpec? = columns.getOrNull(i)
}

/**
 * The widths of a looked table's columns in px: a fixed `width`; a `grow` column a share (by weight) of
 * what the others leave of [available]; any other its widest cell ([natural]). With no grow column the
 * columns share what is left by their widths, as the platform's table does; wider than [available], the
 * table scrolls.
 */
internal fun lookedColumnWidths(natural: IntArray, fixed: List<Int?>, grow: List<Float?>, available: Int): IntArray {
    val n = natural.size
    val widths = IntArray(n) { fixed[it] ?: if (grow[it] != null) 0 else natural[it] }
    val growers = (0 until n).filter { fixed[it] == null && grow[it] != null }
    val left = available - widths.sum()
    if (growers.isNotEmpty()) {
        val total = growers.sumOf { grow[it]!!.toDouble() }
        var spare = left.coerceAtLeast(0)
        growers.forEachIndexed { k, i ->
            val share = if (k == growers.size - 1) spare else (left.coerceAtLeast(0) * grow[i]!! / total).roundToInt()
            widths[i] = max(share, 0)
            spare -= share
        }
    } else if (left > 0) {
        val shared = (0 until n).filter { fixed[it] == null }
        val base = shared.sumOf { widths[it] }
        if (base > 0) {
            var spare = left
            shared.forEachIndexed { k, i ->
                val share = if (k == shared.size - 1) spare else left * widths[i] / base
                widths[i] += share
                spare -= share
            }
        }
    }
    return widths
}

/**
 * A Table drawn by its [raw] look in its parent's width (never bled): the table's box (fill, radius,
 * edge, shadow) clipping its rows; the header row (least height, fill, each cell's padding round its
 * words) and the body rows (the same, every second in `alternate`'s fill), each cell's words centred down
 * its row and aligned by its column; the header's rule under the header row, a `rowRule` between two
 * body rows, each taking its thickness between the rows round it, and a `columnRule` inside the end of
 * every column but the last, down the whole table. Each column is its `width`, a `grow` share or its widest cell;
 * wider than the parent, the table scrolls sideways. The grid is a collection of rows and columns; each
 * cell its own node, a header a heading and a body cell read with its column's header ("Qty: 2").
 */
@Composable
internal fun LookTable(model: TableModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { TableLook(raw, StyleReader(names)) }
    val columns = model.columns.size
    val rows = model.rows.size + 1
    val density = LocalDensity.current
    // The rows stacked in exact px (the proof gate), the table's exact height handed to its parent.
    val relay = remember { ExactSize() }
    // one-layout-engine: the width it is given read in its own measure, not by BoxWithConstraints (which
    // subcomposes, so it has no intrinsics), and handed to the rows inside the scroll.
    val offered = remember { IntArray(1) }
    Box(
        modifier.fillRoom().testTag(MediaLookParts.TABLE).lookBox("container", look.box, clip = true).reportsExact(relay)
            .layout { m, c ->
                offered[0] = if (c.hasBoundedWidth) c.maxWidth else 0
                val p = m.measure(c)
                layout(p.width, p.height) { p.place(0, 0) }
            },
    ) {
        Layout(
            content = {
                // The rows' fills, under the cells.
                for (row in 0 until rows) {
                    val box = when {
                        row == 0 -> look.header
                        row % 2 == 0 && look.alternate != null -> look.row.copy(fill = look.alternate.fill, fillSource = look.alternate.fillSource)
                        else -> look.row
                    }
                    val tag = if (row == 0) MediaLookParts.HEADER_ROW else MediaLookParts.ROW
                    val part = when (row) {
                        0 -> "header"
                        1 -> "row"
                        2 -> if (look.alternate != null) "alternate" else null
                        else -> null
                    }
                    Box(Modifier.testTag(tag).lookBox(part, box.copy(radius = Corners.ZERO, border = null, shadow = null)))
                }
                for (row in 0 until rows) for (column in 0 until columns) {
                    val header = row == 0
                    val text = if (header) model.columns[column].header else model.cell(row - 1, column)
                    val type = if (header) look.headerText else look.rowText
                    val pad = (if (header) look.header else look.row).padding
                    val align = look.column(column)?.align ?: if (model.columns[column].numeric) Justify.END else Justify.START
                    Box(
                        Modifier
                            .semantics(mergeDescendants = true) {
                                collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
                                if (header) heading() else contentDescription = "${model.columns[column].header}: $text"
                            }
                            .then(if (row == 1) Modifier.testTag(MediaLookParts.CELL) else Modifier)
                            .exactPadding(pad),
                        contentAlignment = when (align) {
                            Justify.END -> Alignment.CenterEnd
                            Justify.CENTER -> Alignment.Center
                            else -> Alignment.CenterStart
                        },
                    ) {
                        StyledWords(text, type, if (row == 1 && column == 0) Modifier.inkLook("cell", type.color) else Modifier, align = align)
                    }
                }
                // The rules, over the rows: under the header, between body rows, between columns.
                look.headerRule?.let { Box(Modifier.testTag(MediaLookParts.HEADER_RULE).ruleFill(it)) }
                look.rowRule?.let { rule -> for (row in 1 until rows - 1) Box(Modifier.testTag(MediaLookParts.RULE).ruleFill(rule, if (row == 1) "rule" else null)) }
                look.columnRule?.let { rule -> for (column in 0 until columns - 1) Box(Modifier.testTag(MediaLookParts.COLUMN_RULE).ruleFill(rule, if (column == 0) "columnRule" else null)) }
            },
            modifier = Modifier.semantics { collectionInfo = CollectionInfo(rows, columns) }.horizontalScroll(rememberScrollState()),
        ) { measurables, _ ->
            val available = offered[0]
            val fills = measurables.subList(0, rows)
            val cells = measurables.subList(rows, rows + rows * columns)
            var next = rows + rows * columns
            val headerRule = if (look.headerRule != null) measurables[next++] else null
            val rowRules = if (look.rowRule != null) measurables.subList(next, next + (rows - 2).coerceAtLeast(0)).also { next += it.size } else emptyList()
            val columnRules = if (look.columnRule != null) measurables.subList(next, next + columns - 1) else emptyList()
            val natural = IntArray(columns) { c -> (0 until rows).maxOf { r -> cells[r * columns + c].maxIntrinsicWidth(Constraints.Infinity) } }
            val widths = lookedColumnWidths(
                natural,
                List(columns) { look.column(it)?.width?.let { w -> (w * density.density).roundToInt() } },
                List(columns) { look.column(it)?.grow },
                available,
            )
            val heights = FloatArray(rows) { r ->
                val least = (if (r == 0) look.header else look.row).minHeight * density.density
                max(least, (0 until columns).maxOf { c -> cells[r * columns + c].minIntrinsicHeight(widths[c]) }.toFloat())
            }
            val tableWidth = max(widths.sum(), available)
            fun px(v: Float) = (v * density.density).roundToInt()
            fun rule(m: androidx.compose.ui.layout.Measurable, spec: RuleSpec) = m.measure(Constraints.fixed((tableWidth - 2 * px(spec.inset)).coerceAtLeast(0), px(spec.thickness).coerceAtLeast(1)))
            // A rule under the header and between two body rows takes its thickness between the rows round it.
            fun exactRule(spec: RuleSpec) = max(spec.thickness * density.density, 1f)
            val ruleAfter = FloatArray(rows) { r ->
                when {
                    r == 0 && rows > 1 -> look.headerRule?.let(::exactRule) ?: 0f
                    r in 1 until rows - 1 -> look.rowRule?.let(::exactRule) ?: 0f
                    else -> 0f
                }
            }
            // Rows and rules stacked in exact px, each edge rounded once (the proof gate).
            val tops = FloatArray(rows).also { t -> for (r in 1 until rows) t[r] = t[r - 1] + heights[r - 1] + ruleAfter[r - 1] }
            val exactTotal = tops[rows - 1] + heights[rows - 1]
            val total = exactTotal.roundToInt()
            relay.height = exactTotal
            relay.width = tableWidth.toFloat()
            fun at(v: Float) = v.roundToInt()
            val placedFills = fills.mapIndexed { r, m -> m.measure(Constraints.fixed(tableWidth, at(tops[r] + heights[r]) - at(tops[r]))) }
            // A cell hugs its padded words and sits centred down its row (the row is at least its least height).
            val placedCells = cells.mapIndexed { i, m -> m.measure(Constraints(widths[i % columns], widths[i % columns], 0, at(heights[i / columns]))) }
            layout(tableWidth, total) {
                placedFills.forEachIndexed { r, p -> p.placeRelative(0, at(tops[r])) }
                placedCells.forEachIndexed { i, p ->
                    val c = i % columns
                    val cellHeight = cells[i].exact(p.height, width = false)
                    p.placeRelative((0 until c).sumOf { widths[it] }, at(tops[i / columns] + (heights[i / columns] - cellHeight) / 2f))
                }
                if (headerRule != null && rows > 1) {
                    val spec = look.headerRule!!
                    val p = rule(headerRule, spec)
                    p.placeRelative(px(spec.inset), at(tops[0] + heights[0]))
                }
                rowRules.forEachIndexed { k, m ->
                    val spec = look.rowRule!!
                    val p = rule(m, spec)
                    p.placeRelative(px(spec.inset), at(tops[k + 1] + heights[k + 1]))
                }
                columnRules.forEachIndexed { c, m ->
                    val spec = look.columnRule!!
                    val p = m.measure(Constraints.fixed(px(spec.thickness).coerceAtLeast(1), total))
                    p.placeRelative((0..c).sumOf { widths[it] } - p.width, 0)
                }
            }
        }
        EdgeOver(look.box)
    }
}

/** A rule's line, reported as [part] (null: not reported). */
private fun Modifier.ruleFill(rule: RuleSpec, part: String? = null): Modifier =
    (if (part != null) reportLooks { listOf(rule.look(part)) } else this).drawBehind { drawRect(rule.color) }

// -- Chart -------------------------------------------------------------------------------------------

/** A dot on a point: its diameter, fill and edge. */
private class DotSpec(val size: Float, val fill: Color?, val border: BorderSpec?) {
    companion object {
        fun of(raw: Any?, reader: StyleReader): DotSpec? {
            val m = raw as? Map<*, *> ?: return null
            val size = StyleReader.number(m["size"]) ?: return null
            return DotSpec(size, reader.names.colour(m["fill"]), reader.border(m["border"]))
        }
    }
}

/** A Chart's look, read once. */
private class ChartLook(raw: Map<*, *>, reader: StyleReader, packHeight: Float) {
    val height = StyleReader.number(raw["height"]) ?: packHeight
    val colors = (raw["colors"] as? List<*>).orEmpty().mapNotNull { reader.names.colour(it) }
    val first: Color? = colors.firstOrNull()
    val headroom = StyleReader.number(raw["headroom"]) ?: 0f
    private val bar = raw["bar"] as? Map<*, *>
    val barWidth = StyleReader.number(bar?.get("width"))
    val barCorners = StyleReader.corners(bar?.get("radius"))
    private val line = raw["line"] as? Map<*, *>
    val lineWidth = StyleReader.number(line?.get("width")) ?: 2f
    val linePoint = DotSpec.of(line?.get("point"), reader)
    private val area = raw["area"] as? Map<*, *>
    val areaOpacity = StyleReader.number(area?.get("opacity")) ?: 0f
    val areaFade = area?.get("fade") == true
    private val pie = raw["pie"] as? Map<*, *>
    val pieSize = StyleReader.number(pie?.get("size")) ?: height
    val pieHole = StyleReader.number(pie?.get("hole")) ?: 0f
    val pieGap = StyleReader.number(pie?.get("gap")) ?: 0f
    private val pending = raw["pending"] as? Map<*, *>
    val pendingColor = reader.names.colour(pending?.get("color")) ?: first
    val pendingHeight = StyleReader.number(pending?.get("height")) ?: 4f
    private val axis = raw["axis"] as? Map<*, *>
    val hasAxis = axis != null
    val axisColor = reader.names.colour(axis?.get("color"))
    val axisThickness = StyleReader.number(axis?.get("thickness"))
    val labelled = axis?.get("labels") is Map<*, *>
    val labels = reader.type(axis?.get("labels") as? Map<*, *>)
    private val grid = raw["grid"] as? Map<*, *>
    val gridLines = StyleReader.number(grid?.get("lines"))?.toInt()?.coerceAtMost(MOST_GRID_LINES) ?: 0
    val gridColor = reader.names.colour(grid?.get("color"))
    val gridThickness = StyleReader.number(grid?.get("thickness")) ?: 1f
    val gridDash = (grid?.get("dash") as? List<*>)?.mapNotNull(StyleReader::number)?.takeIf { it.size == 2 }
    private val highlight = raw["highlight"] as? Map<*, *>
    val highlightColor = reader.names.colour(highlight?.get("color")) ?: first
    val restColor = reader.names.colour(highlight?.get("rest")) ?: first
    val highlightPoint = DotSpec.of(highlight?.get("point"), reader)
    private val value = highlight?.get("label") as? Map<*, *>
    val valueShown = value != null
    val valueText = reader.type(value?.get("text") as? Map<*, *>)
    val valueGap = StyleReader.number(value?.get("gap")) ?: 0f
    private val legend = raw["legend"] as? Map<*, *>
    val hasLegend = legend != null
    private val swatch = legend?.get("swatch") as? Map<*, *>
    val swatchWidth = StyleReader.number(swatch?.get("width")) ?: 12f
    val swatchHeight = StyleReader.number(swatch?.get("height")) ?: 12f
    val swatchRadius = StyleReader.number(swatch?.get("radius")) ?: 0f
    val legendText = reader.type(legend?.get("text") as? Map<*, *>)
    val legendGap = StyleReader.number(legend?.get("gap")) ?: 0f
    val legendItemGap = StyleReader.number(legend?.get("itemGap")) ?: 0f
    val legendRowGap = StyleReader.number(legend?.get("rowGap")) ?: 0f
    val gap = StyleReader.number(raw["gap"]) ?: 0f

    fun colour(i: Int): Color = if (colors.isEmpty()) Color.Unspecified else colors[i % colors.size]
}

/** Where a chart's marks fall in a plot [width] by [height] px: each point's share, its value's height, the foot. */
private class ChartGeometry(val points: List<ChartPoint>, val width: Float, val height: Float, val headroom: Float, line: Boolean, rtl: Boolean) {
    private val values = points.mapNotNull { it.value }
    private val lo = if (line) min(0.0, values.minOrNull() ?: 0.0) else 0.0
    private val hi = max(values.maxOrNull() ?: 0.0, lo).let { if (it <= lo) lo + 1.0 else it }
    val slot = if (points.isEmpty()) 0f else width / points.size
    private val rtl = rtl

    /** The centre of point [i]'s share, mirrored at right-to-left. */
    fun x(i: Int): Float = (i * slot + slot / 2).let { if (rtl) width - it else it }

    /** The height of [value] above the foot: 0 at the foot (the least), the greatest [headroom] below the top. */
    fun rise(value: Double): Float = ((value.coerceAtLeast(lo) - lo) / (hi - lo) * (height - headroom)).toFloat().orZero()

    fun y(value: Double): Float = height - rise(value)

    /** The n-th of [lines] grid lines' y. */
    fun gridY(n: Int, lines: Int): Float = height - (height - headroom) * n / lines
}

/**
 * A Chart drawn by its [raw] look (the chart's `height` replaced by the look's): the plot `height` tall
 * (a pie `pie.size` across, centred) with `grid` lines behind the marks; bars `bar.width` wide (absent,
 * 0.6 of their share) centred in their equal shares, their corners `radius` (one for every corner, or
 * each one's own); a line `line.width` wide with round ends and joins through each point at its share's centre, `line.point` a dot on every point; an area under it at `area.opacity` of the series
 * colour (fading to clear at the foot with `fade`); a pie's slices from 12 o'clock clockwise in the
 * colours in turn, `pie.gap` degrees apart, round a `hole`. Values run from 0 on the foot to the
 * greatest `headroom` below the top; a bar still to come is a `pending` stub. The stressed point takes
 * `highlight.color` (the other bars `rest`), a line's `highlight.point` dot and its value over its mark.
 * Under the plot, `gap` below, the baseline (`axis.thickness` on the foot) and labels (`axis.labels`,
 * thinned so none come closer than 8 dp); a pie's legend wraps under it. It keeps the description as
 * the plot's text alternative, each point read as label and value, and draws without motion.
 */
@Composable
internal fun LookChart(model: ChartModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val packHeight = recipe("Chart").part("plot").height.value
    val look = remember(raw, names, packHeight) { ChartLook(raw, StyleReader(names), packHeight) }
    val points = model.points
    val pie = model.type == ChartType.PIE
    val sparkline = model.type == ChartType.SPARKLINE
    val axisShown = model.axis && look.hasAxis && !pie && !sparkline
    val labelled = axisShown && look.labelled
    val listed = if (pie) !look.hasLegend else !labelled
    val described = if (listed && points.isNotEmpty()) model.description + ". " + points.joinToString(", ") { it.spoken } else model.description
    val plotSemantics = Modifier.testTag(MediaLookParts.PLOT).semantics {
        contentDescription = described
        role = Role.Image
    }
    // The plot, its labels and its legend stacked in exact px (the proof gate).
    ExactColumn(modifier.fillRoom()) {
        if (pie) {
            ExactBox(Modifier.fillRoom(), justify = Justify.CENTER) { PiePlot(points, look, plotSemantics.exactSize(look.pieSize, look.pieSize)) }
        } else {
            AxisPlot(model, look, axisShown, plotSemantics.fillRoom().exactHeight(look.height))
        }
        if (points.isEmpty()) {
            Spacer(Modifier.exactHeight(look.gap))
            StyledWords(G4Strings.NO_DATA, if (pie) look.legendText else look.labels)
            return@ExactColumn
        }
        if (labelled) {
            Spacer(Modifier.exactHeight(look.gap))
            LookAxisLabels(points, look)
        }
        if (pie && look.hasLegend) {
            Spacer(Modifier.exactHeight(look.gap))
            FlowRow(
                Modifier.fillRoom().semantics { collectionInfo = CollectionInfo(points.size, 1) },
                horizontalArrangement = Arrangement.spacedBy(look.legendItemGap.dp),
                verticalArrangement = Arrangement.spacedBy(look.legendRowGap.dp),
            ) {
                points.forEachIndexed { i, point ->
                    Row(
                        Modifier.testTag(MediaLookParts.LEGEND).semantics(mergeDescendants = true) {
                            collectionItemInfo = CollectionItemInfo(i, 1, 0, 1)
                            contentDescription = point.spoken
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(look.legendGap.dp),
                    ) {
                        val swatch = BoxSpec(fill = look.colour(i), radius = Corners.of(look.swatchRadius))
                        Box(Modifier.exactSize(look.swatchWidth, look.swatchHeight).testTag(MediaLookParts.SWATCH).lookBox(if (i == 0) "legend" else null, swatch))
                        StyledWords(if (point.pending) point.label else "${point.label} ${displayValue(point.value)}", look.legendText, Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
}

/** A bar, line, area or sparkline plot: the grid, the marks and the baseline drawn, and a node at each part a ruler reads. */
@Composable
private fun AxisPlot(model: ChartModel, look: ChartLook, axisShown: Boolean, modifier: Modifier) {
    val points = model.points
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val stressed = model.highlighted
    val bars = model.type == ChartType.BAR
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val px = density.density
        // With a baseline the plot's foot is its top: the bars stand on it and the values run from it.
        val baseline = if (axisShown && look.axisColor != null && look.axisThickness != null) look.axisThickness * px else 0f
        val foot = h - baseline
        val g = ChartGeometry(points, w, foot, look.headroom * px, line = !bars, rtl = rtl)
        val barWidth = (look.barWidth?.times(px) ?: (g.slot * 0.6f)).coerceAtMost(g.slot)
        fun barRect(i: Int): Rect? {
            val point = points[i]
            val left = g.x(i) - barWidth / 2
            val v = point.value ?: return Rect(left, foot - look.pendingHeight * px, left + barWidth, foot)
            val top = g.y(v)
            return Rect(left, top, left + barWidth, foot)
        }
        fun pointOf(i: Int): Offset? = points[i].value?.let { Offset(g.x(i), g.y(it)) }
        val barShape = remember(look) { look.barCorners.shape() }
        Canvas(Modifier.matchParentSize()) {
            if (look.gridLines > 0 && look.gridColor != null) {
                val t = look.gridThickness * px
                val effect = look.gridDash?.let { PathEffect.dashPathEffect(floatArrayOf(it[0] * px, it[1] * px)) }
                for (n in 1..look.gridLines) {
                    val y = g.gridY(n, look.gridLines)
                    drawLine(look.gridColor, Offset(0f, y), Offset(w, y), strokeWidth = t, pathEffect = effect)
                }
            }
            when (model.type) {
                ChartType.BAR -> points.indices.forEach { i ->
                    val r = barRect(i) ?: return@forEach
                    val colour = when {
                        points[i].pending -> look.pendingColor
                        stressed == null -> look.first
                        stressed == i -> look.highlightColor
                        else -> look.restColor
                    } ?: return@forEach
                    drawBar(r, colour, barShape)
                }
                else -> drawLookedLine(points.indices.map(::pointOf), look, area = model.type == ChartType.AREA, h = foot, px = px)
            }
            if (axisShown && look.axisColor != null && look.axisThickness != null) {
                val t = look.axisThickness * px
                drawRect(look.axisColor, Offset(0f, h - t), Size(w, t))
            }
            if (!bars) {
                look.linePoint?.let { dot -> points.indices.forEach { i -> pointOf(i)?.let { drawDot(it, dot, look.first, px) } } }
                val s = stressed?.let(::pointOf)
                if (s != null) look.highlightPoint?.let { drawDot(s, it, look.highlightColor, px) }
            }
        }
        // Nodes drawing nothing at the parts the canvas above draws, so a ruler finds them.
        @Composable
        // At the drawn rectangle as it is (already mirrored at right to left), never mirrored again.
        fun Rect.node(tag: String) = Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(left.roundToInt(), top.roundToInt()) }.size(with(density) { width.toDp() }, with(density) { height.toDp() }).testTag(tag))
        if (points.isNotEmpty()) {
            val firstMark = if (bars) barRect(0) else pointOf(0)?.let { dotRect(it, look.linePoint, look.lineWidth, px) }
            firstMark?.node(MediaLookParts.MARK)
            val stressedRect = stressed?.let { if (bars) barRect(it) else pointOf(it)?.let { p -> dotRect(p, look.highlightPoint, look.lineWidth, px) } }
            stressedRect?.node(MediaLookParts.HIGHLIGHT)
            if (look.gridLines > 0 && look.gridColor != null) {
                val t = look.gridThickness * px
                Rect(0f, g.gridY(1, look.gridLines) - t / 2, w, g.gridY(1, look.gridLines) + t / 2).node(MediaLookParts.GRID)
            }
            if (axisShown && look.axisThickness != null && look.axisColor != null) Rect(0f, h - look.axisThickness * px, w, h).node(MediaLookParts.AXIS)
            val v = stressed?.let { points[it].value }
            if (look.valueShown && stressedRect != null && v != null) {
                // The stressed value, centred over its mark, `gap` above its top.
                val gapPx = look.valueGap * px
                Layout(
                    content = { StyledWords(displayValue(v), look.valueText, Modifier.testTag(MediaLookParts.VALUE).inkLook("value", look.valueText.color).clearAndSetSemantics {}) },
                    modifier = Modifier.matchParentSize(),
                ) { measurables, c ->
                    val p = measurables.single().measure(Constraints())
                    layout(c.maxWidth, c.maxHeight) {
                        p.place((stressedRect.center.x - p.width / 2f).roundToInt(), (stressedRect.top - gapPx - p.height).roundToInt())
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().reportLooks { chartLooks(look, bars, stressed != null, axisShown) })
    }
}

/** The render map's chart parts: the plot, the first mark, the stressed one, the baseline and the first grid line. */
private fun chartLooks(look: ChartLook, bars: Boolean, stressed: Boolean, axis: Boolean): List<PartLook> = listOfNotNull(
    PartLook("plot", source = emptyMap()),
    if (bars) partLookOf("mark", look.barCorners, look.first, null, null, null)
    else PartLook("mark", ink = look.first, source = mapOf("ink" to PROPERTY)),
    if (stressed) PartLook("highlight", fill = look.highlightColor, source = mapOf("fill" to PROPERTY)) else null,
    if (axis && look.axisColor != null && look.axisThickness != null) PartLook("axis", fill = look.axisColor, source = mapOf("fill" to PROPERTY)) else null,
    if (look.gridLines > 0 && look.gridColor != null) PartLook("grid", fill = look.gridColor, source = mapOf("fill" to PROPERTY)) else null,
)

/** A dot's box at [p] ([dot]'s diameter; with none, the line's width). */
private fun dotRect(p: Offset, dot: DotSpec?, lineWidth: Float, px: Float): Rect {
    val r = (dot?.size ?: lineWidth) * px / 2
    return Rect(p.x - r, p.y - r, p.x + r, p.y + r)
}

/** A bar in [shape], the radius of every other box of the catalog (design-run-fixes). */
private fun DrawScope.drawBar(r: Rect, colour: Color, shape: Shape) {
    if (r.width <= 0f || r.height <= 0f) return
    translate(r.left, r.top) { drawOutline(shape.createOutline(r.size, layoutDirection, this), colour) }
}

private fun DrawScope.drawDot(p: Offset, dot: DotSpec, fallback: Color?, px: Float) {
    val r = dot.size * px / 2
    (dot.fill ?: fallback)?.let { drawCircle(it, r, p) }
    dot.border?.let { b ->
        val w = b.widths.top * px
        if (w > 0f) drawCircle(b.color, r - w / 2, p, style = Stroke(w))
    }
}

/** The line through consecutive points (stopping before one still to come) and, for an area, what is under it. */
private fun DrawScope.drawLookedLine(xy: List<Offset?>, look: ChartLook, area: Boolean, h: Float, px: Float) {
    val colour = look.first ?: return
    val runs = mutableListOf<List<Offset>>()
    var run = mutableListOf<Offset>()
    for (p in xy) {
        if (p == null) {
            if (run.isNotEmpty()) runs += run
            run = mutableListOf()
        } else run += p
    }
    if (run.isNotEmpty()) runs += run
    val stroke = Stroke(width = look.lineWidth * px, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (segment in runs) {
        val line = Path().apply { segment.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        if (area && look.areaOpacity > 0f) {
            val fill = Path().apply {
                addPath(line)
                lineTo(segment.last().x, h)
                lineTo(segment.first().x, h)
                close()
            }
            val top = colour.copy(alpha = colour.alpha * look.areaOpacity)
            if (look.areaFade) drawPath(fill, Brush.verticalGradient(listOf(top, top.copy(alpha = 0f)), startY = 0f, endY = h))
            else drawPath(fill, top)
        }
        if (segment.size == 1) drawCircle(colour, radius = look.lineWidth * px / 2, center = segment.first())
        else drawPath(line, colour, style = stroke)
    }
}

/** A pie: the slices from 12 o'clock clockwise in the colours in turn, `gap` degrees apart, round the `hole`. */
@Composable
private fun PiePlot(points: List<ChartPoint>, look: ChartLook, modifier: Modifier) {
    val density = LocalDensity.current
    Box(modifier.reportLooks { listOf(PartLook("plot", source = emptyMap()), PartLook("mark", fill = look.colour(0), source = mapOf("fill" to PROPERTY))) }) {
        Canvas(Modifier.matchParentSize()) {
            val total = points.sumOf { (it.value ?: 0.0).coerceAtLeast(0.0) }
            if (total <= 0.0) return@Canvas
            val outer = size.minDimension / 2
            val hole = look.pieHole * density.density / 2
            var start = -90f
            points.forEachIndexed { i, point ->
                val sweep = ((point.value ?: 0.0).coerceAtLeast(0.0) / total * 360.0).toFloat()
                val drawn = (sweep - look.pieGap).coerceAtLeast(0f)
                if (drawn > 0f) {
                    val from = start + look.pieGap / 2
                    if (hole <= 0f) drawArc(look.colour(i), from, drawn, useCenter = true)
                    else {
                        val band = outer - hole
                        val r = hole + band / 2
                        drawArc(look.colour(i), from, drawn, useCenter = false, topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r), style = Stroke(band))
                    }
                }
                start += sweep
            }
        }
    }
}

/**
 * The axis labels under a looked plot: every point a readable node in its slot ("label: value", or its
 * label alone while to come); its label drawn in `axis.labels`, centred under its share and kept inside
 * the plot, only where no two come closer than 8 dp ([keptLabels]).
 */
@Composable
private fun LookAxisLabels(points: List<ChartPoint>, look: ChartLook) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = remember(look.labels, density) { styledTextStyle(look.labels, Justify.CENTER, density, Color.Unspecified, LayoutDirection.Ltr) }
    // one-layout-engine: its height is one line of labels, said before it is laid out (BoxWithConstraints has no intrinsics).
    val lineHeight = remember(labelStyle, measurer) { measurer.measure("0", labelStyle, maxLines = 1).size.height }
    BoxWithConstraints(Modifier.fillRoom().height(with(density) { lineHeight.toDp() })) {
        val count = points.size
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val slot = if (count == 0) 0f else width.toFloat() / count
        val gapPx = with(density) { LABEL_GAP.dp.roundToPx() }
        val kept = remember(points, slot, labelStyle, gapPx) {
            keptLabels(points.map { measurer.measure(cased(it.label, look.labels.case), labelStyle, maxLines = 1, softWrap = false).size.width }, slot, gapPx)
        }
        Layout(
            content = {
                points.forEachIndexed { i, point ->
                    Box(Modifier.clearAndSetSemantics {
                        collectionItemInfo = CollectionItemInfo(i, 1, 0, 1)
                        contentDescription = point.spoken
                    })
                }
                points.forEachIndexed { i, point ->
                    if (i in kept) {
                        StyledWords(
                            point.label,
                            look.labels,
                            Modifier.testTag(MediaLookParts.AXIS_LABEL).then(if (i == kept.min()) Modifier.inkLook("label", look.labels.color) else Modifier).clearAndSetSemantics {},
                            align = Justify.CENTER,
                            maxLines = 1,
                        )
                    }
                }
            },
            modifier = Modifier.fillRoom().semantics { collectionInfo = CollectionInfo(points.size, 1) },
        ) { measurables, _ ->
            if (count == 0) return@Layout layout(width, 0) {}
            val rtl = layoutDirection == LayoutDirection.Rtl
            val texts = measurables.drop(count).map { it.measure(Constraints()) }
            val height = texts.maxOfOrNull { it.height } ?: 0
            val slots = measurables.take(count).map { it.measure(Constraints.fixed(slot.toInt().coerceAtLeast(1), max(height, 1))) }
            val drawn = kept.sorted()
            layout(width, height) {
                for (i in 0 until count) slots[i].place((if (rtl) width - (i + 1) * slot else i * slot).toInt(), 0)
                drawn.forEachIndexed { n, i ->
                    val text = texts[n]
                    val centre = i * slot + slot / 2
                    val c = if (rtl) width - centre else centre
                    text.place((c - text.width / 2f).roundToInt().coerceIn(0, (width - text.width).coerceAtLeast(0)), 0)
                }
            }
        }
    }
}

/** The least room between two drawn axis labels, in dp (the contract's). */
private const val LABEL_GAP = 8

/** The most lines a grid draws, the catalog's own bound (`lines`, 1 to 10). */
private const val MOST_GRID_LINES = 10
