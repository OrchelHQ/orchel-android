package com.orchel.core.pack

import com.orchel.core.profile.BaseCatalogRules
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.compiledFloors
import com.orchel.core.profile.compiledInteractiveFloor
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Why a device refuses a pack. The names follow `orchel_contracts.packs`, the one judge of a pack on
 * the server; a device repeats what it can check without the source. In a bundle every one of them
 * is `BUNDLE_RULES`. Contrast is the resolver's alone: a device trusts the signature for it.
 */
enum class PackFinding {
    /** Not the resolved document's shape: too large, the wrong format, a malformed id or value. */
    PACK_SCHEMA,
    /** A missing or extra component, part, state, variant or system token. */
    PACK_NOT_WHOLE,
    /** A recipe value naming nothing it can name. */
    PACK_TOKEN_UNKNOWN,
    /** A recipe property naming a token outside its family (a padding at a size, a radius at a space). */
    PACK_FAMILY,
    /** A system or component dimension named after its value (`d44`, `comp.button.44`), not its purpose. */
    PACK_NAMED_BY_VALUE,
    /** A touch target under `sys.size.target` or the contract's floor. */
    PACK_FLOOR,
    /** A drawer set this binary does not compile. */
    PACK_DRAWERS,
}

/** A refusal: the [finding], and a [detail] naming the token or part, which holds no value of a person's. */
data class PackRefusal(val finding: PackFinding, val detail: String)

sealed interface PackVerdict {
    data class Accepted(val pack: ResolvedPack) : PackVerdict
    data class Refused(val refusal: PackRefusal) : PackVerdict
}

/**
 * Parses and validates a resolved pack (style-packs). A pack inside a bundle is bound by the bundle's
 * own budget, and [parse] by [MAX_BYTES], so nothing over a limit is ever walked. Pure; no Compose or
 * Android type, since this module becomes Kotlin Multiplatform.
 */
object PackValidator {
    /** A whole pack is about 75 KiB; twice that and more is not a pack. */
    const val MAX_BYTES = 262_144

    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }
    private val idPattern = Regex("^[a-z][a-z0-9.-]*/[a-z][a-z0-9-]*@[0-9]+$")
    private val hexPattern = Regex("^#[0-9A-F]{8}$")

    /** The status families (design-foundations; brief 4.6), each a [statusRoles] set; `error` also has `pressed` and `text`. */
    val statusFamilies: List<String> = listOf("neutral", "info", "error", "warning", "away", "success", "feature", "verified", "highlighted", "stable")
    private val statusRoles = listOf("fill", "onFill", "container", "containerStrong", "onContainer")

    /**
     * The system tier's fixed shape, from `resolved-pack.schema.json`; `ResolvedPackTest` holds it to
     * the synced schema. Colour roles are dotted paths in their groups (`surface.raised`,
     * `status.error.onFill`): the brief's closed set of 89.
     */
    val colorRoles: Set<String> = buildSet {
        listOf("page", "base", "weak", "strong", "raised", "groupedCanvas", "groupedCell", "inverse", "inversePressed", "scrim", "media").forEach { add("surface.$it") }
        listOf("strong", "sub", "muted", "disabled", "onInverse", "onMedia").forEach { add("text.$it") }
        listOf("divider", "soft", "control", "strong").forEach { add("border.$it") }
        listOf("fill", "onFill", "pressed", "text", "container", "containerStrong", "onContainer", "tint", "tintPressed").forEach { add("brand.$it") }
        for (family in statusFamilies) statusRoles.forEach { add("status.$family.$it") }
        add("status.error.pressed")
        add("status.error.text")
        listOf("series1", "series2", "series3", "series4", "muted", "soft").forEach { add("chart.$it") }
        add("rating")
    }

    /**
     * Colour roles a pack may hold beyond [colorRoles] (catalog-reach, seam note 9): a control's
     * see-through fill on the brand fill and on the inverse surface. Only `orchel` holds them.
     * reach-fit: the avatar palette's roles, `avatar.1` to `avatar.12`, each a fill and its content;
     * a pack names only as many as its palette uses.
     */
    val optionalColorRoles: Set<String> = buildSet {
        add("brand.control")
        add("surface.inverseControl")
        for (n in 1..12) listOf("fill", "content").forEach { add("avatar.$n.$it") }
    }

    /** The type scale's eleven steps (catalog-range added `2xs`), each of [typeWeights], and any of [optionalTypeWeights]. */
    val typeSteps: Set<String> = setOf("2xs", "xs", "sm", "base", "lg", "xl", "2xl", "3xl", "4xl", "5xl", "6xl")
    val typeWeights: Set<String> = setOf("regular", "emphasized")

    /**
     * The weights a step may hold beyond [typeWeights] (type-step-styles): `bold`, above `emphasized`.
     * A recipe names `sys.type.<step>.bold` only where the step holds it ([PackFinding.PACK_TOKEN_UNKNOWN]).
     */
    val optionalTypeWeights: Set<String> = setOf("bold")
    val spaceSteps: Set<String> = setOf(
        "0", "012", "025", "050", "075", "100", "125", "150", "200", "250", "300", "350",
        "400", "450", "500", "550", "600", "700", "800", "1000", "1200", "1500", "1600", "2000",
    )
    val radiusSteps: Set<String> = setOf("0", "025", "050", "100", "150", "200", "300", "400", "500", "600", "full")
    val shapeRoles: Set<String> = setOf("control", "chip", "selection", "tile", "inner", "container", "menu", "overlay", "overlayLarge")

    /** `sys.size`'s roles as dotted paths (design-foundations): no size is named after its value. */
    val sizeRoles: Set<String> = setOf(
        "control.small", "control.medium", "control.large", "target", "icon.small", "icon.medium", "icon.large", "icon.xlarge",
        "avatar.small", "avatar.medium", "avatar.large", "avatar.xlarge", "stroke.hairline", "stroke.strong", "stroke.focus",
        "indicator.dot", "indicator.badge", "indicator.pill",
    )

    /** `sys.layout`'s roles as dotted paths (design-foundations, window-size, canonical-layouts). */
    val layoutRoles: Set<String> = setOf(
        "gutter", "gutterWide", "stack.xsmall", "stack.small", "stack.medium", "stack.large", "stack.xlarge",
        "inset.container", "inset.media", "inset.overlay", "inset.menu", "row.minHeight", "row.paddingY", "row.gap",
        "bar.top", "bar.bottom", "floatClearance", "contentWidth", "minItemWidth", "listPane", "supportingPane",
    )
    val opacitySteps: Set<String> = setOf("disabled", "pressed", "focused", "dragged", "selection", "area")
    val elevationRoles: Set<String> = setOf("level0", "level1", "level2", "level3", "level4", "level5", "level6", "edge")
    val motionPresets: Set<String> = setOf("sheetEnter", "sheetExit", "dialogEnter", "toastEnter", "toggle", "pagePush", "skeletonPulse")

    private val colorProperties = setOf("background", "content", "border", "focusRing", "overlay")
    private val dimensionProperties = setOf("radius", "borderWidth", "focusRingWidth", "width", "height", "minWidth", "minHeight", "paddingX", "paddingY", "paddingTop", "paddingBottom", "gap", "iconSize")

    /**
     * Each recipe property's family (design-foundations, `FAMILIES` in `orchel_contracts.packs`): the
     * token prefixes after `sys.` it may name. A component token holding a dimension of its own serves
     * any dimension property.
     */
    val families: Map<String, List<List<String>>> =
        colorProperties.associateWith { listOf(listOf("color")) } + mapOf(
            "radius" to listOf(listOf("shape"), listOf("radius")),
            "paddingX" to listOf(listOf("space"), listOf("layout")),
            "paddingY" to listOf(listOf("space"), listOf("layout")),
            "paddingTop" to listOf(listOf("space"), listOf("layout")),
            "paddingBottom" to listOf(listOf("space"), listOf("layout")),
            "gap" to listOf(listOf("space"), listOf("layout")),
            "borderWidth" to listOf(listOf("size", "stroke")),
            "focusRingWidth" to listOf(listOf("size", "stroke")),
            "iconSize" to listOf(listOf("size", "icon"), listOf("size", "avatar"), listOf("size", "indicator")),
            "width" to listOf(listOf("size"), listOf("layout")),
            "height" to listOf(listOf("size"), listOf("layout")),
            "minWidth" to listOf(listOf("size"), listOf("layout")),
            "minHeight" to listOf(listOf("size"), listOf("layout")),
            "type" to listOf(listOf("type")),
            "opacity" to listOf(listOf("opacity")),
            "elevation" to listOf(listOf("elevation")),
            "motion" to listOf(listOf("motion")),
        )

    private val compName = Regex("^[a-z][a-zA-Z0-9]*(\\.[a-zA-Z0-9-]+)+$")
    private val byValue = Regex("^d?[0-9]+(?:[-_][0-9]+)?$")

    fun parse(text: String, drawerSets: Set<String> = BaseProfile.drawerSets): PackVerdict = parse(text, drawerSets) { it }

    /** A pack compiled into the binary: [parse], with the default recipe of each component the binary adds to the catalog. */
    fun parseCompiled(text: String): PackVerdict = parse(text, BaseProfile.drawerSets, BaseProfile::withDefaultRecipes)

    private fun parse(text: String, drawerSets: Set<String>, complete: (ResolvedPack) -> ResolvedPack): PackVerdict {
        if (text.length > MAX_BYTES) return PackVerdict.Refused(PackRefusal(PackFinding.PACK_SCHEMA, "over $MAX_BYTES bytes"))
        val pack = try {
            complete(json.decodeFromString<ResolvedPack>(text))
        } catch (_: SerializationException) {
            return PackVerdict.Refused(PackRefusal(PackFinding.PACK_SCHEMA, "not a resolved pack"))
        } catch (_: IllegalArgumentException) {
            return PackVerdict.Refused(PackRefusal(PackFinding.PACK_SCHEMA, "not a resolved pack"))
        }
        return validate(pack, drawerSets)?.let { PackVerdict.Refused(it) } ?: PackVerdict.Accepted(pack)
    }

    /** The first rule [pack] breaks; null when it holds. */
    fun validate(pack: ResolvedPack, drawerSets: Set<String> = BaseProfile.drawerSets): PackRefusal? =
        checkIdentity(pack)
            ?: checkDrawers(pack, drawerSets)
            ?: checkSystem(pack.sys, pack.elevationModel)
            ?: checkComponentTokens(pack)
            ?: SurfaceTones.problem(pack)
            ?: AvatarTones.problem(pack)
            ?: checkFloor(pack)
            ?: checkRecipes(pack)

    private fun refuse(finding: PackFinding, detail: String) = PackRefusal(finding, detail)

    private fun checkIdentity(pack: ResolvedPack): PackRefusal? = when {
        pack.pack != ResolvedPack.FORMAT -> refuse(PackFinding.PACK_SCHEMA, "format ${pack.pack}")
        !idPattern.matches(pack.id) -> refuse(PackFinding.PACK_SCHEMA, "id ${pack.id}")
        pack.name.isEmpty() || pack.name.length > 64 -> refuse(PackFinding.PACK_SCHEMA, "name")
        pack.elevationModel !in setOf("tonal", "shadow", "none") -> refuse(PackFinding.PACK_SCHEMA, "elevationModel ${pack.elevationModel}")
        pack.icons !in ResolvedPack.ICON_SETS -> refuse(PackFinding.PACK_SCHEMA, "icons ${pack.icons}")
        pack.gradientAngle !in 0..359 -> refuse(PackFinding.PACK_SCHEMA, "gradientAngle ${pack.gradientAngle}")
        else -> null
    }

    private fun checkDrawers(pack: ResolvedPack, drawerSets: Set<String>): PackRefusal? =
        if (pack.drawers in drawerSets) null else refuse(PackFinding.PACK_DRAWERS, "drawers ${pack.drawers}")

    private fun exactly(group: String, found: Set<String>, expected: Set<String>): PackRefusal? {
        val missing = expected - found
        val extra = found - expected
        return if (missing.isEmpty() && extra.isEmpty()) null else refuse(PackFinding.PACK_NOT_WHOLE, "$group: missing $missing, extra $extra")
    }

    private fun checkSystem(sys: SystemTokens, model: String): PackRefusal? {
        sys.color.malformed.firstOrNull()?.let { return refuse(PackFinding.PACK_SCHEMA, "sys.color.$it") }
        exactly("sys.color.light", sys.color.lightRoles.keys - optionalColorRoles, colorRoles)?.let { return it }
        exactly("sys.color.dark", sys.color.darkRoles.keys - optionalColorRoles, colorRoles)?.let { return it }
        exactly("sys.type", sys.type.keys, typeSteps)?.let { return it }
        exactly("sys.space", sys.space.keys, spaceSteps)?.let { return it }
        exactly("sys.radius", sys.radius.keys, radiusSteps)?.let { return it }
        sys.malformed.firstOrNull()?.let { return refuse(PackFinding.PACK_SCHEMA, "sys.$it") }
        for ((group, keys) in listOf("size" to sys.sizes.keys, "layout" to sys.layouts.keys, "shape" to sys.shape.keys)) {
            // A role group holds roles: an extra dimension named after its value is that, not merely extra.
            keys.firstOrNull { it.split('.').any(byValue::matches) }?.let {
                return refuse(PackFinding.PACK_NAMED_BY_VALUE, "sys.$group.$it is named after its value; name it for what it is for")
            }
        }
        exactly("sys.shape", sys.shape.keys, shapeRoles)?.let { return it }
        exactly("sys.size", sys.sizes.keys, sizeRoles)?.let { return it }
        exactly("sys.layout", sys.layouts.keys, layoutRoles)?.let { return it }
        exactly("sys.opacity", sys.opacity.keys, opacitySteps)?.let { return it }
        exactly("sys.elevation", sys.elevation.keys, elevationRoles)?.let { return it }
        exactly("sys.motion", sys.motion.keys, motionPresets)?.let { return it }
        for ((appearance, roles) in listOf("light" to sys.color.lightRoles, "dark" to sys.color.darkRoles)) {
            for ((role, value) in roles) if (!hexPattern.matches(value)) return refuse(PackFinding.PACK_SCHEMA, "sys.color.$appearance.$role")
        }
        val dimensions = listOf("space" to sys.space, "radius" to sys.radius, "shape" to sys.shape, "size" to sys.sizes, "layout" to sys.layouts)
        for ((group, steps) in dimensions) {
            for ((step, value) in steps) if (value !in 0.0..10_000.0) return refuse(PackFinding.PACK_SCHEMA, "sys.$group.$step")
        }
        checkElevation(sys, model)?.let { return it }
        checkShadows(sys)?.let { return it }
        for ((step, value) in sys.opacity) if (value !in 0.0..1.0) return refuse(PackFinding.PACK_SCHEMA, "sys.opacity.$step")
        for ((step, styles) in sys.type) {
            if (!wellFormed(styles.regular)) return refuse(PackFinding.PACK_SCHEMA, "sys.type.$step.regular")
            if (!wellFormed(styles.emphasized)) return refuse(PackFinding.PACK_SCHEMA, "sys.type.$step.emphasized")
            styles.bold?.let { if (!wellFormed(it)) return refuse(PackFinding.PACK_SCHEMA, "sys.type.$step.bold") }
        }
        for ((name, preset) in sys.motion) {
            val spring = preset.spring
            val bad = preset.duration !in 0.0..5_000.0 || preset.easing.size != 4 || preset.easing.any { it !in -2.0..2.0 } ||
                (spring != null && (spring.response <= 0.0 || spring.response > 5_000.0 || spring.damping <= 0.0 || spring.damping > 2.0))
            if (bad) return refuse(PackFinding.PACK_SCHEMA, "sys.motion.$name")
        }
        return null
    }

    /**
     * Each elevation role holds what the pack's model draws (design-foundations, as the server's
     * `_check_elevation`): at most four shadow layers under `shadow`, a level in dp under `tonal` and
     * `none`. A pack that draws shadows with a bare number is refused.
     */
    private fun checkElevation(sys: SystemTokens, model: String): PackRefusal? {
        val layered = model == "shadow"
        for (role in sys.elevation.keys) {
            val held = sys.elevations[role] ?: return refuse(PackFinding.PACK_SCHEMA, "sys.elevation.$role")
            if ((held.level == null) != layered) {
                return refuse(PackFinding.PACK_SCHEMA, "sys.elevation.$role: the $model model takes ${if (layered) "a list of shadow layers" else "a level in dp"}")
            }
            held.level?.let { if (it !in 0.0..10_000.0) return refuse(PackFinding.PACK_SCHEMA, "sys.elevation.$role") }
            if (held.layers.size > 4) return refuse(PackFinding.PACK_SCHEMA, "sys.elevation.$role: over 4 layers")
            for (layer in held.layers) {
                val bad = layer.x !in -100.0..100.0 || layer.y !in -100.0..100.0 || layer.blur !in 0.0..200.0 ||
                    layer.spread !in -100.0..100.0 || !hexPattern.matches(layer.color) || layer.isInner
                if (bad) return refuse(PackFinding.PACK_SCHEMA, "sys.elevation.$role")
            }
        }
        return null
    }

    /**
     * The app's own shadows (census-batch-1), held to `resolved-pack.schema.json`'s `AppShadows`: at
     * most four layers each (none for no shadow), offsets and spread within ±100, blur 0 to 200, a colour of any opacity,
     * each layer a drop or an inner shadow; the dark appearance holding the same names as the light.
     * (The design system's tighter limits, blur to 64 and spread to ±32, are the platform's to hold.)
     */
    private fun checkShadows(sys: SystemTokens): PackRefusal? {
        val shadows = sys.shadow ?: return null
        for ((appearance, table) in listOf("light" to shadows.light, "dark" to shadows.dark)) {
            for ((name, layers) in table) {
                val where = "sys.shadow.$name ($appearance)"
                if (!shadowName.matches(name)) return refuse(PackFinding.PACK_SCHEMA, where)
                if (appearance == "dark" && name !in shadows.light) return refuse(PackFinding.PACK_SCHEMA, "$where: no light value")
                if (appearance == "light" && shadows.dark.isNotEmpty() && name !in shadows.dark) return refuse(PackFinding.PACK_SCHEMA, "$where: no dark value")
                if (layers.size > 4) return refuse(PackFinding.PACK_SCHEMA, "$where: over 4 layers")
                for (layer in layers) {
                    val bad = layer.x !in -100.0..100.0 || layer.y !in -100.0..100.0 || layer.blur !in 0.0..200.0 ||
                        layer.spread !in -100.0..100.0 || !hexPattern.matches(layer.color)
                    if (bad) return refuse(PackFinding.PACK_SCHEMA, where)
                }
            }
        }
        return null
    }

    private val shadowName = Regex("^[a-z][a-zA-Z0-9]{0,31}$")

    /** `comp`: at most 128 dimensions, each named for its purpose (`tooltip.maxWidth`), never after its value (`chip.d32`). */
    private fun checkComponentTokens(pack: ResolvedPack): PackRefusal? {
        if (pack.comp.size > 128) return refuse(PackFinding.PACK_SCHEMA, "comp: over 128 tokens")
        for ((name, value) in pack.comp) {
            if (!compName.matches(name)) return refuse(PackFinding.PACK_SCHEMA, "comp.$name")
            if (name.split('.').drop(1).any(byValue::matches)) return refuse(PackFinding.PACK_NAMED_BY_VALUE, "comp.$name is named after its value")
            if (value !in 0.0..10_000.0) return refuse(PackFinding.PACK_SCHEMA, "comp.$name")
        }
        return null
    }

    private fun wellFormed(style: PackTextStyle): Boolean =
        style.fontFamily.size in 1..4 && style.fontFamily.all { it.length in 1..64 } &&
            style.fontSize > 0 && style.fontSize <= 200 && style.lineHeight > 0 && style.lineHeight <= 300 &&
            style.fontWeight in 1..1000 && style.letterSpacing in -10.0..10.0

    /**
     * `sys.size.target` (design-foundations) holds at least the widest of the base contracts' floors on
     * this binary's platform (Android's 48 dp, iOS's 44 pt; liquid-glass-pack); a pack may enlarge it,
     * never shrink it. A control's visual height is its own (a 32 dp
     * chip); what it answers in is the target. An own component's higher floor is its recipe's to
     * meet ([checkRecipe]): the packs compiled into a binary can't know it.
     */
    private fun checkFloor(pack: ResolvedPack): PackRefusal? {
        val floor = BaseCatalogRules.recipeContracts.values.maxOf { it.compiledInteractiveFloor }
        val target = pack.sys.sizes.getValue("target")
        return if (target < floor) refuse(PackFinding.PACK_FLOOR, "sys.size.target is $target; the floor is $floor") else null
    }

    private fun checkRecipes(pack: ResolvedPack): PackRefusal? {
        val contracts = BaseProfile.recipeContracts
        exactly("recipes", pack.recipes.keys, contracts.keys)?.let { return it }
        exactly("skinOrDraw", pack.skinOrDraw.keys, contracts.keys)?.let { return it }
        pack.skinOrDraw.entries.firstOrNull { it.value !in setOf("skin", "draw") }?.let { return refuse(PackFinding.PACK_SCHEMA, "skinOrDraw.${it.key}") }
        for ((name, recipe) in pack.recipes) checkRecipe(name, recipe, contracts.getValue(name), pack)?.let { return it }
        return null
    }

    private fun checkRecipe(name: String, recipe: PackRecipe, contract: BaseProfile.RecipeContract, pack: ResolvedPack): PackRefusal? {
        val sys = pack.sys
        val target = sys.sizes.getValue("target")
        for ((part, required) in contract.parts) {
            if (required && part !in recipe.base) return refuse(PackFinding.PACK_NOT_WHOLE, "$name has no part $part in base")
        }
        val states = contract.states.filter { it != "enabled" }.toSet()
        exactly("$name.states", recipe.states.keys, states)?.let { return it }
        val variants = recipe.variants.orEmpty()
        exactly("$name.variants", variants.keys, contract.variants)?.let { return it }
        val layers = buildList {
            add("base" to recipe.base)
            for ((state, parts) in recipe.states) add("states.$state" to parts)
            for ((variant, entry) in variants) {
                add("variants.$variant" to entry.parts.orEmpty())
                for ((state, parts) in entry.states.orEmpty()) {
                    if (state !in states) return refuse(PackFinding.PACK_NOT_WHOLE, "$name.variants.$variant has a state $state not in its contract")
                    add("variants.$variant.states.$state" to parts)
                }
            }
        }
        for ((where, parts) in layers) {
            for ((part, style) in parts) {
                val parent = parentPart(part, contract.parts.keys)
                    ?: return refuse(PackFinding.PACK_NOT_WHOLE, "$name.$where has a part $part not in its contract")
                for ((property, value) in style) checkValue("$name.$where.$part.$property", property, value, pack, part)?.let { return it }
                val floor = contract.compiledFloors[parent] ?: continue
                for (property in listOf("minWidth", "minHeight")) {
                    val size = style[property]?.let(pack::dimension) ?: continue
                    if (size < maxOf(floor.toDouble(), target)) {
                        return refuse(PackFinding.PACK_FLOOR, "$name.$where.$part.$property is $size, under the touch target: sys.size.target is $target and the floor $floor")
                    }
                }
            }
        }
        return null
    }

    private fun checkValue(where: String, property: String, value: String, pack: ResolvedPack, part: String? = null): PackRefusal? {
        val families = families[property] ?: return refuse(PackFinding.PACK_SCHEMA, "$where is not a recipe property")
        if (value == "none") return if (property in colorProperties) null else refuse(PackFinding.PACK_TOKEN_UNKNOWN, "$where: only a colour can be none")
        val token = TokenRef.of(value) ?: return refuse(PackFinding.PACK_TOKEN_UNKNOWN, "$where names $value, which is not a token")
        if (token.group == "comp") {
            if (property !in dimensionProperties) return refuse(PackFinding.PACK_FAMILY, "$where names $value, a component dimension")
            return if (token.name in pack.comp) null else refuse(PackFinding.PACK_TOKEN_UNKNOWN, "$where names $value, which is not a token")
        }
        val path = listOf(token.group) + token.path
        if (families.none { prefix -> path.size >= prefix.size && path.subList(0, prefix.size) == prefix }) {
            return refuse(PackFinding.PACK_FAMILY, "$where names $value, outside its family")
        }
        val sys = pack.sys
        val known = when (token.group) {
            "color" -> sys.color(value, dark = false) != null
            "type" -> sys.typeOf(value) != null
            "opacity" -> sys.opacityOf(value) != null
            "motion" -> sys.motionOf(value) != null
            "elevation" -> sys.elevationOf(value) != null
            else -> sys.dimension(value) != null
        }
        if (!known) return refuse(PackFinding.PACK_TOKEN_UNKNOWN, "$where names $value, which is not a token")
        if (token.group == "color" && !colorInFamily(property, token.path, part)) {
            return refuse(PackFinding.PACK_FAMILY, "$where names $value, outside its colour family")
        }
        return null
    }

    /**
     * The brief's family rule for colour (section 4.6; `color_in_family` in `orchel_contracts.packs`):
     * a `content` is text, a glyph or a mark (catalog-reach: a containerStrong too, a chart's resting
 * bar); a `background` a fill (catalog-reach: a tone's `control` too); a `border` a line. `focusRing`
     * and `overlay` take any colour role. One allowance: a rule or indicator part (a line drawn as a
     * fill, such as `tabsIndicator`) may take `brand.text` as its `background`. [part] is the bare
     * recipe part name.
     */
    fun colorInFamily(property: String, role: List<String>, part: String? = null): Boolean {
        val group = role.first()
        val leaf = role.last()
        return when (property) {
            "content" -> group in setOf("text", "chart", "rating") || role == listOf("brand", "text") ||
                role == listOf("status", "error", "text") || leaf in setOf("onFill", "onContainer", "fill", "containerStrong")
            "background" -> (role == listOf("brand", "text") && part != null && isRuleOrIndicator(part)) ||
                group in setOf("surface", "chart", "rating", "border") ||
                leaf in setOf("fill", "pressed", "container", "containerStrong", "tint", "tintPressed", "onFill", "control")
            "border" -> group in setOf("border", "surface") || role == listOf("brand", "text") || leaf in setOf("fill", "containerStrong")
            else -> true
        }
    }

    /** A part drawn as a line or a mark: `rule`, `indicator`, or a name ending in `Rule` or `Indicator` (case-sensitive). */
    fun isRuleOrIndicator(part: String): Boolean =
        part == "rule" || part == "indicator" || part.endsWith("Rule") || part.endsWith("Indicator")

    /**
     * The contract's part [part] belongs to: itself, or for `<part><Detail>` the longest part name it
     * starts with where a capital or a digit follows (a type step's detail, `label2xl`; core-components);
     * null for neither. The same reading as the server's.
     */
    fun parentPart(part: String, names: Collection<String>): String? {
        if (part in names) return part
        return names.filter { part.length > it.length && part.startsWith(it) && (part[it.length].isUpperCase() || part[it.length].isDigit()) }.maxByOrNull { it.length }
    }
}
