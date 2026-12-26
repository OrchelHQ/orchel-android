package com.orchel.catalog.orchel.g3

import com.orchel.catalog.whole
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g1.unscaled
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.StepsModel
import com.orchel.catalog.recipe
import com.orchel.core.contract.StepState

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Steps` (parts `steps`, `current`): each step's marker and
 * title joined by connectors, across the width, or down the side as a timeline with `orientation:
 * vertical` (catalog-range) and once the font is scaled past 130%, so no title is cut. A step's state
 * is its own `state` when it gives one, else its place against `current`: a done step's marker
 * (`stepsDone`) is a check, the current one (`current`) its number with its title in bold, a step to
 * come (`stepsMarker`) its number, a failed one a cross in `stepsError`; a connector after a done step
 * is `stepsConnectorDone`. A step's `description` (`stepsDescription`) and `caption` (`stepsCaption`)
 * go under its title; in a timeline the caption sits at the title's end. A list of known size, each
 * step one node saying "Step n of m: title, state", then its description and caption. On Compose foundation.
 */
internal object OrchelSteps : A2uiComponent {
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
                                item.caption?.let { OrchelText(it, caption) }
                            }
                            item.description?.let { OrchelText(it, description) }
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
                        item.description?.let { BasicText(it, Modifier.padding(horizontal = title.paddingX), style = description.text.copy(textAlign = TextAlign.Center)) }
                        item.caption?.let { BasicText(it, Modifier.padding(horizontal = title.paddingX), style = caption.text.copy(textAlign = TextAlign.Center)) }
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

/** A step's marker by its state: the part it is drawn as, and its glyph (null for its number). */
@Composable
private fun markerOf(state: StepState): Pair<PartStyle, String?> {
    val recipe = recipe("Steps")
    return when (state) {
        StepState.DONE -> recipe.part("stepsDone") to iconRole("check")
        StepState.CURRENT -> recipe.part("current") to null
        StepState.UPCOMING -> recipe.part("stepsMarker") to null
        StepState.ERROR -> recipe.part("stepsMarker") to iconRole("close")
    }
}

@Composable
private fun Marker(model: StepsModel, index: Int) {
    val recipe = recipe("Steps")
    val state = model.stateOf(index)
    val (marker, glyph) = markerOf(state)
    // A failed step: the marker's size and shape, filled in the error tone with no edge.
    val error = recipe.part("stepsError").takeIf { state == StepState.ERROR }
    val icon = recipe.part("stepsDone")
    Box(
        Modifier
            .size(width = marker.width, height = marker.height)
            .clearAndSetSemantics { }
            .then(if (error != null) Modifier.background(error.background, marker.shape) else Modifier.partPanel(marker)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            error != null -> catalogIcon(iconRole("close"), icon.iconSize)?.let {
                Image(it, contentDescription = null, modifier = Modifier.size(icon.iconSize), colorFilter = ColorFilter.tint(error.content))
            }
            glyph != null -> OrchelIcon(glyph, marker)
            else -> BasicText("${index + 1}", style = marker.type.unscaled().copy(color = marker.content))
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
    BasicText(
        model.titles[index],
        // The part's fill (none in the shipped packs) behind the title.
        modifier.background(title.background.takeOrElse { Color.Transparent }),
        // The current step's weight is its recipe type's (`currentTitle`, emphasized in the orchel pack).
        style = title.text.copy(textAlign = align),
    )
}
