package com.orchel.catalog.testing

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** WCAG 2.x relative luminance and contrast ratio over sRGB pixels. */
object Wcag {
    private fun channel(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    fun luminance(argb: Int): Double =
        0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)

    fun ratio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)
}

data class Measurement(val what: String, val foreground: Int, val background: Int, val ratio: Double, val minimum: Double) {
    val passes: Boolean get() = ratio + 1e-9 >= minimum

    fun line(): String =
        "| $what | ${Wcag.hex(foreground)} | ${Wcag.hex(background)} | ${"%.2f".format(ratio)} | ${"%.1f".format(minimum)} | ${if (passes) "pass" else "FAIL"} |"
}

/**
 * Measures rendered pixels from a screen capture. Text: the background is the most frequent colour
 * in the node's bounds and the foreground is the pixel with the highest contrast against it (glyph
 * cores reach the full text colour at this density). Controls: the boundary is the highest-contrast
 * pixel in a strip at the node's left edge, at mid-height, against the colour just above the node.
 */
class ScreenMeasure(private val screen: Bitmap) {

    private fun clampRect(node: SemanticsNode): Rect {
        val p = node.positionOnScreen
        val l = p.x.roundToInt().coerceIn(0, screen.width - 1)
        val t = p.y.roundToInt().coerceIn(0, screen.height - 1)
        val r = (p.x + node.size.width).roundToInt().coerceIn(l + 1, screen.width)
        val b = (p.y + node.size.height).roundToInt().coerceIn(t + 1, screen.height)
        return Rect(l, t, r, b)
    }

    private fun opaque(argb: Int) = argb or (0xFF shl 24)

    fun text(node: SemanticsNode, label: String, fontScale: Float): Measurement {
        val r = clampRect(node)
        val counts = HashMap<Int, Int>()
        for (y in r.top until r.bottom) for (x in r.left until r.right) counts.merge(opaque(screen.getPixel(x, y)), 1, Int::plus)
        val background = counts.maxBy { it.value }.key
        val foreground = counts.keys.maxBy { Wcag.ratio(it, background) }
        return Measurement("text: $label", foreground, background, Wcag.ratio(foreground, background), textMinimum(node, fontScale))
    }

    fun control(node: SemanticsNode, label: String, density: Float): Measurement {
        val r = clampRect(node)
        val y = (r.top + r.bottom) / 2
        val strip = (4 * density).roundToInt()
        val aboveY = (r.top - (2 * density).roundToInt()).coerceAtLeast(0)
        val background = opaque(screen.getPixel((r.left + 8 * density).roundToInt().coerceAtMost(screen.width - 1), aboveY))
        val boundary = (r.left until min(r.left + strip, r.right)).map { opaque(screen.getPixel(it, y)) }.maxBy { Wcag.ratio(it, background) }
        return Measurement("control boundary: $label", boundary, background, Wcag.ratio(boundary, background), 3.0)
    }

    /**
     * A text field's boundary, read at its foot: an outlined field's lower edge, and the one rule an
     * underlined field has. The strip crosses the foot at the field's middle, against the ground under it.
     */
    fun field(node: SemanticsNode, label: String, density: Float): Measurement {
        val r = clampRect(node)
        val x = (r.left + r.right) / 2
        val strip = (4 * density).roundToInt()
        val background = opaque(screen.getPixel(x, (r.bottom + (2 * density).roundToInt()).coerceAtMost(screen.height - 1)))
        val boundary = ((r.bottom - strip).coerceAtLeast(r.top) until r.bottom).map { opaque(screen.getPixel(x, it)) }.maxBy { Wcag.ratio(it, background) }
        return Measurement("field boundary: $label", boundary, background, Wcag.ratio(boundary, background), 3.0)
    }

    /** WCAG large text: at least 18 pt (24 px) regular or 14 pt (18.66 px) bold; else 4.5:1. */
    private fun textMinimum(node: SemanticsNode, fontScale: Float): Double {
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val style = results.firstOrNull()?.layoutInput?.style ?: return 4.5
        val size = style.fontSize.value * fontScale
        val bold = (style.fontWeight ?: FontWeight.Normal) >= FontWeight.Bold
        return if (size >= 24f || (bold && size >= 18.66f)) 3.0 else 4.5
    }
}

fun SemanticsNode.textLabel(): String =
    config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        ?: config.getOrNull(SemanticsProperties.EditableText)?.text ?: "(no text)"

/** Screen capture through UiAutomation (PixelCopy-based capture fails on some emulator GPU modes). */
object Evidence {
    /** Whether this runs on the JVM under Robolectric rather than on a device (native-components). */
    val onJvm: Boolean get() = android.os.Build.FINGERPRINT == "robolectric"

    /** Where evidence is written: the app's external files on a device, the module's `build/evidence` on the JVM. */
    val dir: File by lazy {
        val root = if (onJvm) File("build") else InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        File(root, "evidence").apply { mkdirs() }
    }

    fun capture(name: String? = null): Bitmap {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(1_000, 10_000)
        // The compositor can trail Compose by several frames on a busy emulator (a 2026-10-27 run
        // measured a frame without the hydrated list), so wait until two captures 200 ms apart match.
        var bitmap = checkNotNull(automation.takeScreenshot()) { "screenshot failed" }
        for (attempt in 1..25) {
            Thread.sleep(200)
            val next = checkNotNull(automation.takeScreenshot()) { "screenshot failed" }
            val settled = next.sameAs(bitmap)
            bitmap = next
            if (settled) break
            check(attempt < 25) { "screen did not settle within 5 s" }
        }
        if (name != null) File(dir, "$name.png").also { it.parentFile?.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    fun write(name: String, text: String) = File(dir, name).also { it.parentFile?.mkdirs() }.writeText(text)
}
