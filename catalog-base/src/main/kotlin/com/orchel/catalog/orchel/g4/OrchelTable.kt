package com.orchel.catalog.orchel.g4

import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.g4.TableComponent
import com.orchel.catalog.g4.TableGrid
import com.orchel.catalog.g4.TableModel
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Table` (parts `header`, `rows`): the shared [TableGrid] in a
 * framed panel, header cells over the data cells, numeric columns end-aligned, rows ruled; it scrolls
 * sideways when wider than the surface. A header is its type at semi-bold: the system tier's type
 * scale, which is closed, has no such step, so no pack can change that one weight.
 */
internal object OrchelTable : TableComponent() {
    @Composable
    override fun A2uiComponentScope.DrawTable(model: TableModel, modifier: Modifier) {
        val recipe = recipe("Table")
        val headers = recipe.part("header")
        val rows = recipe.part("rows")
        val rule = recipe.part("rowsRule")
        val column = recipe.part("rowsColumn")
        // A table bleeds (design-foundations): it spans the width and scrolls under the edge, its first
        // column's text on the gutter. Unbled (in a container) it keeps its frame.
        val bled = LocalBled.current
        val last = model.columns.size - 1
        Box(modifier.fillMaxWidth().then(if (bled > 0.dp) Modifier else Modifier.partSurface(recipe.part("rowsFrame")))) { // layout: the gutter's arithmetic, no size of its own
            TableGrid(model, minColumn = column.minWidth, maxColumn = column.width) { row, columnIndex, text ->
                val header = row == 0
                val cell = if (header) headers else rows
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = cell.minHeight)
                        .background(cell.background)
                        .drawBehind { if (row < model.rows.size) drawLine(rule.background, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), rule.height.toPx()) }
                        .padding(
                            start = cell.paddingX + if (columnIndex == 0) bled else 0.dp, // layout: the gutter's arithmetic, no size of its own
                            end = cell.paddingX + if (columnIndex == last) bled else 0.dp, // layout: the gutter's arithmetic, no size of its own
                            top = cell.paddingY,
                            bottom = cell.paddingY,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val style = if (header) cell.type.copy(fontWeight = FontWeight.SemiBold) else cell.type
                    BasicText(
                        text,
                        Modifier.fillMaxWidth(),
                        style = style.copy(
                            color = cell.content,
                            textAlign = if (model.columns[columnIndex].numeric) TextAlign.End else TextAlign.Start,
                        ),
                    )
                }
            }
        }
    }
}
