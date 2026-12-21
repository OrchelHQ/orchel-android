package com.orchel.catalog.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import com.orchel.catalog.CatalogPack
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.Material3Pack
import com.orchel.catalog.orchel.OrchelPack
import com.orchel.catalog.extension.CatalogExtension
import com.orchel.catalog.extension.OrchelCatalog
import com.orchel.catalog.extension.componentTag
import com.orchel.catalog.extension.composeRole
import com.orchel.catalog.extension.partTag
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import com.orchel.renderer.OrchelSurface
import com.orchel.renderer.SurfaceRenderer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/** One example of a definition: its properties and data. [states] are those it should expose as shown. */
class ContractExample(
    val name: String,
    val properties: JsonObject,
    val data: JsonObject = JsonObject(emptyMap()),
    val accessibleName: String? = null,
    val states: Set<String> = setOf("enabled"),
)

/** What the generated test holds a component to: the definition's `contract`, as Kotlin values. */
class ComponentContract(
    val extension: CatalogExtension,
    val component: String,
    val role: String,
    /** Each anatomy part, and whether it is required. */
    val parts: Map<String, Boolean>,
    val states: List<String>,
    val partFloors: Map<String, Int>,
    val interactiveFloor: Int,
    val nonTextContrast: List<String>,
    val inputProperty: String?,
    val examples: List<ContractExample>,
    /** An imported composable marks no parts, so its floors and contrast are held on its root. */
    val imported: Boolean = false,
    /** An example showing it disabled, for a component with an `enabled` or `disabled` property and an action. */
    val disabledExample: ContractExample? = null,
    /** The action a tap only raises, when it may be unset: an example without it reads as no button and has no click. */
    val optionalAction: String? = null,
    /** The part that holds the text the element is named by, which says nothing itself so the name is read once. */
    val namePart: String? = null,
) {
    /** Every example under each pack, light and dark, at 1x and 2x, left to right and right to left. */
    fun cases(packs: List<CatalogPack> = listOf(Material3Pack, OrchelPack)): List<ContractCase> =
        examples.flatMap { example ->
            packs.flatMap { pack ->
                listOf(false, true).flatMap { dark ->
                    listOf(1f, 2f).flatMap { scale ->
                        listOf(false, true).map { rtl -> ContractCase(example, pack, dark, scale, rtl) }
                    }
                }
            }
        }
}

/** One cell of the matrix; its [toString] names the test and the baseline. */
class ContractCase(val example: ContractExample, val pack: CatalogPack, val dark: Boolean, val fontScale: Float, val rtl: Boolean) {
    override fun toString(): String =
        listOf(example.name.lowercase().replace(Regex("[^a-z0-9]+"), "-"), pack.toString(), if (dark) "dark" else "light", "${fontScale.toInt()}x", if (rtl) "rtl" else "ltr").joinToString("-")
}

/**
 * The contract test of one component (catalog-editor): the generated class names the matrix and this
 * runs each cell over the real renderer, with the checks the renderer's own suites use. A failure
 * names the component, the part and the rule, and never a value. Baselines are approved by a person:
 * a run with none records it under the app's `evidence/baselines/<api>-<density>/` and fails with
 * `needs approval`; copying the file to `androidTest/assets/baselines/<api>-<density>/` approves it.
 *
 * On the JVM (native-components: the generated tests run under Robolectric in the app's `:catalog`
 * module, `src/test`), the same checks run on Robolectric's native graphics: the screen is the
 * composition's own drawing, evidence goes to the module's `build/evidence/`, an approved baseline is
 * a test resource (`src/test/resources/baselines/<api>-<density>/`), and the log is Robolectric's.
 */
class ContractCheck(private val rule: ComposeContentTestRule, private val contract: ComponentContract, private val case: ContractCase) {
    private val component = contract.component
    private val events = CopyOnWriteArrayList<String>()
    private val raised = AtomicInteger()
    private val writes = CopyOnWriteArrayList<String>()
    private val scope: CoroutineScope = MainScope()

    private val diagnostics = object : DiagnosticsSink {
        override fun emit(event: AppEvent, code: String?, loadId: String?) {
            events += if (code == null) event.name else "${event.name} $code"
        }
    }

    init {
        OrchelCatalog.install(contract.extension)
    }

    private val renderer: SurfaceRenderer by lazy {
        SurfaceRenderer(
            scope = scope,
            onRefresh = { raised.incrementAndGet() },
            diagnostics = diagnostics,
            onNavigate = { _, _, _ -> raised.incrementAndGet() },
            onBack = { raised.incrementAndGet() },
            onAction = { _, _, _ -> raised.incrementAndGet() },
            onLocalAction = { surfaceId, call -> echoSet(surfaceId, call) },
            pack = case.pack,
        ).also { it.icons(TestIcons.fixture) }
    }

    private val density get() = rule.density.density
    private val shownScale get() = case.fontScale

    fun close() = scope.cancel()

    /** Everything but the screenshot, in one composition. */
    fun contract() {
        rule.enableAccessibilityChecks()
        show()
        verifySemantics()
        verifyTargets()
        verifyContrast()
        verifyFontScale()
        rule.onRoot().tryPerformAccessibilityChecks()
        verifyTwoWay()
        verifyNoValueInLogs()
    }

    /** The component compared with its approved baseline. */
    fun screenshot() {
        show()
        val root = root().fetchSemanticsNode()
        val shot = crop(capture(), root)
        val folder = "${Build.VERSION.SDK_INT}-${(density * 160).roundToInt()}dpi"
        val name = "$component-$case"
        val approved = runCatching { baseline("baselines/$folder/$name.png")?.use(BitmapFactory::decodeStream) }.getOrNull()
        if (approved == null) {
            save(shot, "baselines/$folder/$name.png")
            val approve = if (Evidence.onJvm) "src/test/resources" else "androidTest/assets"
            fail("$component: screenshot: needs approval: recorded ${Evidence.dir.path}/baselines/$folder/$name.png; copy it to $approve/baselines/$folder/ to approve it")
            return
        }
        val difference = difference(approved, shot)
        if (difference.fraction > SCREENSHOT_THRESHOLD) {
            save(approved, "diffs/$folder/$name-before.png")
            save(shot, "diffs/$folder/$name-after.png")
            save(difference.image, "diffs/$folder/$name-difference.png")
            fail("$component: screenshot: moved by ${"%.2f".format(difference.fraction * 100)}% of its pixels; see evidence/diffs/$folder/$name-*.png")
        }
    }

    /** Disabled means disabled: it says so, and a tap on it, its floor or a part and the semantics action raise nothing. */
    fun disabled() {
        val example = contract.disabledExample ?: return
        show(example)
        root().assertIsNotEnabled()
        root().performTouchInput { click(center) }
        root().performTouchInput { click(Offset(center.x, 2f)) }
        root().performTouchInput { click(Offset(center.x, height - 2f)) }
        if (!contract.imported) {
            for ((part, required) in contract.parts) {
                if (required) rule.onNodeWithTag(partTag(component, part), useUnmergedTree = true).performTouchInput { click(center) }
            }
        }
        val semantics = rootNode().config
        rule.runOnIdle {
            semantics.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            semantics.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(0f)
            setTextNode()?.config?.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("written"))
        }
        rule.waitForIdle()
        assertEquals("$component: disabled: an action was raised", 0, raised.get())
        assertEquals("$component: disabled: an input was written", emptyList<String>(), writes.toList())
    }

    /** Sets the content and presents [example] as a surface holding only this component. */
    fun show(example: ContractExample = case.example) {
        setContent { OrchelSurface(renderer = renderer, surfaceId = SURFACE, diagnostics = diagnostics) }
        rule.runOnIdle {
            renderer.present(messages(example))
            for ((key, value) in example.data) renderer.hydrate(SURFACE, "/$key", value)
        }
        rule.waitForIdle()
        assertEquals("$component: the renderer failed the surface: $events", 0, events.count { it.startsWith(AppEvent.RENDERER_FAILED.name) })
    }

    /** [content] under the case's pack, appearance, font scale and direction: what a drawer draws in a host. */
    fun setContent(content: @Composable () -> Unit) = rule.setContent {
        val current = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(current.density, current.fontScale * case.fontScale),
            LocalLayoutDirection provides if (case.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            // sdk-icons-from-data: the fixture release's icons, as a surface's release provides them.
            com.orchel.catalog.icons.LocalIconBook provides TestIcons.fixture?.let(com.orchel.catalog.icons.IconBook::of),
        ) {
            case.pack.Theme(darkTheme = case.dark) {
                // Clear of the status bar, whose clock and icons would otherwise be measured and compared.
                Box(Modifier.fillMaxSize().background(LocalOrchelColors.current.surface.page).safeDrawingPadding()) { content() }
            }
        }
    }

    /** The contract's role, name, value and states on the one element the component is, and every required part drawn. */
    fun verifySemantics() {
        val node = rootNode()
        val config = node.config
        if (contract.optionalAction != null && contract.optionalAction !in case.example.properties) {
            assertEquals("$component: semantics: nothing to activate, yet it has a role", null, config.getOrNull(SemanticsProperties.Role))
            assertEquals("$component: semantics: nothing to activate, yet it clicks", null, config.getOrNull(SemanticsActions.OnClick))
        } else {
            composeRole(contract.role)?.let { assertEquals("$component: semantics: the role is not ${contract.role}", it, config.getOrNull(SemanticsProperties.Role)) }
        }
        config.getOrNull(SemanticsProperties.ContentDescription)?.filter { it.isNotBlank() }?.let { names ->
            val said = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertTrue("$component: semantics: the name is read twice: $names and $said", said.none { text -> names.any { it in text } })
        }
        if (contract.role in RANGE_ROLES) {
            assertTrue("$component: semantics: role ${contract.role} carries no range", config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null)
            assertTrue("$component: semantics: role ${contract.role} announces no value", config.getOrNull(SemanticsProperties.StateDescription) != null)
        }
        // Compose has no role for these two, so the contract's role shows in what they do.
        if (contract.role == TEXT_FIELD_ROLE) {
            assertTrue("$component: semantics: role ${contract.role} takes no text", setTextNode() != null)
        }
        if (contract.role == LINK_ROLE) {
            val text = rule.allNodes(merged = false).firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull { each -> each.getLinkAnnotations(0, each.length).isNotEmpty() } }
            val admitted = config.getOrNull(SemanticsActions.OnClick)?.label != null
            assertEquals("$component: semantics: role ${contract.role} is a link exactly when an origin admits it", admitted, text != null)
        }
        case.example.accessibleName?.let { expected ->
            assertEquals("$component: semantics: the accessible name is not the contract's", expected, config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "))
        }
        if (!contract.imported) {
            for ((part, required) in contract.parts) if (required) partNode(part)
        }
        for (state in case.example.states) assertTrue("$component: state: $state is not exposed", exposes(node, state))
        if ("focused" in contract.states) {
            root().performSemanticsAction(SemanticsActions.RequestFocus)
            rule.waitForIdle()
            assertEquals("$component: state: focused is not exposed", true, rootNode().config.getOrNull(SemanticsProperties.Focused))
        }
    }

    /** The interactive floor on the element and each part's own floor. */
    fun verifyTargets() {
        val node = rootNode()
        assertTrue(
            "$component: floor: the target is ${node.targetSize()}, under ${contract.interactiveFloor} dp",
            rule.meetsTarget(node, contract.interactiveFloor),
        )
        if (contract.imported) return
        for ((part, floor) in contract.partFloors) {
            val drawn = partNode(part)
            assertTrue("$component.$part: floor: the target is ${drawn.targetSize()}, under $floor dp", rule.meetsTarget(drawn, floor))
        }
    }

    /** Non-text contrast of each part the contract names, and text contrast, on rendered pixels. */
    fun verifyContrast() {
        val measure = ScreenMeasure(capture())
        val rows = buildList {
            if (contract.imported) {
                if (contract.nonTextContrast.isNotEmpty()) add(measure.control(rootNode(), component, density))
            } else {
                for (part in contract.nonTextContrast) add(measure.control(partNode(part), "$component.$part", density))
            }
            // The part that holds the name is silent, so only its place on screen finds it.
            contract.namePart?.takeIf { contract.parts[it] == true }?.let { add(measure.text(partNode(it), "$component name", shownScale)) }
            for (node in rule.allNodes(merged = false)) {
                if (node.config.getOrNull(SemanticsProperties.Text) != null) add(measure.text(node, "$component text", shownScale))
            }
        }
        val failures = rows.filterNot { it.passes }
        assertTrue("$component: contrast: ${failures.joinToString { "${it.what} at ${"%.2f".format(it.ratio)}, under ${it.minimum}" }}", failures.isEmpty())
    }

    /** No text cut at this font scale. */
    fun verifyFontScale() {
        assertEquals("$component: font scale: text clipped at ${case.fontScale}x", 0, rule.allNodes(merged = false).count { it.hasClippedText() })
    }

    /**
     * A person's change goes out as the local `set` of the bound path, never anywhere else, is drawn
     * when it comes back, and raises the example's action.
     */
    fun verifyTwoWay() {
        val property = contract.inputProperty ?: return
        val path = A2ui.path(case.example.properties[property]) ?: return
        val node = rootNode()
        val range = node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        when {
            range != null -> root().performSemanticsAction(SemanticsActions.SetProgress) { it(nextValue(range)) }
            setTextNode() != null -> {
                val typed = setTextNode()!!.config[SemanticsActions.SetText]
                rule.runOnIdle { checkNotNull(typed.action).invoke(androidx.compose.ui.text.AnnotatedString("x")) }
            }
            node.config.getOrNull(SemanticsActions.OnClick) != null -> root().performSemanticsAction(SemanticsActions.OnClick)
            else -> fail("$component: two-way: $property takes no input")
        }
        rule.waitForIdle()
        assertEquals("$component: two-way: $property did not write its bound path", listOf(path), writes)
        if (range != null) {
            val shown = rootNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            assertEquals("$component: two-way: the written value is not drawn", nextValue(range), shown?.current)
        }
        if ("action" in case.example.properties) assertEquals("$component: event: the action was not raised once", 1, raised.get())
    }

    /** The example's data values, each a canary, in neither the log nor the diagnostics. */
    fun verifyNoValueInLogs() {
        val log = if (Evidence.onJvm) {
            org.robolectric.shadows.ShadowLog.getLogs().joinToString("\n") { "${it.tag} ${it.msg} ${it.throwable ?: ""}" }
        } else {
            ProcessBuilder("logcat", "-d").redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }
        }
        val leaks = leaves(case.example.data).count { value -> value in log || events.any { value in it } }
        assertEquals("$component: privacy: an example's value reached the log", 0, leaks)
    }

    private fun root(): SemanticsNodeInteraction = rule.onNodeWithTag(componentTag(component))

    /**
     * The screen as drawn: the device's capture, or on the JVM the composition's own drawing placed
     * where it sits on the screen, so every node's `positionOnScreen` reads the same on both.
     */
    private fun capture(): Bitmap {
        if (!Evidence.onJvm) return Evidence.capture()
        rule.waitForIdle()
        val root = rule.onRoot()
        val at = root.fetchSemanticsNode().positionOnScreen
        val image = root.captureToImage().asAndroidBitmap()
        val x = at.x.roundToInt().coerceAtLeast(0)
        val y = at.y.roundToInt().coerceAtLeast(0)
        return Bitmap.createBitmap(x + image.width, y + image.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(image, x.toFloat(), y.toFloat(), null)
        }
    }

    /** An approved baseline: an instrumented test's asset, or on the JVM a test resource. */
    private fun baseline(path: String): java.io.InputStream? =
        if (Evidence.onJvm) ContractCheck::class.java.classLoader?.getResourceAsStream(path)
        else InstrumentationRegistry.getInstrumentation().context.assets.open(path)

    private fun rootNode(): SemanticsNode = runCatching { root().fetchSemanticsNode() }.getOrElse {
        fail("$component: semantics: no element carries the contract; the drawer must apply the modifier it is given")
        throw it
    }

    private fun partNode(part: String): SemanticsNode =
        runCatching { rule.onNodeWithTag(partTag(component, part), useUnmergedTree = true).fetchSemanticsNode() }.getOrElse {
            fail("$component.$part: anatomy: the part is not drawn, or not marked with contractPart")
            throw it
        }

    /**
     * What takes this component's text: the element itself, or with an imported composable the
     * client's own node below it, which holds set-text where the binding sets none.
     */
    private fun setTextNode(): SemanticsNode? {
        val node = rootNode()
        if (node.config.getOrNull(SemanticsActions.SetText) != null) return node
        return rule.allNodes(merged = false).firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }
    }

    private fun exposes(node: SemanticsNode, state: String): Boolean {
        val config = node.config
        val toggle = config.getOrNull(SemanticsProperties.ToggleableState)
        return when (state) {
            "enabled" -> config.getOrNull(SemanticsProperties.Disabled) == null
            "disabled" -> config.getOrNull(SemanticsProperties.Disabled) != null
            "selected" -> config.getOrNull(SemanticsProperties.Selected) == true
            "unselected" -> config.getOrNull(SemanticsProperties.Selected) == false
            "on", "checked" -> toggle == ToggleableState.On
            "off", "unchecked" -> toggle == ToggleableState.Off
            "mixed" -> toggle == ToggleableState.Indeterminate
            "invalid" -> config.getOrNull(SemanticsProperties.Error) != null
            else -> true
        }
    }

    private fun nextValue(range: ProgressBarRangeInfo): Float =
        if (range.current == range.range.endInclusive) range.range.start else range.range.endInclusive

    private fun messages(example: ContractExample): List<JsonObject> = listOf(
        buildJsonObject {
            put("version", BaseProfile.PROTOCOL)
            put("createSurface", buildJsonObject { put("surfaceId", SURFACE); put("catalogId", BaseProfile.catalogId) })
        },
        buildJsonObject {
            put("version", BaseProfile.PROTOCOL)
            put(
                "updateComponents",
                buildJsonObject {
                    put("surfaceId", SURFACE)
                    put(
                        "components",
                        JsonArray(
                            listOf(
                                JsonObject(mapOf("id" to JsonPrimitive(BaseProfile.ROOT_COMPONENT_ID), "component" to JsonPrimitive("Column"), "children" to JsonArray(listOf(JsonPrimitive(SUBJECT))))),
                                JsonObject(mapOf("id" to JsonPrimitive(SUBJECT), "component" to JsonPrimitive(component)) + example.properties),
                            ),
                        ),
                    )
                },
            )
        },
    )

    /** A local `set`, recorded by its path and written back, as the shell does once the state engine accepts it. */
    private fun echoSet(surfaceId: String, call: JsonObject) {
        if (A2ui.callName(call) != "set") return
        val args = call["args"] as? JsonObject ?: return
        val path = (args["path"] as? JsonPrimitive)?.content ?: return
        writes += path
        renderer.hydrate(surfaceId, path, args["value"] ?: return)
    }

    private fun leaves(element: JsonElement): List<String> = when (element) {
        is JsonObject -> element.values.flatMap(::leaves)
        is JsonArray -> element.flatMap(::leaves)
        is JsonPrimitive -> if (element.isString) listOf(element.content) else emptyList()
    }

    private fun crop(screen: Bitmap, node: SemanticsNode): Bitmap {
        val left = node.positionOnScreen.x.roundToInt().coerceIn(0, screen.width - 1)
        val top = node.positionOnScreen.y.roundToInt().coerceIn(0, screen.height - 1)
        return Bitmap.createBitmap(screen, left, top, node.size.width.coerceAtMost(screen.width - left), node.size.height.coerceAtMost(screen.height - top))
    }

    private class Difference(val fraction: Double, val image: Bitmap)

    private fun difference(before: Bitmap, after: Bitmap): Difference {
        val width = max(before.width, after.width)
        val height = max(before.height, after.height)
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        var moved = 0
        for (y in 0 until height) for (x in 0 until width) {
            val same = x < before.width && y < before.height && x < after.width && y < after.height && close(before.getPixel(x, y), after.getPixel(x, y))
            if (!same) moved++
            image.setPixel(x, y, if (same) Color.WHITE else Color.RED)
        }
        return Difference(moved.toDouble() / (width * height), image)
    }

    private fun close(a: Int, b: Int): Boolean =
        abs(Color.red(a) - Color.red(b)) <= PIXEL_TOLERANCE && abs(Color.green(a) - Color.green(b)) <= PIXEL_TOLERANCE && abs(Color.blue(a) - Color.blue(b)) <= PIXEL_TOLERANCE

    private fun save(bitmap: Bitmap, relative: String) {
        val file = File(Evidence.dir, relative).also { it.parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val SURFACE = "contract"
        const val SUBJECT = "subject"
        const val PIXEL_TOLERANCE = 8
        const val SCREENSHOT_THRESHOLD = 0.005
        val RANGE_ROLES = setOf("slider", "spinbutton", "progressBar", "meter")
        const val TEXT_FIELD_ROLE = "textField"
        const val LINK_ROLE = "link"
    }
}
