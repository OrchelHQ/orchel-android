package com.orchel.catalog.style

import com.orchel.catalog.g1.exactHeight
import com.orchel.catalog.g1.exactSize
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.NoGutter
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.DrawerEntry
import com.orchel.catalog.g4.NavigationDrawerModel
import com.orchel.catalog.g4.drawerItem
import com.orchel.catalog.g4.drawerItems
import com.orchel.catalog.reportLooks

/** A NavigationDrawer's look, read once. */
internal class DrawerLook(raw: Map<*, *>, reader: StyleReader) {
    /** The panel's greatest width (absent, Material's 360 dp). */
    val width = StyleReader.number(raw["width"]) ?: 360f
    val panel = reader.box(raw)
    private val panelRadius = StyleReader.number(raw["radius"]) ?: 0f

    /** Rounded on the two corners of its open edge (the trailing one; mirrored at right-to-left). */
    val corners = Corners(0f, panelRadius, panelRadius, 0f)
    private val headerRaw = raw["header"] as? Map<*, *>
    val header = reader.box(headerRaw.orEmpty())
    val itemGap = StyleReader.number(raw["itemGap"]) ?: 0f
    private val itemRaw = raw["item"] as? Map<*, *>
    val item = reader.box(itemRaw.orEmpty(), Justify.START, CrossAlign.CENTER)
    val icon = reader.icon(itemRaw?.get("icon") as? Map<*, *>)
    val text = reader.type(itemRaw?.get("text") as? Map<*, *>)
    private val badgeRaw = raw["badge"] as? Map<*, *>
    val badgeSize = StyleReader.number(badgeRaw?.get("size")) ?: 6f
    val badgeFill = reader.names.colour(badgeRaw?.get("fill"))
    private val selectedRaw = raw["selected"] as? Map<*, *>
    val selected = item.copy(
        fill = reader.names.colour(selectedRaw?.get("fill")) ?: item.fill,
        fillSource = selectedRaw?.get("fill")?.let(reader::fillPaint) ?: item.fillSource,
        radius = StyleReader.number(selectedRaw?.get("radius"))?.let { Corners.of(it) } ?: item.radius,
        border = reader.border(selectedRaw?.get("border")) ?: item.border,
        shadow = if (selectedRaw?.containsKey("shadow") == true) reader.names.shadow(selectedRaw["shadow"] ?: "none") ?: ShadowSpec.NONE else item.shadow,
    )
    val selectedText = reader.names.colour(selectedRaw?.get("text"))
    val selectedIcon = reader.names.colour(selectedRaw?.get("icon"))
    val pressed = reader.state(raw["pressed"])
    private val headingRaw = raw["heading"] as? Map<*, *>
    val headingPadding = StyleReader.edges(headingRaw?.get("padding")) ?: Edges.ZERO
    val heading = reader.type(headingRaw?.get("text") as? Map<*, *>)
    val divider = RuleSpec.of(raw["divider"], reader)
}

/**
 * The panel's greatest width a looked drawer's host gives it: its look's `width` (absent, 360), never
 * past the window less 56 dp (census-batch-8: the edge left to the scrim, as iOS caps it).
 */
@androidx.compose.runtime.Composable
internal fun drawerLookWidth(raw: Map<*, *>): Dp {
    val window = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    return minOf(StyleReader.number(raw["width"]) ?: 360f, (window - 56f).coerceAtLeast(0f)).dp
}

/**
 * A NavigationDrawer's panel drawn by its [raw] look, inside whichever host the pack opens it in (its
 * opening, scrim, motion, edge gesture, focus held in the panel and back closing it): the panel (fill,
 * edge, shadow, its open edge's corners) filling the host's height, `padding` inside the window's insets;
 * the header's box round the `header` component, `header.gap` above the items; each group's title
 * (`heading`) after a `divider` (but the first), these and the items `itemGap` apart in one column, each a row (least height,
 * padding, gap, fill, radius, edge, shadow) of its glyph, its label filling the row and the `badge` dot;
 * the selected one in `selected`'s box and colours (the same glyph), pressed in `pressed` (absent, a veil
 * of the label's colour). Each item keeps the pack's tab role, selection, "n of m", name and press.
 */
@Composable
internal fun A2uiComponentScope.LookDrawerPanel(model: NavigationDrawerModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { DrawerLook(raw, StyleReader(names)) }
    val p = look.panel.padding
    val scope = this
    ExactColumn(
        modifier.fillMaxHeight().testTag(MediaLookParts.PANEL)
            .lookBox("container", look.panel, corners = look.corners)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
            .exactPadding(p),
    ) {
        NoGutter {
            model.header?.let { id ->
                val h = look.header.padding
                ExactBox(
                    Modifier.fillRoom().testTag(MediaLookParts.DRAWER_HEADER).lookBox("header", look.header),
                    padding = h,
                ) { scope.ChildById(id) }
                Spacer(Modifier.exactHeight(look.header.gap))
            }
            // One drawn column under the header: the items, each group's divider and title, `itemGap` apart.
            ExactColumn(Modifier.fillRoom().drawerItems(model.count), gap = look.itemGap) {
                var headings = 0
                var dividers = 0
                var firstItem = true
                var firstBadge = true
                for (group in model.groups) {
                    group.heading?.let { title ->
                        val rule = look.divider
                        // A divider before every title but one that opens the list.
                        if ((headings > 0 || !firstItem) && rule != null) {
                            Box(
                                Modifier.fillRoom().exactPadding(horizontal = rule.inset, vertical = 0f).exactHeight(rule.thickness).testTag(MediaLookParts.DIVIDER)
                                    .then(if (dividers == 0) Modifier.reportLooks { listOf(rule.look("divider")) } else Modifier)
                                    .drawBehind { drawRect(rule.color) },
                            )
                            dividers++
                        }
                        val hp = look.headingPadding
                        ExactBox(Modifier.fillRoom().testTag(MediaLookParts.HEADING), padding = hp) {
                            StyledWords(title, look.heading, (if (headings == 0) Modifier.inkLook("heading", look.heading.color) else Modifier).semantics { heading() }, maxLines = 1)
                        }
                        headings++
                    }
                    for (entry in group.entries) {
                        DrawerLookItem(model, entry, look, first = firstItem, firstBadge = firstBadge && entry.badge)
                        firstItem = false
                        if (entry.badge) firstBadge = false
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerLookItem(model: NavigationDrawerModel, entry: DrawerEntry, look: DrawerLook, first: Boolean, firstBadge: Boolean) {
    val selected = model.selected == entry.index
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val partner = look.pressed
    val base = if (selected) look.selected else look.item
    val box = if (pressed && partner != null) base.copy(fill = partner.fill ?: base.fill, fillSource = if (partner.fill != null) partner.fillSource else base.fillSource, shadow = partner.shadow ?: base.shadow) else base
    val ink = (if (selected) look.selectedText else null) ?: look.text.color ?: LocalOrchelContentColor.current
    val glyphInk = (if (selected) look.selectedIcon else null) ?: look.icon.color ?: ink
    val opacity = LocalOrchelTokens.current.opacity
    val p = box.padding
    val part = when {
        selected -> "selected"
        first -> "item"
        else -> null
    }
    // The row in exact px (the proof gate): its least height, padding and gap rounded once.
    AutoLayout(
        StackAxis.ROW,
        remember(box) { BoxSpec(width = StyleLength.Fill, minHeight = box.minHeight, padding = box.padding, gap = box.gap, align = CrossAlign.CENTER) },
        Modifier
            .testTag(MediaLookParts.ITEM)
            .lookFocusRing(focusVisible(interactions), packFocusRing("NavigationDrawer", "items"), box.radius)
            .lookOpacity(if (pressed && partner != null) partner.opacity ?: 1f else 1f)
            .lookBox(part, box)
            .then(if (first && selected) Modifier.reportLooks { listOfNotNull(partLookOf("item", look.item.radius, look.item.fill, look.item.fillSource, look.item.border, look.item.shadow)) } else Modifier)
            .pressVeil(pressed && partner == null, box.radius.shape(), ink, opacity.pressed)
            .drawerItem(model, entry, null, interactions),
    ) {
        entry.icon?.let { LookGlyph(it, look.icon.size, glyphInk, Modifier.testTag(LookParts.ICON)) }
        StyledWords(entry.label, look.text.copy(color = ink), Modifier.autoChild(ChildBox(1f, false, false)).testTag(LookParts.LABEL), maxLines = 1)
        if (entry.badge) {
            val dot = BoxSpec(fill = look.badgeFill, radius = Corners.of(look.badgeSize / 2))
            Box(Modifier.exactSize(look.badgeSize, look.badgeSize).testTag(MediaLookParts.BADGE).lookBox(if (firstBadge) "badge" else null, dot))
        }
    }
}
