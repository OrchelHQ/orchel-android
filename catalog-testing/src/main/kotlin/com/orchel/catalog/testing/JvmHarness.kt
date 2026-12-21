package com.orchel.catalog.testing

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.roborazziCompareEnabled
import com.github.takahirom.roborazzi.roborazziRecordingEnabled
import com.github.takahirom.roborazzi.roborazziVerifyEnabled
import com.orchel.catalog.CatalogPack
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.media.LocalOrchelAssets
import com.orchel.catalog.media.OrchelAssets
import java.io.File
import org.junit.rules.ExternalResource
import org.junit.rules.TestRule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowDisplay

/**
 * The JVM's side of the test harness (jvm-screenshots): what a scenario needs to draw and measure
 * real Compose on Robolectric's native graphics, with no device. It mirrors the instrumented harness
 * — the content, a pack, its theme, a width class and a font scale — so a scenario moves between
 * the two by changing its runner, not its body:
 *
 *     @RunWith(ParameterizedRobolectricTestRunner::class)
 *     @GraphicsMode(GraphicsMode.Mode.NATIVE)
 *     @Config(sdk = [JvmHarness.SDK], qualifiers = JvmHarness.COMPACT)
 *     class SomethingJvmTest(pack: CatalogPack) : SomethingScenarios(pack)
 *
 * A width class is the window's, as on the device, so it is a Robolectric qualifier: [COMPACT] is
 * the emulator's own window, [EXPANDED] a tablet's in landscape, set per class or per test with
 * `@Config(qualifiers = …)`. Images are written by Roborazzi only under `recordRoborazziDebug`
 * (or compared under `compareRoborazziDebug`); a plain test run draws and measures, and writes none.
 *
 * Robolectric and Roborazzi are compile-only here: a JVM test brings them, and an instrumented test
 * never loads this object.
 */
object JvmHarness {
    /** Robolectric's SDK: the emulator's API level, so a JVM image and a device capture compare. */
    const val SDK = 35

    /** The emulator's window (1080 × 2400 at 420 dpi): a compact phone in portrait. */
    const val COMPACT = "w411dp-h914dp-port-420dpi"

    /** A tablet in landscape (2560 × 1600 at 320 dpi): an expanded window. */
    const val EXPANDED = "w1280dp-h800dp-land-320dpi"

    /**
     * The emulator's display to the pixel, as a rule outside the compose rule's: a qualifier names a
     * whole number of dp, and 411 dp at 420 dpi is 1078 px, where the emulator's 1080 × 2400 is 411.4
     * dp wide, so a centred row would sit a pixel off the device's. The other windows are exact.
     *
     *     @get:Rule(order = -2) val display = JvmHarness.emulatorDisplay()
     */
    fun emulatorDisplay(): TestRule = object : ExternalResource() {
        override fun before() {
            val display = ShadowDisplay.getDefaultDisplay()
            val config = RuntimeEnvironment.getApplication().resources.configuration
            if (config.densityDpi == 420 && config.screenWidthDp == 411 && config.screenHeightDp == 914) {
                val shadow = Shadows.shadowOf(display)
                shadow.setWidth(1080)
                shadow.setHeight(2400)
                shadow.setRealWidth(1080)
                shadow.setRealHeight(2400)
                // The window is measured from the resources' metrics, which the qualifier set.
                RuntimeEnvironment.getApplication().resources.displayMetrics.apply {
                    widthPixels = 1080
                    heightPixels = 2400
                }
            }
        }
    }

    /** The window widths a gallery is captured at, by the label the review folders use. */
    enum class Width(val label: String, val qualifiers: String) {
        COMPACT("compact", JvmHarness.COMPACT),
        EXPANDED("expanded", JvmHarness.EXPANDED),
    }

    /**
     * Roborazzi's options for a review capture, an image under the build's outputs that a person
     * looks at: full resolution, and always written, whatever task runs the test. It is never
     * compared: nothing commits it, so under the verify task a comparison had no reference on a
     * fresh checkout and failed every gallery before it reached the committed baseline (CI's first
     * run, 1 December 2026). The committed baselines take [baselineOptions], which do compare.
     */
    val options = RoborazziOptions(
        taskType = RoborazziTaskType.Record,
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0),
    )

    /** Whether Roborazzi's record, compare or verify task runs this test, the only times an image is written. */
    val capturing: Boolean get() = roborazziRecordingEnabled() || roborazziCompareEnabled() || roborazziVerifyEnabled()

    /**
     * The options for a committed baseline: half the resolution, which keeps a pack's galleries to a
     * few megabytes (the 15 MB budget) and still names a changed colour or a moved edge, and a
     * comparison that fails on any pixel that changed (no share of pixels may differ; a device
     * capture is never compared against it). A pixel counts as changed past [COLOUR_NOISE]. A diff
     * image goes to [diffs], a folder of its own, since Roborazzi names it after the image alone.
     */
    fun baselineOptions(diffs: File) = RoborazziOptions(
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
        compareOptions = RoborazziOptions.CompareOptions(
            outputDirectoryPath = diffs.path,
            changeThreshold = 0f,
            imageComparator = SimpleImageComparator(maxDistance = COLOUR_NOISE),
        ),
    )

    /**
     * How far a pixel's colour may sit from the baseline's and still be the same pixel, as the
     * comparator's distance (0 to 1). The baselines are recorded on a Mac (arm64) and verified by CI
     * on Linux (x86_64), where the same drawing rounds an anti-aliased edge differently: of 242
     * baselines two differed there, by at most 2 of 255 in a channel on 0.03 % of their pixels (the
     * Material time picker's dial, 1 December 2026), which nobody can see. 0.02 passes that and no
     * more: a channel that moves by 6 of 255, or all three by 3, is a change.
     */
    const val COLOUR_NOISE = 0.02f

    /**
     * Draws [content] as the instrumented host frames a surface: [pack]'s theme, light or [darkTheme],
     * the page's colour behind, [fontScale] over the window's own, [layoutDirection] and [assets]; at
     * a fixed [width] when given, laid out past the window's edge when wider; the [icons] of a release.
     */
    fun setContent(
        rule: ComposeContentTestRule,
        pack: CatalogPack,
        darkTheme: Boolean = false,
        fontScale: Float = 1f,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        assets: OrchelAssets = OrchelAssets.NONE,
        width: Dp? = null,
        /** The release whose icons the content draws (sdk-icons-from-data): the fixture release's by default. */
        icons: com.orchel.core.icons.ReleaseIcons? = TestIcons.fixture,
        content: @Composable () -> Unit,
    ) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale * fontScale),
            LocalOrchelAssets provides assets,
            LocalLayoutDirection provides layoutDirection,
            com.orchel.catalog.icons.LocalIconBook provides icons?.let(com.orchel.catalog.icons.IconBook::of),
        ) {
            pack.Theme(darkTheme = darkTheme) {
                Box(Modifier.fillMaxSize().background(LocalOrchelColors.current.surface.page)) {
                    val frame = if (width != null) Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(width) else Modifier
                    Box(frame) { content() }
                }
            }
        }
    }

    /** The content as drawn, for pixel measures (the JVM's counterpart of `Evidence.capture`). */
    fun screenshot(rule: ComposeContentTestRule): Bitmap {
        rule.waitForIdle()
        return rule.onRoot().captureToImage().asAndroidBitmap()
    }

    /**
     * The whole window, overlays included (a dialog, a sheet, a popup), as the emulator's screenshot
     * shows it, written to [file] under Roborazzi's record task and compared under its compare task.
     */
    fun captureScreen(rule: ComposeContentTestRule, file: File, options: RoborazziOptions = this.options) {
        rule.waitForIdle()
        captureScreenRoboImage(file, options)
    }
}
