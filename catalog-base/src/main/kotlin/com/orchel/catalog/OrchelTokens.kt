package com.orchel.catalog

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp

/**
 * A style pack's system tier as Compose values (style-packs, decision 1): the classes' shape is
 * generated from `resolved-pack.schema.json` into `OrchelTokenClasses.kt`, and the values are read
 * from the resolved pack at activation by `PackTokens.kt`, not compiled in. Nothing on the wire can
 * change them. No Material type appears here, so a pack drawn without Material reads them as they
 * are. A drawer reads a [recipe], which names these; only what no recipe holds reads them directly.
 */
@Immutable
class OrchelTokens(
    val light: OrchelColors,
    val dark: OrchelColors,
    val type: OrchelTypeScale,
    /** The space scale (design-foundations), `space100` = 8 dp. Recipes and blocks name roles; this is for what no role names. */
    val space: OrchelSpace,
    val radius: OrchelRadii,
    /** Shape roles: `control`, `chip`, `selection`, `tile`, `inner`, `container`, `menu`, `overlay`, `overlayLarge`. */
    val shape: OrchelShapes,
    /** Size roles: control heights, the touch target, icons, avatars, strokes, indicators. */
    val size: OrchelSizes,
    /** Material's state-layer strengths; a recipe that names a state's colour draws no layer. */
    val opacity: OrchelOpacity,
    /** The elevation roles: a level each (`tonal`, `none`) or shadow layers (`shadow`), drawn by [com.orchel.catalog.orchel.packShadow] through the one shadow drawer. */
    val elevation: OrchelElevation,
    /** The motion presets by purpose (brief 4.9); `.spec()` turns one into an animation. */
    val motion: OrchelMotion,
    /**
     * `sys.layout` (design-foundations, window-size): the gutter a surface owns, the stack steps,
     * container insets, the list row's anatomy, the most a single-column body takes at medium and
     * expanded width, the narrowest cell `Grid.columns: "auto"` allows, and the pane widths.
     */
    val layout: OrchelLayout,
    /** The component tokens holding a dimension of their own (`tooltip.maxWidth`). */
    val comp: OrchelComponentDimensions = OrchelComponentDimensions(emptyMap()),
    /** The wire's text names on [type]'s steps, as the pack's Text recipe points them. */
    val wire: OrchelWireType,
) {
    /**
     * The smallest target a pack draws for a control, on its shorter side: `sys.size.target`. The
     * contract's floor (`floors.interactiveSize.android`, 48 dp) is the least a pack may set.
     */
    val interactiveSize: Dp get() = size.target

    fun colors(dark: Boolean): OrchelColors = if (dark) this.dark else light

    /** The component token [name] (without `comp.`), or [fallback] in a pack that lacks it. */
    fun comp(name: String, fallback: Dp): Dp = comp.values[name] ?: fallback
}

/** The current pack, provided by [CatalogPack.Theme]; a surface's components are drawn by its drawer set. */
val LocalCatalogPack = staticCompositionLocalOf<CatalogPack> { Material3Pack }

/** The appearance [CatalogPack.Theme] set, so a nested theme keeps it; null outside any. */
val LocalOrchelDark = staticCompositionLocalOf<Boolean?> { null }

/** The current pack's tokens, provided by [CatalogPack.Theme]. */
val LocalOrchelTokens = staticCompositionLocalOf { Material3Pack.tokens }

/** The current pack's colours for the appearance in effect, provided by [CatalogPack.Theme]. */
val LocalOrchelColors = staticCompositionLocalOf { Material3Pack.tokens.light }

/**
 * The colour content takes where it is drawn (the surface's `text.strong`, a filled button's
 * `brand.onFill`), for packs that do not draw with Material; Material's own components read
 * Material's `LocalContentColor`, which [CatalogPack.SurfaceDefaults] sets to the same colour.
 */
val LocalOrchelContentColor = staticCompositionLocalOf { Material3Pack.tokens.light.text.strong }

/**
 * How a `Text` aligns its lines where it is drawn: a Column provides its own `align` (a centred
 * column centres a wrapped paragraph's lines, not only the paragraph's box, which spans the column
 * once it wraps); a Row resets it to the start. Read by both packs' `Text`.
 */
val LocalOrchelTextAlign = staticCompositionLocalOf { TextAlign.Start }

/**
 * The eleven names a `Text` carries on the wire, as the pack draws them (design-foundations; brief
 * 4.5): a name the pack's Text recipe holds is that recipe's step and weight (`h3` is `xl.emphasized`
 * in `orchel`, `xl.regular` in `material3`); the others are the brief's (`label` is `sm.emphasized`).
 * For what no recipe names: Material's type scale, the shell's own lines.
 */
@Immutable
class OrchelWireType(
    val h1: TextStyle,
    val h2: TextStyle,
    val h3: TextStyle,
    val h4: TextStyle,
    val h5: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val caption: TextStyle,
    val labelLarge: TextStyle,
    val label: TextStyle,
    val labelSmall: TextStyle,
)
