package com.orchel.catalog.g1

import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import com.orchel.catalog.RendererDefaults

/**
 * The generated [RendererDefaults] (renderer-parity, the platform's `renderer-contract`) as the typed
 * values the drawers take when a document omits a property. Every drawer reads its default here,
 * never from AndroidX's `.Default` enums or a literal of its own, so the preview, iOS and Android
 * draw an omitted property alike. A value the contract names that the catalog lacks fails on first
 * read, and `RendererDefaultsTest` reads every one.
 */
object Defaults {
    val rowJustify: A2uiBasicCatalogV1.Row.Justify = A2uiBasicCatalogV1.Row.Justify.entries.single { it.value == RendererDefaults.Row.justify }
    val rowAlign: A2uiBasicCatalogV1.Row.Align = A2uiBasicCatalogV1.Row.Align.entries.single { it.value == RendererDefaults.Row.align }
    val rowSpacing: StackStep? = step(RendererDefaults.Row.spacing)
    val rowPadding: StackPadding? = padding(RendererDefaults.Row.padding)

    val columnJustify: A2uiBasicCatalogV1.Column.Justify = A2uiBasicCatalogV1.Column.Justify.entries.single { it.value == RendererDefaults.Column.justify }
    val columnAlign: A2uiBasicCatalogV1.Column.Align = A2uiBasicCatalogV1.Column.Align.entries.single { it.value == RendererDefaults.Column.align }
    val columnSpacing: StackStep? = step(RendererDefaults.Column.spacing)
    val columnPadding: StackPadding? = padding(RendererDefaults.Column.padding)

    val boxContentAlignment: BoxAlignment = wire(RendererDefaults.Box.contentAlignment)
    val boxPadding: StackPadding? = padding(RendererDefaults.Box.padding)
    val boxShape: BoxShape? = RendererDefaults.Box.shape?.let { wire<BoxShape>(it) }

    val cardVariant: CardVariant = wire(RendererDefaults.Card.variant)
    val cardPadding: CardPadding = wire(RendererDefaults.Card.padding)

    /** catalog-reach: Box's and Card's `fill`, `bleed` and `corners`. */
    val boxFill: SurfaceFill = wire(RendererDefaults.Box.fill)
    val boxBleed: SurfaceBleed = wire(RendererDefaults.Box.bleed)
    val boxCorners: SurfaceCorners = wire(RendererDefaults.Box.corners)
    val cardFill: SurfaceFill = wire(RendererDefaults.Card.fill)
    val cardBleed: SurfaceBleed = wire(RendererDefaults.Card.bleed)
    val cardCorners: SurfaceCorners = wire(RendererDefaults.Card.corners)

    /** catalog-reach: `Chart.height` and `axis` (`labels` draws them), `Meter.size`, `Carousel.controls` and `Chip.dropdown`. */
    val chartHeight: String = RendererDefaults.Chart.height
    val chartAxisLabels: Boolean = when (RendererDefaults.Chart.axis) {
        "labels" -> true
        "none" -> false
        else -> error("renderer contract: unknown Chart.axis ${RendererDefaults.Chart.axis}")
    }
    val meterSize: String = RendererDefaults.Meter.size
    val carouselControls: Boolean = RendererDefaults.Carousel.controls
    val chipDropdown: Boolean = RendererDefaults.Chip.dropdown

    val listDirection: A2uiBasicCatalogV1.List.Direction = A2uiBasicCatalogV1.List.Direction.entries.single { it.value == RendererDefaults.List.direction }
    val listAlign: A2uiBasicCatalogV1.List.Align = A2uiBasicCatalogV1.List.Align.entries.single { it.value == RendererDefaults.List.align }
    val listSpacing: StackStep? = step(RendererDefaults.List.spacing)
    val listVariant: ListVariant = wire(RendererDefaults.List.variant)

    val gridColumns: Int = RendererDefaults.Grid.columns
    val gridSpacing: StackStep = checkNotNull(step(RendererDefaults.Grid.spacing))

    val spacerSize: SpacerSize = wire(RendererDefaults.Spacer.size)

    val textVariant: A2uiBasicCatalogV1.Text.Variant = A2uiBasicCatalogV1.Text.Variant.entries.single { it.value == RendererDefaults.Text.variant }

    val imageVariant: A2uiBasicCatalogV1.Image.Variant = A2uiBasicCatalogV1.Image.Variant.entries.single { it.value == RendererDefaults.Image.variant }
    val imageFit: A2uiBasicCatalogV1.Image.Fit = A2uiBasicCatalogV1.Image.Fit.entries.single { it.value == RendererDefaults.Image.fit }

    val iconSize: G1Size = wire(RendererDefaults.Icon.size)

    /** `stretch` fills only a flexible child; a child with its own size keeps it ([stretched]). */
    val columnStretchFlexibleOnly: Boolean = RendererDefaults.Behaviours.columnStretch == FLEXIBLE_ONLY
    val rowStretchFlexibleOnly: Boolean = RendererDefaults.Behaviours.rowStretch == FLEXIBLE_ONLY
    val listStretchFlexibleOnly: Boolean = RendererDefaults.Behaviours.listStretch == FLEXIBLE_ONLY

    /** The Accordion's panels open at first: none (`none`), or every one (`all`). */
    val accordionOpensAll: Boolean = when (RendererDefaults.Behaviours.accordionInitiallyExpanded) {
        "none" -> false
        "all" -> true
        else -> error("renderer contract: unknown accordionInitiallyExpanded ${RendererDefaults.Behaviours.accordionInitiallyExpanded}")
    }

    private const val FLEXIBLE_ONLY = "flexibleOnly"

    private fun step(wire: String?): StackStep? = wire?.let { checkNotNull(StackStep.of(it)) { "renderer contract: no stack step $it" } }

    private fun padding(wire: String?): StackPadding? = wire?.let { wire<StackPadding>(it) }

    private inline fun <reified E> wire(value: String): E where E : Enum<E>, E : Wire =
        enumValues<E>().singleOrNull { it.wire == value } ?: error("renderer contract: ${E::class.simpleName} has no $value")
}
