package com.orchel.catalog

import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import com.orchel.catalog.orchel.OrchelPack
import com.orchel.core.pack.PackValidator
import com.orchel.core.pack.PackVerdict
import com.orchel.core.pack.ResolvedPack

/**
 * A style pack (style-packs, decision 1): data over a compiled drawer set. Its tokens and recipes
 * come from a [resolved] pack, in the signed bundle or compiled in as a fallback; its [groups] are
 * the drawers `resolved.drawers` names, so a brand pack on `orchel` runs with no new code. Every
 * drawer set registers exactly the catalog's components and draws every required part of every
 * component's contract (`PackParityTest`). [catalogPackOf] builds one from a bundle's pack;
 * [Material3Pack] and [OrchelPack] are the compiled defaults, and [Material3Pack] the Android default.
 *
 * This file is the one bridge to Material for every pack: [Theme] also sets Material's theme,
 * coloured by the pack, so anything of Material's in the shell's chrome follows the pack. A pack's
 * own files need not import Material.
 */
abstract class CatalogPack {
    /** The pack as data: its tokens, recipes and drawer set's name. */
    abstract val resolved: ResolvedPack

    /** The pack's identity, such as `com.orchel/material3@1`: the theme a session negotiates (decision 6), and in a bundle from before project-style its `requires.theme`. */
    open val id: String get() = resolved.id

    /** The name of the compiled drawer set this pack runs on: `material` or `orchel`. */
    val drawers: String get() = resolved.drawers

    private val material: Boolean get() = resolved.drawers == MATERIAL_DRAWERS

    /**
     * What a pack's text styles are laid over: Material's line-height style for its drawers, as
     * `Typography()` has it; for the `orchel` drawers each line centred in its line height and never
     * trimmed (orchel-drawer-fidelity), so a text box is its lines times the step's line height, as
     * in the Studio's preview.
     */
    private val textBase: TextStyle by lazy { if (material) Typography().bodyLarge else ORCHEL_TEXT_BASE }

    /**
     * What the pack's text styles are built into: its tokens, its recipes and Material's typography,
     * built again when [NaturalLineHeights] learns a font's height ([Theme] primes the pack's fonts),
     * so a project's, a host's or a device family holds its line height as a carried one does.
     */
    private class Texts(val generation: Int, val tokens: OrchelTokens, val light: RecipeBook, val dark: RecipeBook) {
        val typography: Typography by lazy { tokens.wire.toMaterial() }
    }

    @Volatile private var texts: Texts? = null

    private fun texts(): Texts {
        val generation = NaturalLineHeights.generation
        texts?.takeIf { it.generation == generation }?.let { return it }
        val tokens = tokensOf(resolved, textBase)
        return Texts(generation, tokens, RecipeBook(resolved, tokens.opacity, dark = false, textBase), RecipeBook(resolved, tokens.opacity, dark = true, textBase))
            .also { texts = it }
    }

    open val tokens: OrchelTokens get() = texts().tokens

    private val lightRecipes get() = texts().light
    private val darkRecipes get() = texts().dark

    /** The font lists the pack's type scale names, which [Theme] primes. */
    private val fontLists: Set<List<String>> by lazy {
        resolved.sys.type.values.flatMap { step -> listOfNotNull(step.regular, step.emphasized, step.bold) }.map { it.fontFamily }.toSet()
    }

    /** The pack's recipes in an appearance; [Theme] provides them as [LocalRecipes]. */
    fun recipes(dark: Boolean): RecipeBook = if (dark) darkRecipes else lightRecipes

    /**
     * The pack's implementations in the catalog's four build groups, G1 to G4, one file per group
     * in the pack's package. A component not built yet is a placeholder that draws nothing.
     */
    abstract val groups: List<PackGroup>

    /** What [baseCatalog] registers: every group's implementations, placeholders included. */
    open val components: List<A2uiComponent>
        get() = groups.flatMap { it.components }

    private val byName: Map<String, A2uiComponent> by lazy { components.associateBy { it.name } }

    /** The implementation of the catalog's component [name], which [activeCatalog] draws through. */
    internal fun component(name: String): A2uiComponent = byName.getValue(name)

    /**
     * How this pack frames an app's own [component] (native-components): as it is, by default, since an
     * own component has one drawer that reads the pack through its recipes. A preview pack may wrap it,
     * as it wraps its own components (the render worker names each drawn component in its map).
     */
    open fun own(component: A2uiComponent): A2uiComponent = component

    private val owned = java.util.concurrent.ConcurrentHashMap<String, A2uiComponent>()

    /** [own] of [component], made once per pack. */
    internal fun ownComponent(component: A2uiComponent): A2uiComponent = owned.getOrPut(component.name) { own(component) }

    /**
     * The contract parts each component's implementation draws, by component name (the anatomy's
     * part names in `catalog.json`'s `metadata.extensions.orchel_contract`). The parity test requires every required
     * part of every contract here, except for placeholders outside the group it holds strictly.
     */
    open val drawnParts: Map<String, Set<String>>
        get() = groups.fold(emptyMap()) { all, group -> all + group.drawnParts }

    /** The components still placeholders, by name. */
    open val placeholders: Set<String>
        get() = groups.flatMap { it.placeholders }.toSet()

    private val lightScheme: ColorScheme by lazy { tokens.light.toMaterial(dark = false) }
    private val darkScheme: ColorScheme by lazy { tokens.dark.toMaterial(dark = true) }
    private val typography: Typography get() = texts().typography

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private val motionScheme: MotionScheme by lazy { PackMotionScheme(tokens.motion) }
    /** Material's five shapes from the pack's shape roles (brief 4.4): selection, chip, container, the 16 step, overlay. */
    private val shapes: Shapes by lazy {
        val shape = tokens.shape
        Shapes().copy(
            extraSmall = RoundedCornerShape(shape.selection),
            small = RoundedCornerShape(shape.chip),
            medium = RoundedCornerShape(shape.container),
            large = RoundedCornerShape(tokens.radius.radius200),
            extraLarge = RoundedCornerShape(shape.overlay),
        )
    }

    /**
     * Provides the pack to its components: the pack itself, its tokens, its recipes and the colours
     * for [darkTheme], which a nested theme keeps. Under them Material's theme with the same colours
     * and type for anything of Material's; the `material` drawers also set their shapes and motion.
     *
     * A change of pack restyles what is under this and restarts nothing, because there is one call
     * site for every pack; a bundle's pack can arrive while the app is in use. Being the Expressive
     * theme for every pack costs nothing: with every value given, the flag it sets is read by nothing
     * but itself in Material 3 1.5.0-beta02 (checked 5 November 2026).
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun Theme(darkTheme: Boolean = LocalOrchelDark.current ?: isSystemInDarkTheme(), content: @Composable () -> Unit) {
        // The pack's fonts that only a context finds (a project's, a host's, a device's), measured once,
        // before its text styles are read (pack-parity).
        val context = LocalContext.current
        remember(this, context) { NaturalLineHeights.prime(context, fontLists) }
        CompositionLocalProvider(
            LocalCatalogPack provides this,
            LocalOrchelDark provides darkTheme,
            LocalOrchelTokens provides tokens,
            LocalOrchelColors provides tokens.colors(darkTheme),
            LocalRecipes provides recipes(darkTheme),
        ) {
            MaterialExpressiveTheme(
                colorScheme = materialColors(darkTheme),
                motionScheme = if (material) motionScheme else MaterialTheme.motionScheme,
                shapes = if (material) shapes else MaterialTheme.shapes,
                typography = typography,
                content = content,
            )
        }
    }

    /** The defaults a surface's components draw with: the content colour on the background, for Material's components and the pack's own. */
    @Composable
    fun SurfaceDefaults(content: @Composable () -> Unit) {
        val onPage = LocalOrchelColors.current.text.strong
        CompositionLocalProvider(LocalContentColor provides onPage, LocalOrchelContentColor provides onPage, content = content)
    }

    /** The Material colour scheme [Theme] sets: Material's roles from the pack's (brief 4.6, "Was"), the rest derived from them. */
    fun materialColors(dark: Boolean): ColorScheme = if (dark) darkScheme else lightScheme

    /** The short name in the id, such as `material3`; names test parameters and evidence. */
    override fun toString(): String = id.substringAfter('/').substringBefore('@')

    internal companion object {
        const val MATERIAL_DRAWERS = "material"
        const val ORCHEL_DRAWERS = "orchel"

        /** The `orchel` drawers' text base: a line centred in its line height, the leading above the first and below the last kept. */
        val ORCHEL_TEXT_BASE = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

        /**
         * A pack the SDK compiles in (`scripts/sync-contracts.sh` copies them from the goldens), with the
         * default recipe of each component the app adds to the catalog; `CompiledPacksTest` holds them valid.
         */
        fun compiled(name: String): ResolvedPack {
            val text = checkNotNull(CatalogPack::class.java.getResourceAsStream("/orchel/packs/$name.resolved.json")) { "no compiled pack $name; run scripts/sync-contracts.sh" }
                .use { it.readBytes().decodeToString() }
            return when (val verdict = PackValidator.parseCompiled(text)) {
                is PackVerdict.Accepted -> verdict.pack
                is PackVerdict.Refused -> error("compiled pack $name is refused: ${verdict.refusal}")
            }
        }
    }
}

/**
 * The pack [resolved] draws, on its compiled drawer set; the compiled default itself when it is one,
 * so a bundle carrying a base pack unchanged is not a change of theme. Core has already refused a
 * drawer set this binary lacks.
 */
fun catalogPackOf(resolved: ResolvedPack): CatalogPack = when {
    resolved == Material3Pack.resolved -> Material3Pack
    resolved == OrchelPack.resolved -> OrchelPack
    resolved.drawers == CatalogPack.MATERIAL_DRAWERS -> DataPack(resolved, Material3Pack.groups)
    resolved.drawers == CatalogPack.ORCHEL_DRAWERS -> DataPack(resolved, OrchelPack.groups)
    else -> error("no drawer set ${resolved.drawers}")
}

/** A pack from a bundle: its data, and the drawers a compiled pack already registered. */
private class DataPack(override val resolved: ResolvedPack, override val groups: List<PackGroup>) : CatalogPack()

/**
 * The base preset `com.orchel/base@1`: the theme a bundle with no pack requires, and what a device
 * with no active pack advertises (design D7). It holds no colours; a pack does.
 */
object BasePreset {
    const val ID = "com.orchel/base@1"
}

/**
 * Material's motion scheme from the pack's presets (brief 4.9; `material3` fills them from Material's
 * own scheme): spatial travel from `sheetEnter` (default), `toggle` (fast) and `dialogEnter` (slow);
 * effects from `toastEnter`, which is Material's default effects spring. The presets carry no fast or
 * slow effects spring of their own, so those are `toastEnter` too.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class PackMotionScheme(private val motion: OrchelMotion) : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = motion.sheetEnter.spec()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = motion.toggle.spec()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = motion.dialogEnter.spec()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = motion.toastEnter.spec()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = motion.toastEnter.spec()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = motion.toastEnter.spec()
}

/**
 * Material's scheme in the pack's colours, each Material role from the role that replaced it (the
 * brief's "Was" column): `primary` is `brand.fill`, `secondary` `surface.inverse`, `surfaceVariant`
 * `surface.weak`, `outline` `border.control`. `outlineVariant` is `border.divider`: Material draws its
 * dividers, a tab row's rule and an outlined card's edge in it, decorative hairlines that the brief
 * gives `border.divider` (renderer-parity: Material 3's divider is the light `outlineVariant`, not a
 * control's 3:1 edge). Material's others (the tonal surfaces its sheets, menus and pickers read, the
 * fixed roles) are derived from those, so no Material default shows through a brand.
 */
private fun OrchelColors.toMaterial(dark: Boolean): ColorScheme {
    val primary = brand.fill
    val onPrimary = brand.onFill
    val primaryContainer = brand.container
    val onPrimaryContainer = brand.onContainer
    val base = surface.base
    val weak = surface.weak
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
        secondary = surface.inverse, onSecondary = text.onInverse, background = surface.page, onBackground = text.strong,
        surface = base, onSurface = text.strong, surfaceVariant = weak, onSurfaceVariant = text.sub,
        outline = border.control, outlineVariant = border.divider, error = status.error.fill, onError = status.error.onFill,
        secondaryContainer = primaryContainer, onSecondaryContainer = onPrimaryContainer,
        tertiary = surface.inverse, onTertiary = text.onInverse, tertiaryContainer = primaryContainer, onTertiaryContainer = onPrimaryContainer,
        errorContainer = status.error.container, onErrorContainer = status.error.onContainer,
        surfaceTint = primary, surfaceBright = base, surfaceDim = lerp(base, weak, 0.5f),
        surfaceContainerLowest = base, surfaceContainerLow = lerp(base, weak, 0.25f),
        surfaceContainer = lerp(base, weak, 0.5f), surfaceContainerHigh = lerp(base, weak, 0.75f),
        surfaceContainerHighest = weak,
        inverseSurface = surface.inverse, inverseOnSurface = text.onInverse, inversePrimary = primaryContainer,
        primaryFixed = primaryContainer, primaryFixedDim = primaryContainer, onPrimaryFixed = onPrimaryContainer, onPrimaryFixedVariant = onPrimaryContainer,
        secondaryFixed = primaryContainer, secondaryFixedDim = primaryContainer, onSecondaryFixed = onPrimaryContainer, onSecondaryFixedVariant = onPrimaryContainer,
        tertiaryFixed = primaryContainer, tertiaryFixedDim = primaryContainer, onTertiaryFixed = onPrimaryContainer, onTertiaryFixedVariant = onPrimaryContainer,
    )
}

/** Material's type scale with the wire names' steps in the roles the A2UI Material components and the chrome read. */
private fun OrchelWireType.toMaterial(): Typography = Typography().copy(
    headlineLarge = h1,
    headlineMedium = h2,
    headlineSmall = h3,
    titleLarge = h4,
    titleMedium = h5,
    bodyLarge = body,
    bodyMedium = bodySmall,
    labelLarge = label,
    labelMedium = caption,
    labelSmall = labelSmall,
)
