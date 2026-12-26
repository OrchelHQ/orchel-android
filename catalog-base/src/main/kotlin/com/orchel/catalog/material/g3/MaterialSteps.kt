package com.orchel.catalog.material.g3

import com.orchel.catalog.whole
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.g1.unscaled
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.StepsModel
import com.orchel.catalog.recipe
import com.orchel.core.contract.StepState

/**
 * [com.orchel.catalog.Material3Pack]'s `Steps` (parts `steps`, `current`): Material 3 has no stepper,
 * so each step is a Material `Surface` marker joined by connectors, with its title (the current one
 * bold), across the width, or down the side as a timeline with `orientation: vertical` (catalog-range)
 * and past 130% font scale. A step's state is its own `state` when it gives one, else its place against
 * `current`: done is a check (`stepsDone`), current its number (`current`), to come its number in an
 * outlined circle (`stepsMarker`), failed a cross in `stepsError`; a connector after a done step is
 * `stepsConnectorDone`. A step's `description` and `caption` go under its title (in a timeline the
 * caption at the title's end). A list of known size, each step one node saying "Step n of m: title,
 * state", then its description and caption.
 */
internal object MaterialSteps : A2uiComponent {
    override val name = "Steps"
    override val description = "Progress through a sequence of steps."
    override val properties = G3Properties.stepsList

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val model = StepsModel.of(properties, properties.bind(G3Properties.current)?.whole(), LocalDensity.current.fontScale)
        if (model.titles.isEmpty()) return
        // census-batch-6: a looked Steps draws its look under every drawer set.
        properties.lookObject()?.let { return com.orchel.catalog.style.LookSteps(model, it, modifier) }
        val recipe = recipe("Steps")
        val list = Modifier.semantics { collectionInfo = CollectionInfo(rowCount = model.titles.size, columnCount = 1) }
        val description = recipe.part("stepsDescription")
        val caption = recipe.part("stepsCaption")
        if (model.vertical) {
            val vertical = recipe.part("stepsVertical")
            val marker = recipe.part("stepsMarker")
            Column(modifier.fillMaxWidth().then(list)) {
                model.items.forEachIndexed { index, item ->
                    val last = index == model.items.lastIndex
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).step(model, index), horizontalArrangement = Arrangement.spacedBy(vertical.gap)) {
                        // The marker column: the marker, then the connector down to the next step.
                        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Marker(model, index)
                            if (!last) Connector(visible = true, done = model.connectorDone(index), modifier = Modifier.weight(1f), vertical = true)
                        }
                        Column(Modifier.weight(1f).then(if (last) Modifier else Modifier.padding(bottom = vertical.gap))) {
                            Row(Modifier.fillMaxWidth().heightIn(min = marker.height), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(vertical.gap)) {
                                Title(model, index, TextAlign.Start, Modifier.weight(1f))
                                item.caption?.let { Text(it, style = caption.text) }
                            }
                            item.description?.let { Text(it, style = description.text) }
                        }
                    }
                }
            }
        } else {
            val steps = recipe.part("steps")
            val title = recipe.part("stepsTitle")
            Row(modifier.fillMaxWidth().then(list)) {
                model.items.forEachIndexed { index, item ->
                    Column(Modifier.weight(1f).heightIn(min = steps.minHeight).step(model, index), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(steps.gap)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Connector(visible = index > 0, done = index > 0 && model.connectorDone(index - 1), modifier = Modifier.weight(1f))
                            Marker(model, index)
                            Connector(visible = index < model.titles.lastIndex, done = model.connectorDone(index), modifier = Modifier.weight(1f))
                        }
                        Title(model, index, TextAlign.Center, Modifier.padding(horizontal = title.paddingX))
                        item.description?.let { Text(it, Modifier.padding(horizontal = title.paddingX), style = description.text, textAlign = TextAlign.Center) }
                        item.caption?.let { Text(it, Modifier.padding(horizontal = title.paddingX), style = caption.text, textAlign = TextAlign.Center) }
                    }
                }
            }
        }
    }
}

private fun Modifier.step(model: StepsModel, index: Int): Modifier = semantics(mergeDescendants = true) {
    contentDescription = model.spoken(index)
    collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
}

@Composable
private fun Marker(model: StepsModel, index: Int) {
    val recipe = recipe("Steps")
    val state = model.stateOf(index)
    val marker = when (state) {
        StepState.DONE -> recipe.part("stepsDone")
        StepState.CURRENT -> recipe.part("current")
        StepState.UPCOMING, StepState.ERROR -> recipe.part("stepsMarker")
    }
    // A failed step: the marker's size and shape, filled in the error tone with no edge.
    val error = recipe.part("stepsError").takeIf { state == StepState.ERROR }
    val icon = recipe.part("stepsDone")
    Surface(
        Modifier.size(width = marker.width, height = marker.height).clearAndSetSemantics { },
        shape = marker.shape,
        color = error?.background ?: marker.background,
        contentColor = error?.content ?: marker.content,
        border = if (error == null && marker.hasBorder) BorderStroke(marker.borderWidth, marker.border) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (state) {
                StepState.DONE -> CatalogIcon(iconRole("check"), modifier = Modifier.size(icon.iconSize))
                StepState.ERROR -> CatalogIcon(iconRole("close"), modifier = Modifier.size(icon.iconSize))
                else -> Text("${index + 1}", style = marker.type.unscaled())
            }
        }
    }
}

/** A connector, across or (in a timeline) down; its thickness is `stepsConnector`'s height either way. */
@Composable
private fun Connector(visible: Boolean, done: Boolean, modifier: Modifier, vertical: Boolean = false) {
    val recipe = recipe("Steps")
    val line = recipe.part("stepsConnector")
    val color = if (!visible) Color.Transparent else if (done) recipe.part("stepsConnectorDone").background else line.background
    Box((if (vertical) modifier.width(line.height) else modifier.height(line.height)).background(color))
}

@Composable
private fun Title(model: StepsModel, index: Int, align: TextAlign, modifier: Modifier) {
    val current = model.stateOf(index) == StepState.CURRENT
    val title = recipe("Steps").part(if (current) "currentTitle" else "stepsTitle")
    Text(
        model.titles[index],
        // The part's fill (none in the shipped packs) behind the title.
        modifier.background(title.background.takeOrElse { Color.Transparent }),
        color = title.content,
        // The current step's weight is its recipe type's (`currentTitle`).
        style = title.type,
        textAlign = align,
    )
}
