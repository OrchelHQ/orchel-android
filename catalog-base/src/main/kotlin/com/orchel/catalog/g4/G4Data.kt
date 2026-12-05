package com.orchel.catalog.g4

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
)

/** A chart's style from the `Chart` recipe, the same for every drawer set. */
internal fun chartStyleOf(recipe: Recipe): ChartStyle {
    val plot = recipe.part("plot")
    val axis = recipe.part("plotAxis")
    val line = recipe.part("plotLine")
    val pie = recipe.part("plotPie")
    val legend = recipe.part("plotLegend")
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
        areaAlpha = recipe.part("plotArea").opacity ?: 1f,
        legendWidth = legend.width,
        legendHeight = legend.height,
        legendShape = legend.shape,
    )
}

/**
 * A chart, shared by the packs: the plot on a Canvas (named by the description, the required text
 * alternative, role image), axis labels under bar, line and area, and the values as a readable list
 * of "label: value" (a pie's list is its legend). No animation, so reduce motion needs nothing.
 */
@Composable
internal fun ChartView(model: ChartModel, style: ChartStyle, modifier: Modifier = Modifier) {
    val points = model.points
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(style.gap)) {
        // A sparkline has no axis or list to say its values, so its description carries them.
        val described = if (model.type == ChartType.SPARKLINE && points.isNotEmpty()) {
            model.description + ". " + points.joinToString(", ") { "${it.label}: ${displayValue(it.value)}" }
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
            ChartType.SPARKLINE -> Canvas(plot.fillMaxWidth().height(style.sparklineHeight)) { drawLine(points, style, area = false, dots = false) }
            else -> {
                Canvas(plot.fillMaxWidth().height(style.plotHeight)) {
                    when (model.type) {
                        ChartType.BAR -> drawBars(points, style)
                        ChartType.AREA -> drawLine(points, style, area = true, dots = true)
                        else -> drawLine(points, style, area = false, dots = true)
                    }
                }
                // The axis labels are the value list (design-foundations: no second line of data under the
                // plot): each label is drawn as its category and read as its category and value.
                Row(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(points.size, 1) }) {
                    points.forEachIndexed { i, point ->
                        BasicText(
                            point.label,
                            Modifier.weight(1f).clearAndSetSemantics {
                                collectionItemInfo = CollectionItemInfo(i, 1, 0, 1)
                                contentDescription = "${point.label}: ${displayValue(point.value)}"
                            },
                            style = style.label.copy(textAlign = TextAlign.Center),
                            maxLines = 1,
                        )
                    }
                }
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
                        contentDescription = "${point.label}: ${displayValue(point.value)}"
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(style.gap),
                ) {
                    if (model.type == ChartType.PIE) {
                        Box(Modifier.size(style.legendWidth, style.legendHeight).background(style.palette[i % style.palette.size], style.legendShape))
                    }
                    BasicText("${point.label} ${displayValue(point.value)}", style = style.label)
                }
            }
        }
    }
}

private fun DrawScope.drawBars(points: List<ChartPoint>, style: ChartStyle) {
    if (points.isEmpty()) return
    val top = points.maxOf { it.value }.coerceAtLeast(0.0).takeIf { it > 0 } ?: 1.0
    val slot = size.width / points.size
    val bar = slot * 0.6f
    val base = size.height - style.axisWidth.toPx()
    points.forEachIndexed { i, point ->
        val h = (point.value.coerceAtLeast(0.0) / top * (base - 4.dp.toPx())).toFloat() // layout: headroom above the tallest bar
        val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - (i + 1) * slot else i * slot
        drawRect(style.series, topLeft = Offset(x + (slot - bar) / 2, base - h), size = Size(bar, h))
    }
    drawLine(style.axis, Offset(0f, base), Offset(size.width, base), strokeWidth = style.axisWidth.toPx())
}

private fun DrawScope.drawLine(points: List<ChartPoint>, style: ChartStyle, area: Boolean, dots: Boolean) {
    if (points.isEmpty()) return
    val lo = min(0.0, points.minOf { it.value })
    val hi = max(points.maxOf { it.value }, lo + 1e-9)
    val pad = if (dots) 6.dp.toPx() else 2.dp.toPx() // layout: so a dot or the line's cap stays inside the plot
    val slot = size.width / points.size
    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
    val xy = points.mapIndexed { i, point ->
        val centre = i * slot + slot / 2
        Offset(if (rtl) size.width - centre else centre, (pad + (1 - (point.value - lo) / (hi - lo)) * (size.height - 2 * pad)).toFloat())
    }
    val line = Path().apply { xy.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    if (area) {
        val fill = Path().apply {
            addPath(line)
            lineTo(xy.last().x, size.height)
            lineTo(xy.first().x, size.height)
            close()
        }
        drawPath(fill, style.series.copy(alpha = style.areaAlpha))
    }
    drawPath(line, style.series, style = Stroke(width = style.lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (dots) for (p in xy) drawCircle(style.series, radius = style.dotRadius.toPx(), center = p)
    if (dots) drawLine(style.axis, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = style.axisWidth.toPx())
}

private fun DrawScope.drawPie(points: List<ChartPoint>, style: ChartStyle) {
    val total = points.sumOf { it.value.coerceAtLeast(0.0) }
    if (total <= 0.0) return
    var start = -90f
    points.forEachIndexed { i, point ->
        val sweep = (point.value.coerceAtLeast(0.0) / total * 360.0).toFloat()
        drawArc(style.palette[i % style.palette.size], start, sweep, useCenter = true)
        start += sweep
    }
    // Slices are separated by the background, so neighbours stay apart whatever their colours.
    start = -90f
    val r = size.minDimension / 2
    for (point in points) {
        val angle = Math.toRadians(start.toDouble())
        drawLine(style.background, center, center + Offset((r * kotlin.math.cos(angle)).toFloat(), (r * kotlin.math.sin(angle)).toFloat()), strokeWidth = style.separatorWidth.toPx())
        start += (point.value.coerceAtLeast(0.0) / total * 360.0).toFloat()
    }
}
