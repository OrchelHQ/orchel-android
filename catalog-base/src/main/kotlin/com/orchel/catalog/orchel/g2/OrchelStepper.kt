package com.orchel.catalog.orchel.g2

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.StepperComponent
import com.orchel.catalog.g2.StepperModel
import com.orchel.catalog.g2.stepperValue
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Stepper` (parts `label`, `decrement`, `value`,
 * `increment`, `empty`): the label, then two outlined `UnstyledButton`s ("Decrease" and "Increase" with
 * the label, disabled at a bound) around the value. The value is the adjustable element: a value picker
 * with the range, `setProgress`, increment and decrement actions, a polite live region and arrow keys.
 *
 * catalog-range: `compact` is one pill (the `empty` part's shape in `valueCompact`'s fill) of the
 * compact buttons and value, with no visible label; `emptyLabel` at the minimum is one `UnstyledButton`
 * in the `empty` part in place of the buttons, raising the increment; `enabled` false disables both
 * buttons; with `increment` and `decrement` each button raises its action and the value is only shown.
 *
 * orchel-drawer-fidelity: each part is drawn at its `width` and `height` where the recipe names them,
 * else at its `minWidth` and `minHeight` as before, and answers touches on at least `sys.size.target`
 * each way; the pill and the `empty` button cast their part's `elevation`.
 */
internal object OrchelStepper : StepperComponent() {

    @Composable
    override fun Draw(model: StepperModel, modifier: Modifier) {
        val recipe = recipe("Stepper")
        val label = recipe.part("label")
        if (model.compact) {
            Box(modifier, contentAlignment = Alignment.CenterStart) { if (model.showsEmpty) Empty(model, recipe) else Pill(model, recipe) }
            return
        }
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(label.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(model.label, label.type, label.content, Modifier.weight(1f).clearAndSetSemantics {})
            if (model.showsEmpty) {
                Empty(model, recipe)
                return@Row
            }
            StepButton("decrement", "", "remove", "Decrease ${model.label}", model.canDecrement) { model.decrement() }
            Value(model, recipe, "")
            StepButton("increment", "", "add", "Increase ${model.label}", model.canIncrement) { model.increment() }
        }
    }

    /**
     * The value: the adjustable element, in `value` on [detail] (`Compact` in the pill), drawn at the
     * part's `width` and `height` where it names them (orchel-drawer-fidelity), else at least its `minWidth`.
     */
    @Composable
    private fun Value(model: StepperModel, recipe: Recipe, detail: String) {
        val value = recipe.part("value", detail)
        val focused = recipe.with("focused").part("value", detail)
        val interactions = remember { MutableInteractionSource() }
        BasicText(
            model.shown,
            style = value.text.copy(textAlign = TextAlign.Center),
            modifier = Modifier
                .then(if (value.width.isSpecified) Modifier.width(value.width) else Modifier.widthIn(min = recipe.part("value").minWidth))
                .then(if (value.height.isSpecified) Modifier.height(value.height) else Modifier)
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, offset = focused.focusRingWidth)
                .focusable(interactionSource = interactions)
                .stepperValue(model)
                .wrapContentHeight(),
        )
    }

    /**
     * `compact`: one pill of minus, value and plus, the label its name only. Each is drawn at its
     * part's size, and the pill's fill (`valueCompact`, in `empty`'s shape) casts `valueCompact`'s
     * `elevation`. The minus and plus answer touches on their half of the pill each (split at the
     * value's middle), at least `sys.size.target` wide and tall, grown past the pill's ends where a
     * half is narrower; the layout takes the touch areas, the pill centred in it, as `touchTarget` does.
     */
    @Composable
    private fun Pill(model: StepperModel, recipe: Recipe) {
        val fill = recipe.part("value", "Compact")
        val shape = recipe.part("empty").shape
        val target = LocalOrchelTokens.current.interactiveSize
        val down = Step("decrement", "remove", "Decrease ${model.label}", model.canDecrement) { model.decrement() }
        val up = Step("increment", "add", "Increase ${model.label}", model.canIncrement) { model.increment() }
        val downTouches = remember { MutableInteractionSource() }
        val upTouches = remember { MutableInteractionSource() }
        Layout(
            content = {
                Box(Modifier.packShadow(fill.elevation, shape).partSurface(fill, shape))
                StepVisual(down, "Compact", downTouches)
                StepVisual(up, "Compact", upTouches)
                StepTouch(down, downTouches, Modifier)
                Value(model, recipe, "Compact")
                StepTouch(up, upTouches, Modifier)
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val (surface, downVisual, upVisual, downTouch, value, upTouch) = measurables
            val minus = downVisual.measure(loose)
            val plus = upVisual.measure(loose)
            val shown = value.measure(loose)
            val width = minus.width + shown.width + plus.width
            val height = maxOf(minus.height, shown.height, plus.height)
            val side = target.roundToPx()
            val split = minus.width + shown.width / 2
            val before = (side - split).coerceAtLeast(0) // layout: the minus half's growth past the pill's start
            val after = (side - (width - split)).coerceAtLeast(0) // layout: the plus half's growth past its end
            val tall = maxOf(height, side)
            val pill = surface.measure(Constraints.fixed(width, height))
            val minusArea = downTouch.measure(Constraints.fixed(before + split, tall))
            val plusArea = upTouch.measure(Constraints.fixed(width - split + after, tall))
            layout(before + width + after, tall) {
                val top = (tall - height) / 2
                pill.place(before, top)
                minus.place(before, top + (height - minus.height) / 2)
                shown.place(before + minus.width, top + (height - shown.height) / 2)
                plus.place(before + minus.width + shown.width, top + (height - plus.height) / 2)
                minusArea.place(0, 0)
                plusArea.place(before + split, 0)
            }
        }
    }

    /**
     * `emptyLabel` at the minimum: one button in the `empty` part, raising the increment, drawn at the
     * part's `width` and `height` where it names them, else at least its `minWidth` and `minHeight`, with
     * its `elevation`; it answers touches on at least `sys.size.target` each way, centred on it.
     */
    @Composable
    private fun Empty(model: StepperModel, recipe: Recipe) {
        val enabled = model.canIncrement
        val states = recipe("Stepper", states = setOfNotNull("disabled".takeUnless { enabled }))
        val empty = states.part("empty")
        val focused = states.with("focused").part("empty")
        val interactions = remember { MutableInteractionSource() }
        val target = LocalOrchelTokens.current.interactiveSize
        UnstyledButton(
            onClick = { model.increment() },
            enabled = enabled,
            modifier = Modifier
                .semantics { contentDescription = model.emptyName }
                .sizeIn(minWidth = target, minHeight = target),
            interactionSource = interactions,
        ) {
            Box(
                Modifier
                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = empty.shape, offset = focused.focusRingWidth)
                    .drawnSize(empty)
                    .alpha(empty.alpha)
                    .packShadow(empty.elevation, empty.shape)
                    .partSurface(empty)
                    .indication(interactions, states.indication("empty"))
                    .padding(horizontal = empty.paddingX),
                contentAlignment = Alignment.Center,
            ) { BasicText(model.emptyLabel.orEmpty(), style = empty.text) }
        }
    }

    /** One of the two buttons: what it raises and how it is named. */
    private class Step(val part: String, val icon: String, val name: String, val enabled: Boolean, val onClick: () -> Unit)

    /** One of the two buttons, outside the pill: its touch area at least `sys.size.target` each way, its part drawn centred in it. */
    @Composable
    private fun StepButton(part: String, detail: String, icon: String, name: String, enabled: Boolean, onClick: () -> Unit) {
        val step = Step(part, icon, name, enabled, onClick)
        val interactions = remember { MutableInteractionSource() }
        val target = LocalOrchelTokens.current.interactiveSize
        StepTouch(step, interactions, Modifier.sizeIn(minWidth = target, minHeight = target)) { StepVisual(step, detail, interactions) }
    }

    /** What answers a button's touches, focus and name: its area, the drawn part inside it. */
    @Composable
    private fun StepTouch(step: Step, interactions: MutableInteractionSource, modifier: Modifier, content: @Composable () -> Unit = {}) {
        UnstyledButton(
            onClick = step.onClick,
            enabled = step.enabled,
            modifier = modifier.semantics { contentDescription = step.name },
            interactionSource = interactions,
            content = content,
        )
    }

    /**
     * A button as drawn, from its own part on [detail]: at the part's `width` and `height` where it names
     * them, else at its `minWidth` and `minHeight` as before; its press shown in its shape.
     */
    @Composable
    private fun StepVisual(step: Step, detail: String, interactions: MutableInteractionSource) {
        val recipe = recipe("Stepper", states = setOfNotNull("disabled".takeUnless { step.enabled }))
        val style = recipe.part(step.part, detail)
        val base = recipe.part(step.part)
        val focused = recipe.with("focused").part(step.part, detail)
        Box(
            Modifier
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = focused.focusRingWidth)
                .size(style.width.takeOrElse { base.minWidth }, style.height.takeOrElse { base.minHeight })
                .alpha(style.alpha)
                .packShadow(style.elevation, style.shape)
                .clip(style.shape)
                .indication(interactions, recipe.indication(step.part, detail))
                .border(style.borderWidth, style.border, style.shape),
            contentAlignment = Alignment.Center,
        ) { Glyph(step.icon, style.content, size = base.iconSize) }
    }
}

/** [style]'s `width` and `height` where it names them, else at least its `minWidth` and `minHeight`. */
private fun Modifier.drawnSize(style: PartStyle): Modifier =
    then(if (style.width.isSpecified) Modifier.width(style.width) else Modifier.widthIn(min = style.minWidth))
        .then(if (style.height.isSpecified) Modifier.height(style.height) else Modifier.heightIn(min = style.minHeight))

private operator fun <T> List<T>.component6(): T = get(5)
