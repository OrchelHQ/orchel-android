package com.orchel.catalog.orchel.g2

import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.ChildContent
import com.orchel.catalog.g2.SplitButtonComponent
import com.orchel.catalog.g2.SplitButtonModel
import com.orchel.catalog.g2.SplitItem
import com.orchel.catalog.orchel.g3.OrchelTarget
import com.orchel.catalog.orchel.g3.partPanel
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.orchel.touchTarget
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `SplitButton` (parts `container`, `primary`, `label`, `icon`,
 * `trailing`, `menu`) on Compose Unstyled's `UnstyledButton`: two targets `container.gap` apart, each
 * read on its size and style (`primary` ⊕ `primary<Size>` ⊕ `primary<Style>`, `trailing` likewise), at
 * the recipe's visual height inside a target of its `minHeight`, with its overlay, focus ring, elevation
 * and `disabled` state. The trailing part, a chevron, is named "More options", says expanded or
 * collapsed and takes the `expanded` shape while open; it opens the menu in the overlay host's anchored
 * layer: the `menu` part's panel holding the pack's Menu item rows, each item's check mark, dimming and
 * destructive colour from `menuSelected`, `menuDisabled` and `menuDestructive`. On Compose foundation.
 */
internal object OrchelSplitButton : SplitButtonComponent() {

    @Composable
    override fun Draw(model: SplitButtonModel, modifier: Modifier) {
        val recipe = recipe("SplitButton", null, setOfNotNull(if (model.open) "expanded" else "collapsed", "disabled".takeUnless { model.enabled }))
        // census-batch-6: a looked SplitButton draws its two parts by its look under every drawer set; the menu stays the pack's.
        model.look?.let {
            com.orchel.catalog.style.LookSplitButton(model, it, modifier)
            Menu(model, recipe)
            return
        }
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(recipe.part("container").gap), verticalAlignment = Alignment.CenterVertically) {
            Part(model, recipe, "primary", model.onPrimary, Modifier) { ink ->
                val primary = recipe.part("primary", *model.details)
                val icon = recipe.part("icon")
                Row(horizontalArrangement = Arrangement.spacedBy(primary.gap), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(model.icon, ink, size = icon.iconSize)
                    ChildContent(model.label, label = primary.type)
                }
            }
            Part(model, recipe, "trailing", model.toggle, Modifier.overlayTrigger(model.trigger), semantics = { model.trailingSemantics(this) }) { ink ->
                val trailing = recipe.part("trailing", *model.details)
                Glyph(iconRole(if (model.open) "expandLess" else "expandMore"), ink, size = trailing.iconSize)
            }
        }
        Menu(model, recipe)
    }

    /** One of the two targets, drawn as the recipe's [part] on the model's size and style. */
    @Composable
    private fun Part(
        model: SplitButtonModel,
        recipe: Recipe,
        part: String,
        onClick: () -> Unit,
        modifier: Modifier,
        semantics: (SemanticsPropertyReceiver.() -> Unit)? = null,
        content: @Composable (Color) -> Unit,
    ) {
        val details = model.details
        val interactions = remember { MutableInteractionSource() }
        val style = recipe.live(interactions).part(part, *details)
        // Disabled is the state's own fill and content, whatever the style (a style's detail would otherwise win over it).
        val off = recipe.part(part).takeUnless { model.enabled }
        // The enabled fill and content, read whatever the state (the honoured `primaryTonal.background` and
        // `.content`); disabled draws `off`'s.
        val fill = style.background
        val ink = style.content
        val focused = recipe.with("focused").part(part, *details)
        val visual = style.height.takeOrElse { style.minHeight }
        UnstyledButton(
            onClick = onClick,
            enabled = model.enabled,
            contentPadding = PaddingValues(horizontal = style.paddingX),
            modifier = modifier
                .then(if (semantics != null) Modifier.semantics(properties = semantics) else Modifier)
                // A part drawn smaller than the target (a small split button) still takes the target's bounds.
                .touchTarget(style.minHeight)
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = focused.focusRingWidth)
                .sizeIn(minWidth = style.minWidth, minHeight = visual)
                .alpha(style.alpha)
                .packShadow(style.elevation, style.shape)
                .partSurface(style, fill = off?.background ?: fill),
            indication = recipe.indication(part, *details),
            interactionSource = interactions,
        ) {
            val shown = off?.content ?: ink
            CompositionLocalProvider(LocalOrchelContentColor provides shown) { content(shown) }
        }
    }

    /** The menu the trailing part opens, anchored to it in the overlay host: the pack's Menu rows in the `menu` panel. */
    @Composable
    private fun Menu(model: SplitButtonModel, recipe: Recipe) {
        Overlay(model.open, onDismiss = model.close, kind = OverlayKind.ANCHORED, trigger = model.trigger) {
            val menu = recipe.part("menu")
            val rows = recipe("Menu", null, setOf("open", "expanded"))
            val frame = rows.part("container")
            Column(
                Modifier
                    .padding(vertical = rows.part("containerOuter").paddingY)
                    .width(IntrinsicSize.Max)
                    .widthIn(min = frame.minWidth, max = frame.width)
                    .partPanel(menu)
                    .padding(vertical = menu.paddingY)
                    .semantics { collectionInfo = CollectionInfo(rowCount = model.items.size, columnCount = 1) },
            ) {
                model.items.forEachIndexed { index, item -> Item(model, item, index, recipe, rows) }
            }
        }
    }

    @Composable
    private fun Item(model: SplitButtonModel, item: SplitItem, index: Int, recipe: Recipe, rows: Recipe) {
        val row = rows.part("items")
        val content = when {
            item.destructive -> recipe.part("menuDestructive").content
            item.selected == true -> recipe.part("menuSelected").content
            else -> row.content
        }.takeOrElse { row.content }
        val dim = if (item.enabled) 1f else recipe.part("menuDisabled").opacity ?: 1f
        OrchelTarget(
            rows,
            "items",
            onClick = item.press,
            enabled = item.enabled,
            modifier = Modifier
                .fillMaxWidth()
                .alpha(dim)
                .semantics {
                    collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                    model.itemSemantics(this, item)
                },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(row.gap)) {
                Glyph(item.icon, content, size = row.iconSize)
                BasicText(item.label, Modifier.weight(1f), style = row.type.copy(color = content))
                // A check place only when the item has `selected`; the mark shows while it is on.
                if (item.selected != null) Glyph(iconRole("check"), content, size = row.iconSize, modifier = Modifier.alpha(if (item.selected) 1f else 0f))
            }
        }
    }
}
