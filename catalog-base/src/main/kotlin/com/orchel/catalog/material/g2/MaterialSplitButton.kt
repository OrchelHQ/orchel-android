package com.orchel.catalog.material.g2

import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.graphics.takeOrElse
import com.orchel.catalog.material.g3.menuIconSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.SplitButtonShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.ChildContent
import com.orchel.catalog.g2.ControlSize
import com.orchel.catalog.g2.SplitButtonComponent
import com.orchel.catalog.g2.SplitButtonModel
import com.orchel.catalog.g2.SplitItem
import com.orchel.catalog.g2.SplitStyle
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.recipe
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.ui.unit.takeOrElse

/**
 * [com.orchel.catalog.Material3Pack]'s `SplitButton` (parts `container`, `primary`, `label`, `icon`,
 * `trailing`, `menu`) on Material 3 Expressive's `SplitButtonLayout` with `SplitButtonDefaults`'
 * leading and trailing buttons at the button sizes Material gives `small`, `medium` and `large` (its
 * extra small, small and medium heights, as Button's), each a 48 dp target. Both parts' colours, edge
 * and elevation are the recipe's `primary` and `trailing` on the size and style (`filled`, `tonal`,
 * `outline`, `elevated`), and its `disabled` state when disabled. The trailing part is named "More
 * options", says expanded or collapsed, takes the recipe's `expanded` shape while open and opens the
 * menu: Material's menu surface and `DropdownMenuItem`s in the overlay host's anchored layer, an item's
 * check mark, dimming and destructive colour from `menuSelected`, `menuDisabled` and `menuDestructive`.
 */
internal object MaterialSplitButton : SplitButtonComponent() {

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun Draw(model: SplitButtonModel, modifier: Modifier) {
        val recipe = recipe("SplitButton", null, setOf(if (model.open) "expanded" else "collapsed"))
        // census-batch-6: a looked SplitButton draws its two parts by its look under every drawer set; the menu stays the pack's.
        model.look?.let {
            com.orchel.catalog.style.LookSplitButton(model, it, modifier)
            Menu(model, recipe)
            return
        }
        val details = model.details
        val primary = recipe.part("primary", *details)
        val trailing = recipe.part("trailing", *details)
        val disabled = recipe.with("disabled")
        // Disabled is the state's own fill and content, whatever the style (a style's detail would otherwise win over it).
        val offPrimary = disabled.part("primary")
        val offTrailing = disabled.part("trailing")
        // The size's height from the recipe (renderer-parity, an honoured pair); Material 3 Expressive's split button
        // heights for the button sizes (extra small, small and medium) where the pack gives none.
        val height = primary.height.takeOrElse {
            when (model.size) {
                ControlSize.SMALL -> SplitButtonDefaults.ExtraSmallContainerHeight
                ControlSize.MEDIUM -> SplitButtonDefaults.SmallContainerHeight
                ControlSize.LARGE -> SplitButtonDefaults.MediumContainerHeight
            }
        }
        val trailingHeight = trailing.height.takeOrElse { height }
        val elevated = model.style == SplitStyle.ELEVATED
        SplitButtonLayout(
            leadingButton = {
                // Each part's pressed layer in its recipe `overlay`: Material's ripple in that colour.
                CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = primary.overlay)) {
                SplitButtonDefaults.LeadingButton(
                    onClick = model.onPrimary,
                    modifier = Modifier.heightIn(min = height),
                    enabled = model.enabled,
                    shapes = SplitButtonDefaults.leadingButtonShapesFor(height),
                    colors = ButtonDefaults.buttonColors(containerColor = primary.background, contentColor = primary.content, disabledContainerColor = offPrimary.background, disabledContentColor = offPrimary.content),
                    elevation = if (elevated) ButtonDefaults.elevatedButtonElevation(defaultElevation = primary.elevationLevel) else null,
                    border = edge(primary, model.enabled),
                    contentPadding = SplitButtonDefaults.leadingButtonContentPaddingFor(height),
                ) {
                    CompositionLocalProvider(LocalOrchelContentColor provides LocalContentColor.current) {
                        model.icon?.let { name ->
                            catalogIcon(name, SplitButtonDefaults.leadingButtonIconSizeFor(height))?.let {
                                Icon(it, contentDescription = null, modifier = Modifier.size(SplitButtonDefaults.leadingButtonIconSizeFor(height)))
                                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
                            }
                        }
                        // The recipe's label type over Material's for the height.
                        ChildContent(model.label, label = ButtonDefaults.textStyleFor(height).merge(primary.type))
                    }
                }
                }
            },
            trailingButton = {
                val shapes = if (model.open) recipe.part("trailing", *details).shape.let { SplitButtonShapes(it, it, it) } else SplitButtonDefaults.trailingButtonShapesFor(height)
                CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = trailing.overlay)) {
                SplitButtonDefaults.TrailingButton(
                    onClick = model.toggle,
                    modifier = Modifier.heightIn(min = trailingHeight).overlayTrigger(model.trigger).semantics { model.trailingSemantics(this) },
                    enabled = model.enabled,
                    shapes = shapes,
                    colors = ButtonDefaults.buttonColors(containerColor = trailing.background, contentColor = trailing.content, disabledContainerColor = offTrailing.background, disabledContentColor = offTrailing.content),
                    elevation = if (elevated) ButtonDefaults.elevatedButtonElevation(defaultElevation = trailing.elevationLevel) else null,
                    border = edge(trailing, model.enabled),
                    contentPadding = SplitButtonDefaults.trailingButtonContentPaddingFor(height),
                ) {
                    val size = SplitButtonDefaults.trailingButtonIconSizeFor(height)
                    catalogIcon(iconRole(if (model.open) "expandLess" else "expandMore"), size)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(size)) }
                }
                }
            },
            modifier = modifier,
            spacing = SplitButtonDefaults.Spacing,
        )
        Menu(model, recipe)
    }

    /** An outline part's edge, faded as Material's disabled outline is; none for the other styles. */
    private fun edge(style: PartStyle, enabled: Boolean): BorderStroke? =
        if (style.hasBorder) BorderStroke(style.borderWidth, if (enabled) style.border else style.border.copy(alpha = style.border.alpha * style.alpha)) else null

    /** The menu the trailing part opens, anchored to it in the overlay host. */
    @Composable
    private fun Menu(model: SplitButtonModel, recipe: Recipe) {
        Overlay(model.open, onDismiss = model.close, kind = OverlayKind.ANCHORED, trigger = model.trigger) {
            val menu = recipe.part("menu")
            Surface(
                Modifier.padding(vertical = recipe("Menu").part("containerOuter").paddingY),
                shape = menu.shape,
                color = menu.background.takeOrElse { MenuDefaults.containerColor }, // Material's own where the pack leaves it (renderer-parity)
                shadowElevation = menu.elevationLevel,
            ) {
                Column(
                    Modifier
                        .width(IntrinsicSize.Max)
                        .padding(vertical = menu.paddingY)
                        .semantics { collectionInfo = CollectionInfo(rowCount = model.items.size, columnCount = 1) },
                ) {
                    model.items.forEachIndexed { index, item -> Item(model, item, index, recipe) }
                }
            }
        }
    }

    @Composable
    private fun Item(model: SplitButtonModel, item: SplitItem, index: Int, recipe: Recipe) {
        val tint = when {
            item.destructive -> recipe.part("menuDestructive").content
            item.selected == true -> recipe.part("menuSelected").content
            else -> Color.Unspecified
        }
        val dim = recipe.part("menuDisabled").opacity ?: 1f
        // The menu's rows' icon size, as the Menu's own items read it.
        val glyph = menuIconSize(recipe("Menu").part("items").iconSize)
        val defaults = MenuDefaults.itemColors()
        val colors = if (tint.isSpecified) {
            MenuDefaults.itemColors(
                textColor = tint, leadingIconColor = tint, trailingIconColor = tint,
                disabledTextColor = tint.copy(alpha = tint.alpha * dim), disabledLeadingIconColor = tint.copy(alpha = tint.alpha * dim), disabledTrailingIconColor = tint.copy(alpha = tint.alpha * dim),
            )
        } else {
            defaults
        }
        DropdownMenuItem(
            text = { Text(item.label) },
            onClick = item.press,
            enabled = item.enabled,
            modifier = Modifier.fillMaxWidth().semantics {
                collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                model.itemSemantics(this, item)
            },
            leadingIcon = item.icon?.let { name -> { catalogIcon(name)?.let { Icon(it, contentDescription = null, Modifier.size(glyph)) } } },
            // A check place only when the item has `selected`; the mark shows while it is on.
            trailingIcon = item.selected?.let { on -> { catalogIcon(iconRole("check"))?.let { Icon(it, contentDescription = null, modifier = Modifier.size(glyph).alpha(if (on) 1f else 0f)) } } },
            colors = colors,
        )
    }
}
