package com.orchel.catalog.g4

import com.orchel.catalog.orZero
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import com.orchel.catalog.Recipe

// -- Table ---------------------------------------------------------------------------------------------

/**
 * A table's grid, shared by the packs (no Material: a foundation [Layout]). Row 0 is the header.
 * Each column is as wide as its widest cell (within [maxColumn]); when the columns are narrower than
 * the space they share the rest, and when wider the grid scrolls sideways, so twice the font scale
 * never clips a cell. The grid is a collection of rows and columns; each cell is its own node,
 * a header cell a heading and a data cell read with its column's header ("Qty: 2").
 */
@Composable
internal fun TableGrid(
    model: TableModel,
    modifier: Modifier = Modifier,
    minColumn: Dp,
    maxColumn: Dp,
    cell: @Composable (row: Int, column: Int, text: String) -> Unit,
) {
    val columns = model.columns.size
    val rows = model.rows.size + 1
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        Layout(
            content = {
                for (row in 0 until rows) for (column in 0 until columns) {
                    val header = row == 0
                    val text = if (header) model.columns[column].header else model.cell(row - 1, column)
                    Box(
                        Modifier.semantics(mergeDescendants = true) {
                            collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
                            if (header) heading() else contentDescription = "${model.columns[column].header}: $text"
                        },
                    ) { cell(row, column, text) }
                }
            },
            modifier = Modifier
                .semantics { collectionInfo = CollectionInfo(rows, columns) }
                .horizontalScroll(rememberScrollState()),
        ) { measurables, _ ->
            val lo = minColumn.roundToPx()
            val hi = maxColumn.roundToPx()
            val widths = IntArray(columns) { column ->
                (0 until rows).maxOf { row -> measurables[row * columns + column].maxIntrinsicWidth(Constraints.Infinity) }.coerceIn(lo, hi)
            }
            val natural = widths.sum()
            if (available > natural && natural > 0) {
                var spare = available - natural
                for (column in 0 until columns) {
                    val share = if (column == columns - 1) spare else (available - natural) * widths[column] / natural
                    widths[column] += share
                    spare -= share
                }
            }
            val placeables = measurables.mapIndexed { i, measurable -> measurable.measure(Constraints.fixedWidth(widths[i % columns])) }
            val heights = IntArray(rows) { row -> (0 until columns).maxOf { placeables[row * columns + it].height } }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                for (row in 0 until rows) {
                    var x = 0
                    for (column in 0 until columns) {
                        placeables[row * columns + column].placeRelative(x, y)
                        x += widths[column]
                    }
                    y += heights[row]
                }
            }
        }
    }
}

// -- Chart ---------------------------------------------------------------------------------------------

/**
 * What a chart draws with, from the pack's recipe: [series] (a line, an area's edge, bars) and
 * [palette] (pie slices, in order) each at least 3:1 against [background]; [axis] for the baseline;
 * [label] for axis labels and the value list.
 */
internal class ChartStyle(
    val series: Color,
    val palette: List<Color>,
    val axis: Color,
    val axisWidth: Dp,
    val background: Color,
    val separatorWidth: Dp,
    val label: TextStyle,
    val gap: Dp,
    val plotHeight: Dp,
    val sparklineHeight: Dp,
    val pieSize: Dp,
    val lineWidth: Dp,
    val dotRadius: Dp,
    val areaAlpha: Float,
    val legendWidth: Dp,
    val legendHeight: Dp,
    val legendShape: Shape,
    /** catalog-reach: every bar but the stressed one when a chart has a `highlight` (`plotRest`). */
    val rest: Color = series,
    /** catalog-reach: a point still to come, a low stub in `plotPending`'s colour. */
    val pending: Color = axis,
    /** catalog-reach: the plot's height by `Chart.height` (`plotSmall`, `plot`, `plotLarge`). */
    val heights: Map<ChartHeight, Dp> = emptyMap(),
) {
    fun plotHeight(height: ChartHeight): Dp = heights[height]?.takeIf { it.isSpecified } ?: plotHeight
}

/** A chart's style from the `Chart` recipe, the same for every drawer set. */
internal fun chartStyleOf(recipe: Recipe): ChartStyle {
    val plot = recipe.part("plot")
    val axis = recipe.part("plotAxis")
    val line = recipe.part("plotLine")
    val pie = recipe.part("plotPie")
    val legend = recipe.part("plotLegend")
    val pending = recipe.part("plotPending")
    return ChartStyle(
        series = plot.content,
        palette = listOf("plotSeries1", "plotSeries2", "plotSeries3", "plotSeries4", "plotSeries5").map { recipe.part(it).content },
        axis = axis.content,
        axisWidth = axis.borderWidth,
        background = plot.overlay,
        separatorWidth = pie.borderWidth,
        label = recipe.part("axes").text,
        gap = plot.gap,
        plotHeight = plot.height,
        sparklineHeight = recipe.part("plotSparkline").height,
        pieSize = pie.height,
        lineWidth = line.borderWidth,
        dotRadius = line.iconSize,
        // catalog-reach: an area fades from the series colour at `plotFade` to clear.
        areaAlpha = recipe.part("plotFade").opacity ?: recipe.part("plotArea").opacity ?: 1f,
        legendWidth = legend.width,
        legendHeight = legend.height,
        legendShape = legend.shape,
        rest = recipe.part("plotRest").content.takeOrElse { plot.content },
        pending = pending.content.takeOrElse { axis.content },
        heights = mapOf(ChartHeight.SMALL to recipe.part("plotSmall").height, ChartHeight.MEDIUM to plot.height, ChartHeight.LARGE to recipe.part("plotLarge").height),
    )
}

/**
 * A chart, shared by the packs: the plot on a Canvas (named by the description, the required text
 * alternative, role image), axis labels under bar, line and area, and the values as a readable list
 * of "label: value" (a pie's list is its legend). No animation, so reduce motion needs nothing.
 *
 * catalog-reach: a `highlight` stresses one point (its bar in the series colour and the rest in
 * `plotRest`; on a line or area a dot on it alone, no other dots); a point whose value is null is still
 * to come (a low stub in `plotPending` on a bar chart, a gap the line stops before; its label stays and
 * it is said with no value); the axis labels are thinned to every n-th so none collide, the first and
 * last always drawn, while every point stays readable; `axis: none` draws no labels or baseline (the
 * values join the description, as a sparkline's do); and the plot is `height`'s.
 */
@Composable
internal fun ChartView(model: ChartModel, style: ChartStyle, modifier: Modifier = Modifier) {
    val points = model.points
    val highlighted = model.highlighted
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(style.gap)) {
        // A sparkline, or a chart with no axis, has no axis or list to say its values, so its description carries them.
        val listed = model.type == ChartType.SPARKLINE || (!model.axis && model.type != ChartType.PIE)
        val described = if (listed && points.isNotEmpty()) {
            model.description + ". " + points.joinToString(", ") { it.spoken }
        } else {
            model.description
        }
        val plot = Modifier
            .semantics {
                contentDescription = described
                role = Role.Image
            }
        when (model.type) {
            ChartType.PIE -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(plot.size(style.pieSize)) { drawPie(points, style) }
            }
            ChartType.SPARKLINE -> Canvas(plot.fillMaxWidth().height(style.sparklineHeight)) { drawLine(points, style, area = false, highlighted = null, baseline = false) }
            else -> {
                Canvas(plot.fillMaxWidth().height(style.plotHeight(model.height))) {
                    when (model.type) {
                        ChartType.BAR -> drawBars(points, style, highlighted, model.axis)
                        ChartType.AREA -> drawLine(points, style, area = true, highlighted = highlighted, baseline = model.axis)
                        else -> drawLine(points, style, area = false, highlighted = highlighted, baseline = model.axis)
                    }
                }
                // The axis labels are the value list (design-foundations: no second line of data under the
                // plot): each point is read as its category and value, its label drawn where there is room.
                if (model.axis) AxisLabels(points, style)
            }
        }
        if (points.isEmpty()) {
            BasicText(G4Strings.NO_DATA, style = style.label)
            return@Column
        }
        // Only a pie lists its values, as its legend: the axis charts say them in their axis labels.
        if (model.type != ChartType.PIE) return@Column
        FlowRow(
            Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(points.size, 1) },
            horizontalArrangement = Arrangement.spacedBy(style.gap * 2),
            verticalArrangement = Arrangement.spacedBy(style.gap / 2),
        ) {
            points.forEachIndexed { i, point ->
                Row(
                    Modifier.semantics(mergeDescendants = true) {
                        collectionItemInfo = CollectionItemInfo(i, 1, 0, 1)
                        contentDescription = point.spoken
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(style.gap),
                ) {
                    if (model.type == ChartType.PIE) {
                        Box(Modifier.size(style.legendWidth, style.legendHeight).background(style.palette[i % style.palette.size], style.legendShape))
                    }
                    BasicText(if (point.pending) point.label else "${point.label} ${displayValue(point.value)}", style = style.label)
                }
            }
        }
    }
}

/**
 * The axis labels under a bar, line or area plot (catalog-reach): every point is a readable node in its
 * slot ("label: value", or its label alone while it is to come); its label is drawn only where it does
 * not collide, every n-th, the first and last always ([keptLabels]).
 */
@Composable
private fun AxisLabels(points: List<ChartPoint>, style: ChartStyle) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = style.label.copy(textAlign = TextAlign.Center)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = points.size
        val width = constraints.maxWidth.takeIf { constraints.hasBoundedWidth } ?: 0
        val slot = if (count == 0) 0f else width.toFloat() / count
        // Which labels are drawn, from their measured widths: only those are composed (catalog-reach).
        val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { style.gap.roundToPx() }
        val kept = androidx.compose.runtime.remember(points, slot, labelStyle, gapPx) {
            keptLabels(points.map { measurer.measure(it.label, labelStyle, maxLines = 1, softWrap = false).size.width }, slot, gapPx)
        }
        Layout(
            content = {
                points.forEachIndexed { i, point ->
                    // The point as read, in its slot ("label: value", or its label alone while it is to come).
                    Box(
                        Modifier.clearAndSetSemantics {
                            collectionItemInfo = CollectionItemInfo(i, 1, 0, 1)
                            contentDescription = point.spoken
                        },
                    )
                }
                // The labels drawn: no semantics of their own (each slot says its point).
                points.forEachIndexed { i, point ->
                    if (i in kept) BasicText(point.label, Modifier.clearAndSetSemantics { testTag = CHART_AXIS_LABEL }, style = labelStyle, maxLines = 1, softWrap = false)
                }
            },
            modifier = Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(points.size, 1) },
        ) { measurables, constraints ->
            if (count == 0) return@Layout layout(width, 0) {}
            val texts = measurables.drop(count).map { it.measure(Constraints()) }
            val height = texts.maxOfOrNull { it.height } ?: 0
            val slots = measurables.take(count).map { it.measure(Constraints.fixed(slot.toInt().coerceAtLeast(1), height)) }
            val drawn = kept.sorted()
            layout(width, height) {
                for (i in 0 until count) slots[i].placeRelative((i * slot).toInt(), 0)
                drawn.forEachIndexed { n, i ->
                    val text = texts[n]
                    // Centred under its point, kept inside the plot's width.
                    val x = (i * slot + slot / 2 - text.width / 2f).toInt().coerceIn(0, (width - text.width).coerceAtLeast(0))
                    text.placeRelative(x, 0)
                }
            }
        }
    }
}

/** A drawn axis label's test tag (catalog-reach): only the labels kept by [keptLabels] are placed. */
const val CHART_AXIS_LABEL = "orchel.chart.axisLabel"

/**
 * Which of [widths] (the labels' widths, one per point in slots of [slot]) are drawn so that no two
 * collide with at least [gap] between them (catalog-reach): every n-th from the first, for the least n
 * that leaves room, and the last always, in place of the n-th before it when those two would collide.
 */
internal fun keptLabels(widths: List<Int>, slot: Float, gap: Int): Set<Int> {
    val count = widths.size
    if (count == 0) return emptySet()
    if (count == 1) return setOf(0)
    val widest = widths.max() + gap
    // Neighbours n slots apart are n * slot apart, centre to centre; half of each label reaches into that.
    var step = 1
    while (step < count - 1 && step * slot < widest) step++
    val kept = (0 until count step step).toMutableSet()
    val last = count - 1
    if (last !in kept) {
        val before = kept.max()
        if ((last - before) * slot < (widths[last] + widths[before]) / 2f + gap && before != 0) kept.remove(before)
        kept.add(last)
    }
    return kept
}

private fun DrawScope.drawBars(points: List<ChartPoint>, style: ChartStyle, highlighted: Int?, baseline: Boolean) {
    if (points.isEmpty()) return
    val top = points.mapNotNull { it.value }.maxOrNull()?.coerceAtLeast(0.0)?.takeIf { it > 0 } ?: 1.0
    val slot = size.width / points.size
    val bar = slot * 0.6f
    val base = size.height - (if (baseline) style.axisWidth.toPx() else 0f)
    // A point still to come is a low stub (its part inherits the plot's height, which is no stub's).
    val stub = 4.dp.toPx() // layout: a low stub, the same on every pack
    points.forEachIndexed { i, point ->
        val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - (i + 1) * slot else i * slot
        val value = point.value
        if (value == null) {
            drawRect(style.pending, topLeft = Offset(x + (slot - bar) / 2, base - stub), size = Size(bar, stub))
            return@forEachIndexed
        }
        val h = (value.coerceAtLeast(0.0) / top * (base - 4.dp.toPx())).toFloat().orZero() // layout: headroom above the tallest bar
        val colour = if (highlighted == null || highlighted == i) style.series else style.rest
        drawRect(colour, topLeft = Offset(x + (slot - bar) / 2, base - h), size = Size(bar, h))
    }
    if (baseline) drawLine(style.axis, Offset(0f, base), Offset(size.width, base), strokeWidth = style.axisWidth.toPx())
}

private fun DrawScope.drawLine(points: List<ChartPoint>, style: ChartStyle, area: Boolean, highlighted: Int?, baseline: Boolean) {
    val values = points.mapNotNull { it.value }
    if (values.isEmpty()) return
    val lo = min(0.0, values.min())
    val hi = max(values.max(), lo + 1e-9)
    val pad = if (highlighted != null) style.dotRadius.toPx() + 2.dp.toPx() else 2.dp.toPx() // layout: so the dot or the line's cap stays inside the plot
    val slot = size.width / points.size
    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
    val xy = points.mapIndexed { i, point ->
        val value = point.value ?: return@mapIndexed null
        val centre = i * slot + slot / 2
        Offset(if (rtl) size.width - centre else centre, (pad + (1 - ((value - lo) / (hi - lo)).toFloat().orZero()) * (size.height - 2 * pad)))
    }
    // The line runs through consecutive points and stops before one still to come.
    val runs = mutableListOf<List<Offset>>()
    var run = mutableListOf<Offset>()
    for (p in xy) {
        if (p == null) {
            if (run.isNotEmpty()) runs += run
            run = mutableListOf()
        } else {
            run += p
        }
    }
    if (run.isNotEmpty()) runs += run
    val stroke = Stroke(width = style.lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (segment in runs) {
        val line = Path().apply { segment.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        if (area) {
            val fill = Path().apply {
                addPath(line)
                lineTo(segment.last().x, size.height)
                lineTo(segment.first().x, size.height)
                close()
            }
            // Fades from the series colour at `plotFade` at the plot's top to clear at its foot.
            drawPath(fill, Brush.verticalGradient(listOf(style.series.copy(alpha = style.series.alpha * style.areaAlpha), Color.Transparent), startY = 0f, endY = size.height))
        }
        if (segment.size == 1) drawCircle(style.series, radius = style.lineWidth.toPx(), center = segment.first())
        else drawPath(line, style.series, style = stroke)
    }
    // Only the stressed point has a dot.
    highlighted?.let { xy.getOrNull(it) }?.let { drawCircle(style.series, radius = style.dotRadius.toPx(), center = it) }
    if (baseline) drawLine(style.axis, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = style.axisWidth.toPx())
}

private fun DrawScope.drawPie(points: List<ChartPoint>, style: ChartStyle) {
    val total = points.sumOf { (it.value ?: 0.0).coerceAtLeast(0.0) }
    if (total <= 0.0) return
    var start = -90f
    points.forEachIndexed { i, point ->
        val sweep = ((point.value ?: 0.0).coerceAtLeast(0.0) / total * 360.0).toFloat()
        drawArc(style.palette[i % style.palette.size], start, sweep, useCenter = true)
        start += sweep
    }
    // Slices are separated by the background, so neighbours stay apart whatever their colours.
    start = -90f
    val r = size.minDimension / 2
    for (point in points) {
        val angle = Math.toRadians(start.toDouble())
        drawLine(style.background, center, center + Offset((r * kotlin.math.cos(angle)).toFloat(), (r * kotlin.math.sin(angle)).toFloat()), strokeWidth = style.separatorWidth.toPx())
        start += ((point.value ?: 0.0).coerceAtLeast(0.0) / total * 360.0).toFloat()
    }
}
