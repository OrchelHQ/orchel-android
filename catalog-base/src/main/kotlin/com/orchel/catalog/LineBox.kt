package com.orchel.catalog

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The line-height style a pack's text style draws with, so a text's box is its lines times the
 * style's line height whatever the font, as on iOS and in the Studio's preview (pack-parity).
 *
 * Compose's default [LineHeightStyle.Mode.Fixed] never lets a paragraph's first line top or last line
 * bottom come inside the font's own ascent and descent: where the line height is smaller than the
 * font's own height (`Inter Display` at 48/52 is 58 dp tall on its own), the text layout adds the
 * difference back as padding, so a one-line 5xl text measured 58.3 dp, not 52. [LineHeightStyle.Mode.Tight]
 * with [LineHeightStyle.Trim.Both] takes the smaller of the two at those edges, which is the line
 * height exactly when it is the smaller; where it is the larger (a 16/24 body line) that would cut
 * the leading, so [base] stays. Which case a style is in depends only on its font's own height in
 * ems ([NaturalLineHeights]) against its line height over its size: no step is special.
 *
 * In the Tight case the glyphs stay where [base]'s alignment puts them (centred), and nothing clips
 * them: a text draws past its box where the font's ascent or descent is taller than the line.
 */
internal fun lineHeightStyleOf(base: LineHeightStyle?, families: List<String>, fontSize: Double, lineHeight: Double): LineHeightStyle? {
    if (base == null || fontSize <= 0.0) return base
    val natural = NaturalLineHeights.of(families) ?: return base
    return if (lineHeight < natural * fontSize) LineHeightStyle(base.alignment, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight) else base
}

/**
 * A font's own line height (descent less ascent) in ems, by the family list a pack names, resolved in
 * the order the text resolves it ([fontFamilyOf]): what the text layout gives a line when nothing
 * sets its height.
 *
 * A carried family's height is known ([carried]) and a generic family's is measured on the device. A
 * project's family, a host's registered family and a device font are only found with a context, so
 * [CatalogPack.Theme] calls [prime] with its own before the pack's text styles are read: each such
 * family is loaded once, the way its text will load it, measured, and remembered; one this binary
 * lacks is remembered as absent and the next name decides. Until a family is primed its styles keep
 * Compose's default box, and once it is the pack's styles are built again ([generation]).
 */
object NaturalLineHeights {
    /**
     * The families the SDK carries, as Android measures their files (pack-parity, 10 December 2026):
     * the same at every weight and optical size. `PackLineBoxJvmTest` holds each to the drawn font, so a
     * changed file fails there rather than drawing a wrong box.
     */
    val carried: Map<String, Double> = mapOf(
        "Inter" to 1.2076,
        "Inter Display" to 1.2076,
        "Geist" to 1.2990,
        "Figtree" to 1.2000,
        "Sora" to 1.2610,
        "Space Grotesk" to 1.2762,
        "Nunito" to 1.3638,
        "Lora" to 1.2800,
        "Fraunces" to 1.2343,
        "JetBrains Mono" to 1.3219,
    )

    private val generic: Map<String, () -> Typeface?> = mapOf(
        "sans-serif" to { Typeface.SANS_SERIF },
        "serif" to { Typeface.SERIF },
        "monospace" to { Typeface.MONOSPACE },
        "cursive" to { Typeface.create("cursive", Typeface.NORMAL) },
    )

    /** What [prime] found for a named family: its height in ems, or [ABSENT]. */
    private val found = ConcurrentHashMap<String, Double>()

    private val measured = ConcurrentHashMap<String, Double>()

    private val changes = AtomicInteger()

    /** Bumped each time [prime] learns a family, so a pack built before rebuilds its text styles. */
    val generation: Int get() = changes.get()

    /**
     * The height of the first family of [families] that draws: carried, generic, or primed; past a
     * primed family this binary lacks; the system default's when every name is lacking. Null when a
     * family that decides has not been primed (or did not load), whose text keeps Compose's default box.
     */
    internal fun of(families: List<String>): Double? {
        for (name in families) {
            carried[name]?.let { return it }
            if (name in generic) return measure(name, generic.getValue(name))
            val height = found[name] ?: return null
            if (height != ABSENT) return height
        }
        return measure("") { Typeface.DEFAULT }
    }

    /**
     * Loads and measures, with [context], each family of [lists] that is neither carried nor generic and
     * not yet known, as its text would draw it: the project's file first, then a host's registered
     * resource, then a device font of that name.
     */
    fun prime(context: Context, lists: Collection<List<String>>) {
        var learned = false
        for (name in lists.flatten().distinct()) {
            if (name in carried || name in generic || found.containsKey(name)) continue
            val typeface = runCatching {
                ProjectFonts.load(context, name, FontWeight.Normal)
                    ?: OrchelFonts.resourceOf(name)?.let { context.resources.getFont(it) }
                    ?: deviceFont(name)
            }.getOrNull()
            found[name] = typeface?.let { heightOf(it) } ?: ABSENT
            learned = true
        }
        if (learned) changes.incrementAndGet()
    }

    /** Forgets what [prime] found (the preview's fonts changed), so the next [prime] looks again. */
    internal fun forget() {
        if (found.isEmpty()) return
        found.clear()
        changes.incrementAndGet()
    }

    /** A device font named [name], or null where the device has none and would give its default, as Compose decides. */
    private fun deviceFont(name: String): Typeface? {
        val typeface = Typeface.create(name, Typeface.NORMAL)
        return typeface.takeUnless { it == Typeface.DEFAULT || it == Typeface.create(Typeface.DEFAULT, Typeface.NORMAL) }
    }

    /** [typeface]'s height, once per [key]; null where there is no Android to measure on (a plain JVM test). */
    private fun measure(key: String, typeface: () -> Typeface?): Double? =
        measured[key] ?: runCatching { typeface()?.let(::heightOf) }.getOrNull()?.also { measured[key] = it }

    private fun heightOf(typeface: Typeface): Double? {
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = MEASURED_SIZE
        }
        val metrics = paint.fontMetrics
        return ((metrics.descent - metrics.ascent) / MEASURED_SIZE).toDouble().takeIf { it > 0.0 }
    }

    /** Large enough that the metrics' rounding is negligible. */
    private const val MEASURED_SIZE = 1000f

    /** A family this binary lacks, by none of the three routes. */
    private const val ABSENT = -1.0
}
