package com.orchel.catalog.material

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.material.g1.MaterialAvatar
import com.orchel.catalog.material.g1.MaterialBadge
import com.orchel.catalog.material.g1.MaterialBox
import com.orchel.catalog.material.g1.MaterialCard
import com.orchel.catalog.material.g1.MaterialDivider
import com.orchel.catalog.material.g1.MaterialGrid
import com.orchel.catalog.material.g1.MaterialIcon
import com.orchel.catalog.material.g1.MaterialImage
import com.orchel.catalog.material.g1.MaterialList
import com.orchel.catalog.material.g1.MaterialRichText
import com.orchel.catalog.material.g1.MaterialCountdown
import com.orchel.catalog.material.g1.MaterialListItem
import com.orchel.catalog.material.g1.MaterialScaffold
import com.orchel.catalog.material.g1.MaterialSkeleton
import com.orchel.catalog.material.g1.MaterialSpacer
import com.orchel.catalog.material.g1.MaterialText

/**
 * [com.orchel.catalog.Material3Pack]'s layout and content components (group G1), one file each in
 * `material/g1/`: Material 3 1.4.0 where Material has the component (Text, Icon, Card variants,
 * Divider, Badge, ListItem), AndroidX's Material A2UI Row, Column and outlined Card unchanged, the
 * the shared eager stacks ([com.orchel.catalog.orchel.PackRow], [com.orchel.catalog.orchel.PackColumn], [com.orchel.catalog.orchel.PackList], design-foundations: AndroidX's Material row and column take no gap), and Compose foundation where Material has none (Box, Grid, Spacer, Image,
 * Avatar, Skeleton). Their properties and behaviour are shared with every pack (`g1/G1Contracts.kt`).
 */
internal val MaterialG1 = PackGroup.of(
    CatalogGroup.G1,
    implemented = listOf(
        com.orchel.catalog.orchel.PackRow,
        com.orchel.catalog.orchel.PackColumn,
        MaterialBox,
        MaterialGrid,
        MaterialList,
        MaterialCard,
        MaterialDivider,
        MaterialSpacer,
        MaterialText,
        MaterialIcon,
        MaterialImage,
        com.orchel.catalog.g1.ShapeComponent,
        MaterialAvatar,
        MaterialBadge,
        MaterialSkeleton,
        MaterialListItem,
        MaterialScaffold,
        MaterialRichText,
        MaterialCountdown,
    ),
    drawnParts = mapOf(
        // The shared layout: the scrolling body, the bottom on Material's Surface.
        "Scaffold" to setOf("top", "body", "bottom", "floating"),
        // Material's Row and Column: the layout box and the children it places.
        "Row" to setOf("container", "children"),
        "Column" to setOf("container", "children"),
        // Compose's Box: the children stacked by contentAlignment.
        "Box" to setOf("container", "children"),
        // Equal cells in eager rows.
        "Grid" to setOf("container", "children"),
        // PackList: the items at the stack spacing, past 40 only those in view (lazy-list); the empty component alone when a bound list has none (ListContract).
        "List" to setOf("container", "items", "empty", "refresh"),
        // Material's outlined (A2UI), elevated or filled card and its child.
        "Card" to setOf("container", "body"),
        // HorizontalDivider or VerticalDivider.
        "Divider" to setOf("line"),
        // Compose's Spacer, or a weighted one for fill.
        "Spacer" to setOf("space"),
        // Material's Text: the string in the variant's style.
        "Text" to setOf("label", "more"),
        // Material's Icon with the catalog's vector.
        "Icon" to setOf("glyph"),
        // The loaded picture over its placeholder.
        "Image" to setOf("image", "placeholder", "scrim"),
        // The shared path drawing (census-batch-3), the same under every drawer set.
        "Shape" to setOf("drawing"),
        // The round frame, the picture, the initials.
        "Avatar" to setOf("container", "image", "initials", "ring", "status"),
        // Material's Badge, on the anchor through BadgedBox.
        "Badge" to setOf("anchor", "badge"),
        // Shimmering shapes.
        "Skeleton" to setOf("placeholder"),
        // Material's ListItem with every slot.
        "ListItem" to setOf("container", "leading", "overline", "headline", "supporting", "trailing", "swipeActions"),
        // The shared RichTextLayout (catalog-range): blocks, spans and links, clamped across blocks.
        "RichText" to setOf("label", "heading", "list", "quote", "rule", "code", "link", "more"),
        // The reading of core's Countdown at the catalog's clock.
        "Countdown" to setOf("label"),
    ),
)
