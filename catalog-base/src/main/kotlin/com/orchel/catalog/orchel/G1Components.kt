package com.orchel.catalog.orchel

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.orchel.g1.OrchelAvatar
import com.orchel.catalog.orchel.g1.OrchelBadge
import com.orchel.catalog.orchel.g1.OrchelBox
import com.orchel.catalog.orchel.g1.OrchelDivider
import com.orchel.catalog.orchel.g1.OrchelGrid
import com.orchel.catalog.orchel.g1.OrchelIcon
import com.orchel.catalog.orchel.g1.OrchelImage
import com.orchel.catalog.orchel.g1.OrchelListItem
import com.orchel.catalog.orchel.g1.OrchelScaffold
import com.orchel.catalog.orchel.g1.OrchelRichText
import com.orchel.catalog.orchel.g1.OrchelCountdown
import com.orchel.catalog.orchel.g1.OrchelSkeleton
import com.orchel.catalog.orchel.g1.OrchelSpacer

/**
 * [OrchelPack]'s layout and content components (group G1), on Compose foundation and copied Compose
 * Unstyled primitives (`UnstyledIcon`, `UnstyledAvatar`, the separators, `UnstyledButton`), with no
 * Material: Row, Column, List, Card and Text in this package, the others one file each in
 * `orchel/g1/`. Their properties and behaviour are shared with every pack (`g1/G1Contracts.kt`).
 */
internal val OrchelG1 = PackGroup.of(
    CatalogGroup.G1,
    implemented = listOf(
        PackRow, PackColumn, OrchelBox, OrchelGrid, PackList, PackCard, OrchelDivider, OrchelSpacer,
        PackText, OrchelIcon, OrchelImage, com.orchel.catalog.g1.ShapeComponent, OrchelAvatar, OrchelBadge, OrchelSkeleton, OrchelListItem, OrchelScaffold,
        OrchelRichText, OrchelCountdown,
    ),
    drawnParts = mapOf(
        // Foundation Row and Column, children placed by justify, align and weight.
        "Row" to setOf("container", "children"),
        "Column" to setOf("container", "children"),
        // Foundation Box, children stacked by contentAlignment.
        "Box" to setOf("container", "children"),
        // Equal cells in eager rows.
        "Grid" to setOf("container", "children"),
        // A column (or scrolling row) of the items, past 40 only those in view (lazy-list); the empty component alone when a bound list has none (ListContract).
        "List" to setOf("container", "items", "empty", "refresh"),
        // A rounded Box, outlined, filled or elevated, and its child.
        "Card" to setOf("container", "body"),
        // Unstyled's separators.
        "Divider" to setOf("line"),
        // Foundation Spacer, or a weighted one for fill.
        "Spacer" to setOf("space"),
        // BasicText in the variant's style.
        "Text" to setOf("label", "more"),
        // UnstyledIcon with the catalog's vector.
        "Icon" to setOf("glyph"),
        // The loaded picture over its placeholder.
        "Image" to setOf("image", "placeholder", "scrim"),
        // The shared path drawing (census-batch-3), the same under every drawer set.
        "Shape" to setOf("drawing"),
        // UnstyledAvatar: the round frame, the picture, the initials underlay.
        "Avatar" to setOf("container", "image", "initials", "ring", "status"),
        // A toned pill or dot on the anchor.
        "Badge" to setOf("anchor", "badge"),
        // Shimmering shapes.
        "Skeleton" to setOf("placeholder"),
        // An UnstyledButton row with every slot.
        "ListItem" to setOf("container", "leading", "overline", "headline", "supporting", "trailing", "swipeActions"),
        // The shared layout: the scrolling body, the bottom in the recipe's fill.
        "Scaffold" to setOf("top", "body", "bottom", "floating"),
        // The shared RichTextLayout (catalog-range): blocks, spans and links, clamped across blocks.
        "RichText" to setOf("label", "heading", "list", "quote", "rule", "code", "link", "more"),
        // The reading of core's Countdown at the catalog's clock.
        "Countdown" to setOf("label"),
    ),
)
