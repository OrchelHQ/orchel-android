package com.orchel.catalog.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.orchel.catalog.g1.ExactData
import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.FillsRoom
import com.orchel.catalog.g1.OwnSize
import com.orchel.catalog.g1.exactOrMeasured
import com.orchel.catalog.g1.fillsRoom
import com.orchel.catalog.g1.keepExact
import com.orchel.catalog.g1.ownData
import com.orchel.catalog.g1.reportsExact
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * one-layout-engine: a styled region laid out from the screen's data by the canvas's engine. A region is
 * the styled containers (Row, Column, Box, List, a looked control's box) that hold one another directly:
 * the outermost ([RegionPolicy] at a root node) writes the whole tree as records and lays it out in one
 * native call; every container then measures each child once, at the frame computed, and places it there.
 * A text is measured by the platform's text measurer outside the pass ([WordsMeasurer]); a part that
 * draws itself answers from its own data ([SizeHook]); only a part with neither is asked through the
 * framework's intrinsics, which may be asked any number of times. Edges are rounded once, from exact
 * px across the region, so nothing drifts at a fractional density.
 */

/** What a part of a region is to the engine. */
enum class NodeKind { CONTAINER, TEXT, BOX, OPAQUE }

/** A text's own measure in dp at [maxWidth] (infinite: on one line; [least]: its longest word): width, height, first baseline. */
fun interface WordsMeasurer {
    fun at(maxWidth: Float, least: Boolean): FloatArray
}

/**
 * A drawer's size from its own data, in dp, for the room it is offered ([room] infinite: as wide as it
 * wants; [least]: as narrow as it can be): width, height and, optionally, its first baseline from the top.
 * Every drawer the engine cannot size from the screen's data says it ([sizesItself]); the engine never
 * measures a view of it before placing it.
 */
fun interface SizeHook {
    fun size(room: Float, least: Boolean): FloatArray
}

/** One part of a region: what it says, and the frame the engine gave it (dp in its parent, unrounded; px). */
class RegionNode(val type: String) {
    var parent: RegionNode? = null
    var kind = NodeKind.OPAQUE
    var axis = StackAxis.COLUMN
    var box = BoxSpec()
    var child = ChildBox.NONE
    var children: List<RegionNode> = emptyList()
    var words: WordsMeasurer? = null
    var hook: SizeHook? = null
    var baseline = Float.NaN

    /** Its drawer fills the width it is given ([fillRoom]): with no width of its own it fills its place. */
    var fillsRoom = false

    /**
     * It refuses intrinsics (a pager, a lazy list, BoxWithConstraints subcompose): its height is what it measured
     * at [realAt] dp wide when last drawn, the region laid out again once it is known ([realH], dp; NaN until then).
     */
    internal var refused = false
    internal var realH = Float.NaN
    internal var realAt = Float.NaN

    /** Left and top in the parent, width and height, in dp, unrounded. */
    val f = FloatArray(4)

    /** The same in px, rounded once from the region's exact edges. */
    val px = IntArray(4)
    internal var absX = 0f
    internal var absY = 0f
    /** Its left edge in whole px in the region (right to left, its right edge rounded less its width). */
    internal var absL = 0
    internal var asks: IntrinsicMeasurable? = null
    internal var invalidate: (() -> Unit)? = null
    internal var changed = false

    fun root(): RegionNode = parent?.root() ?: this

    fun dirty() {
        root().invalidate?.invoke()
    }

    /** What this part says now; the region is laid out again only where it says something else. */
    fun says(kind: NodeKind, axis: StackAxis, box: BoxSpec, child: ChildBox) {
        if (this.kind == kind && this.axis == axis && this.box == box && this.child == child) return
        this.kind = kind
        this.axis = axis
        this.box = box
        this.child = child
        dirty()
    }
}

/** The node the parent region made for the component being drawn, or null outside one. */
val LocalRegionNode = compositionLocalOf<RegionNode?> { null }

/** What the engine counts, for the tests that hold it to one call per region and one measure per child. */
object RegionStats {
    @JvmField var computes = 0
    @JvmField var childMeasures = 0
    @JvmField var asked = 0
    @JvmField var hooked = 0
    @JvmField var texts = 0

    /**
     * layout-inputs: every region's parts, each before its children, and what each gave the engine (its record, [LayoutEngine.STRIDE]
     * floats), handed over each time a region is laid out; set by LayoutConformanceJvmTest alone.
     */
    @JvmField var inputs: ((List<RegionNode>, List<FloatArray>) -> Unit)? = null

    fun reset() {
        computes = 0; childMeasures = 0; asked = 0; hooked = 0; texts = 0
    }
}

/** A part of a region: its node as its parent data, the frame the engine gives it read back by the render map's tests. */
fun Modifier.regionChild(node: RegionNode): Modifier = this then RegionChildElement(node)

private data class RegionChildElement(val node: RegionNode) : ModifierNodeElement<RegionChildNode>() {
    override fun create() = RegionChildNode(node)
    override fun update(node: RegionChildNode) {
        node.part = this.node
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "regionChild"
    }
}

private class RegionChildNode(var part: RegionNode) : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any {
        part.fillsRoom = parentData.fillsRoom()
        return keepExact(parentData, part)!!
    }
}

/**
 * A drawer that fills the width it is given (`fillMaxWidth`), said to its region: with no width of its
 * own it fills its place (across a column, the rest of a row), as it fills any other parent.
 */
fun Modifier.fillRoom(): Modifier = this.then(FillsRoomElement).fillMaxWidth()

private val FILLS = ChildBox(null, true, false)

private object FillsRoomElement : ModifierNodeElement<FillsRoomNode>() {
    override fun create() = FillsRoomNode()
    override fun update(node: FillsRoomNode) = Unit
    override fun hashCode() = 7
    override fun equals(other: Any?) = other === this
    override fun InspectorInfo.inspectableProperties() {
        name = "fillRoom"
    }
}

private class FillsRoomNode : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any? =
        keepExact(parentData, (parentData.ownData() as? OwnSize)?.copy(fills = true) ?: FillsRoom)
}

/**
 * A drawer's [hook], said for the node its region made for it (a component of [type] drawn in a styled
 * region); nothing outside one.
 */
@Composable
fun sizesItself(type: String, hook: SizeHook) {
    val node = LocalRegionNode.current?.takeIf { it.type == type } ?: return
    SideEffect {
        if (node.hook !== hook) {
            node.hook = hook
            node.dirty()
        }
    }
}

/** Lets the region ask a container to measure again (its children's frames moved, its own size did not). */
private data class RegionElement(val node: RegionNode) : ModifierNodeElement<RegionModifier>() {
    override fun create() = RegionModifier(node)
    override fun update(node: RegionModifier) {
        node.region = this.node
        this.node.invalidate = node::again
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "region"
    }
}

private class RegionModifier(var region: RegionNode) : Modifier.Node(), LayoutModifierNode {
    fun again() {
        if (isAttached) invalidateMeasurement()
    }
    override fun onAttach() {
        region.invalidate = ::again
    }
    override fun onDetach() {
        region.invalidate = null
    }
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) { p.place(0, 0) }
    }
}

/**
 * A styled container: [node] (its parent region's node for it, else its own region's root), its children
 * in [content]. A child that is not a node of its own (a looked control's words, a glyph) is a part the
 * engine asks, with the [ChildBox] its `autoChild` says.
 */
@Composable
internal fun RegionLayout(node: RegionNode, axis: StackAxis, box: BoxSpec, modifier: Modifier, content: @Composable () -> Unit) {
    SideEffect { node.says(NodeKind.CONTAINER, axis, box, node.child) }
    val exact = remember { ExactSize() }
    val policy = remember(node) { RegionPolicy(node, exact) }
    // Below, only a child the container draws as a node of this region (StyledChildren) is one.
    // A container that fills its width says so to the region holding it, as a drawer's [fillRoom] does.
    val fills = if (box.width == StyleLength.Fill) Modifier.then(FillsRoomElement) else Modifier
    Layout({ CompositionLocalProvider(LocalRegionNode provides null, content) }, modifier.then(fills).reportsExact(exact).then(RegionElement(node)), policy)
}

/** Set while a region's containers hand up their children (an intrinsic may be asked any number of times in a pass). */
private var collecting = false

private class RegionPolicy(private val node: RegionNode, private val own: ExactSize) : MeasurePolicy {
    private val engine by lazy { RegionEngine(node) }
    private val parts = ArrayList<RegionNode>()

    private val isRoot get() = node.parent == null || node.parent?.children?.none { it === node } == true

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val root = isRoot
        if (root) {
            node.parent = null
            collect(measurables)
            engine.layOut(constraints, density, layoutDirection)
            if (RegionEngine.DEBUG) System.err.println("orchel-layout: region ${node.type} in $constraints -> ${node.px.toList()} children ${node.children.map { "${it.type}${it.px.toList()}" }}")
            own.width = exactOrMeasured(constraints.constrainW(node.px[2]), node.f[2] * density)
            own.height = exactOrMeasured(constraints.constrainH(node.px[3]), node.f[3] * density)
        } else {
            adopt(measurables)
        }
        var again = false
        val placed = measurables.mapIndexed { i, m ->
            val c = node.children[i]
            RegionStats.childMeasures++
            val w = c.px[2].coerceAtMost(MOST_PX)
            if (c.refused) {
                // Its own height at its width, said to the region for its next layout where it differs.
                val p = m.measure(Constraints(w, w, 0, Constraints.Infinity))
                val h = dpOf(p.height, density)
                if (c.realAt != c.f[2] || kotlin.math.abs(h - (c.realH.takeIf { !it.isNaN() } ?: -1f)) > 0.01f) {
                    again = c.realH.isNaN() || kotlin.math.abs(p.height - c.px[3]) > 0
                    c.realH = h
                    c.realAt = c.f[2]
                }
                c to p
            } else {
                c to m.measure(exactly(w, c.px[3]))
            }
        }
        val w = if (root) constraints.constrainW(node.px[2]) else constraints.maxWidth.takeIf { it != Constraints.Infinity } ?: node.px[2]
        val h = if (root) constraints.constrainH(node.px[3]) else constraints.maxHeight.takeIf { it != Constraints.Infinity } ?: node.px[3]
        // The engine mirrors a right-to-left row itself, so frames are placed as they are.
        return layout(w, h) {
            for ((c, p) in placed) p.place(c.px[0], c.px[1])
            if (again) node.dirty()
        }
    }

    private fun Constraints.constrainW(v: Int) = v.coerceIn(minWidth, maxWidth)
    private fun Constraints.constrainH(v: Int) = v.coerceIn(minHeight, maxHeight)

    /** This container's children as nodes: a child's own, or a part of this container's that the engine asks. */
    private fun adopt(measurables: List<IntrinsicMeasurable>) {
        var same = measurables.size == node.children.size
        val kids = ArrayList<RegionNode>(measurables.size)
        measurables.forEachIndexed { i, m ->
            val data = m.parentData.ownData()
            val c = data as? RegionNode ?: (parts.getOrNull(i) ?: RegionNode("part").also { parts += it }).also { p ->
                p.kind = NodeKind.OPAQUE
                // A drawer's part that fills what it is given ([fillRoom]) fills its place, as a node of its own does.
                p.child = data as? ChildBox ?: if (m.parentData.fillsRoom()) FILLS else ChildBox.NONE
            }
            c.parent = node
            if (c.kind != NodeKind.CONTAINER) c.asks = m
            if (same && node.children[i] !== c) same = false
            kids += c
        }
        if (!same) node.children = kids
    }

    /** Hands each container's children up, down the whole region (through the intrinsics, which may be asked). */
    private fun collect(measurables: List<IntrinsicMeasurable>) {
        val before = collecting
        collecting = true
        try {
            adopt(measurables)
            for ((i, m) in measurables.withIndex()) if (node.children[i].kind == NodeKind.CONTAINER) m.minIntrinsicWidth(0)
        } finally {
            collecting = before
        }
    }

    private fun IntrinsicMeasureScope.ask(measurables: List<IntrinsicMeasurable>, w: Float, h: Float, width: Boolean, least: Boolean = false): Int {
        if (collecting && !isRoot) {
            collect(measurables)
            return 0
        }
        val was = collecting
        collecting = false
        try {
            collect(measurables)
            // An intrinsic height is the height at exactly the width asked (Compose's contract), so the region is that wide.
            // Its least width is its content's least: every part asked at its least width (CSS's min-content), never at no room.
            engine.leastWidths = least
            try {
                engine.run(w, h, density, layoutDirection, null, atWidth = !width && !w.isNaN())
            } finally {
                engine.leastWidths = false
            }
            val exact = (if (width) engine.out.get(2) else engine.out.get(3)) * density
            // Its exact size said beside the px, for a region holding it (read just after the ask).
            if (width) own.width = exact else own.height = exact
            return ceil(exact - 0.001f).toInt()
        } finally {
            collecting = was
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ask(measurables, Float.NaN, Float.NaN, true, least = true)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ask(measurables, Float.NaN, Float.NaN, true)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = ask(measurables, if (width == Constraints.Infinity) Float.NaN else width / density, Float.NaN, false)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = ask(measurables, if (width == Constraints.Infinity) Float.NaN else width / density, Float.NaN, false)
}

/**
 * Writes a region's tree as the engine's records (open-pencil's `layout/node.ts`, `leaf.ts` and
 * `axis-sizing.ts` over the style keys: the same records the canvas writes for the same frame) and reads
 * its frames back.
 */
class RegionEngine(private val root: RegionNode) : LayoutEngine.Measurer {
    private val order = ArrayList<RegionNode>()
    private var recordBytes: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var records: FloatBuffer = recordBytes.asFloatBuffer()
    private var outBytes: ByteBuffer = ByteBuffer.allocateDirect(0)
    var out: FloatBuffer = outBytes.asFloatBuffer()
        private set
    private val trackBytes: ByteBuffer = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).apply { asFloatBuffer().put(floatArrayOf(AUTO, 0f, PERCENT, 1f)) }
    private var density = 1f
    private val r = FloatArray(LayoutEngine.STRIDE)
    private val indices = java.util.IdentityHashMap<RegionNode, Int>()
    private var rootWide = false
    private var rootTall = false
    private var atWidth = false
    private var rootLeastW = false
    private var rootLeastH = false

    private fun rootLeast(width: Boolean) = if (width) rootLeastW else rootLeastH

    /** Lays the region out in [c] and rounds every frame to px once, asking a container whose children moved to measure again. */
    fun layOut(c: Constraints, density: Float, direction: LayoutDirection) {
        run(if (c.maxWidth == Constraints.Infinity) Float.NaN else c.maxWidth / density, if (c.maxHeight == Constraints.Infinity) Float.NaN else c.maxHeight / density, density, direction, c)
        RegionStats.computes++
        RegionStats.inputs?.invoke(order.toList(), order.indices.map { i -> FloatArray(LayoutEngine.STRIDE) { records.get(i * LayoutEngine.STRIDE + it) } })
        var rootW = 0f
        var rootPx = 0
        for (i in order.indices) {
            val n = order[i]
            for (k in 0 until 4) n.f[k] = out.get(i * 4 + k)
            val p = if (i == 0) null else n.parent
            val x = (p?.absX ?: 0f) + (if (p == null) 0f else n.f[0] * density)
            val y = (p?.absY ?: 0f) + (if (p == null) 0f else n.f[1] * density)
            n.absX = x
            n.absY = y
            // A part's edges at its exact place in the region, its size its own (equal parts stay equal); words never narrower than they measured.
            val w = n.f[2] * density
            // The region itself is rounded up too, as its ask was: a hugging region never cuts its last part's px.
            val measured = i == 0 || n.kind == NodeKind.TEXT || n.kind == NodeKind.OPAQUE
            val wide = if (measured) ceil(w - 0.01f).toInt() else w.roundToInt()
            if (i == 0) {
                rootW = w
                rootPx = wide
            }
            // Right to left a part's start edge is its right one: its distance from the region's right edge rounded as
            // a left-to-right part's from the left, its width growing leftward, so the drawing mirrors px for px.
            val absL = if (direction == LayoutDirection.Rtl) rootPx - (rootW - x - w).roundToInt() - wide else x.roundToInt()
            n.absL = absL
            val l = absL - (p?.absL ?: 0)
            val t = y.roundToInt() - (p?.absY?.roundToInt() ?: 0)
            val tall = if (measured) ceil(n.f[3] * density - 0.01f).toInt() else (n.f[3] * density).roundToInt()
            if (n.px[2] != wide || n.px[3] != tall || n.px[0] != l || n.px[1] != t) p?.changed = true
            n.px[0] = l
            n.px[1] = t
            n.px[2] = max(wide, 0)
            n.px[3] = max(tall, 0)
        }
        for (i in order.indices) {
            val n = order[i]
            if (n.changed) {
                n.changed = false
                if (i > 0) n.invalidate?.invoke()
            }
        }
    }

    /** Every part asked at its least width while set: the region's own least width is being found. */
    var leastWidths = false

    /** Writes the tree under [root] and lays it out in [w] by [h] dp (NaN: as large as it wants). */
    fun run(w: Float, h: Float, density: Float, direction: LayoutDirection, c: Constraints?, atWidth: Boolean = false) {
        this.density = density
        this.atWidth = atWidth
        order.clear()
        collectNodes(root)
        val floats = order.size * LayoutEngine.STRIDE
        if (records.capacity() < floats) {
            recordBytes = ByteBuffer.allocateDirect(floats * 6).order(ByteOrder.nativeOrder())
            records = recordBytes.asFloatBuffer()
            outBytes = ByteBuffer.allocateDirect(order.size * 24).order(ByteOrder.nativeOrder())
            out = outBytes.asFloatBuffer()
        }
        indices.clear()
        for (i in order.indices) indices[order[i]] = i
        for (i in order.indices) {
            record(order[i], i, direction, w, h, c)
            records.put(i * LayoutEngine.STRIDE, r)
        }
        LayoutEngine.layOut(recordBytes, order.size, trackBytes, 2, w, h, this, outBytes)
        // larger-text: a row that gave up room may leave a row inside it short: once more for each that is.
        var passes = 0
        while (passes++ < SHARINGS && shareShortRows()) LayoutEngine.layOut(recordBytes, order.size, trackBytes, 2, w, h, this, outBytes)
    }

    /**
     * A row short of room for its words (a larger text size, longer words than drawn) shares what its
     * words were given the way the SDKs always have: the widest gives first, down to the next widest,
     * then both, and none under its longest word while there is room for those (CSS shrinks each by its
     * width instead, which wraps a short time beside a long title). The words' widths are written and the
     * region laid out again; a region with no such row is laid out once. True when one was written anew.
     */
    private fun shareShortRows(): Boolean {
        var changed = false
        for (p in order) {
            if (p.kind != NodeKind.CONTAINER || p.axis != StackAxis.ROW || p.box.wrap) continue
            val words = p.children.filter { it.child.grow == null && !it.child.fillWidth && it.box.width == null && (it.kind == NodeKind.TEXT || it.kind == NodeKind.OPAQUE) }
            // larger-text: a growing child gives way first, down to its longest word; from there the words beside it give.
            val growers = p.children.filter { it.child.grow != null && it.box.width == null && it.holdsWords() && !it.fillsRoom && !it.scrolls() }
            if (words.isEmpty() && growers.isEmpty()) continue
            val at = IntArray(words.size) { indices[words[it]]!! }
            // The row's room for them: its inner width less its gaps and its other children.
            val pi = indices[p]!!
            val pad = p.box.padding
            val others = p.children.filter { c -> words.none { it === c } && growers.none { it === c } }.sumOf { out.get(indices[it]!! * 4 + 2).toDouble() }.toFloat()
            val whole = out.get(pi * 4 + 2) - pad.left - pad.right - max(0f, p.box.gap) * (p.children.size - 1) - others
            val floors = FloatArray(growers.size) { leastOf(growers[it]) }
            val room = whole - floors.sum()
            val most = FloatArray(words.size) { unpackWidth(measure(at[it], Float.NaN, Float.NaN, Float.POSITIVE_INFINITY, 2, Float.NaN, 2)) }
            if (room >= most.sum() - 0.5f && growers.indices.none { out.get(indices[growers[it]]!! * 4 + 2) < floors[it] - 0.5f }) continue
            fun leastAt(): FloatArray = FloatArray(words.size) { min(most[it], unpackWidth(measure(at[it], Float.NaN, Float.NaN, 0f, 1, Float.NaN, 2))) }
            val least = leastAt()
            val grown = floors.copyOf()
            val widths = if (least.sum() + floors.sum() > whole + 0.5f) {
                // No longest word fits: each takes its longest word's width at one text size between the usual and
                // the person's, so the words draw smaller together and stay whole (WordsFit draws each at it).
                fun floorsAt() = FloatArray(growers.size) { leastOf(growers[it]) }
                val usual = LeastWords.at(WordsSize.USUAL) { leastAt() + floorsAt() }
                val person = LeastWords.at(WordsSize.PERSON) { leastAt() + floorsAt() }
                val room = max(0f, whole)
                val step = if (usual.sum() >= room) 0f else ((room - usual.sum()) / (person.sum() - usual.sum()).coerceAtLeast(0.01f)).coerceAtMost(1f)
                val part = if (usual.sum() > room) room / usual.sum() else 1f
                for (k in growers.indices) (words.size + k).let { grown[k] = (usual[it] + step * (person[it] - usual[it])) * part }
                FloatArray(words.size) { (usual[it] + step * (person[it] - usual[it])) * part }
            } else {
                // The widest gives first, down to the next widest, then both, none under its longest word.
                fun total(level: Float) = (words.indices).sumOf { max(least[it], min(most[it], level)).toDouble() }.toFloat()
                var lo = 0f
                var hi = most.maxOrNull() ?: 0f
                repeat(40) { val mid = (lo + hi) / 2f; if (total(mid) > room) hi = mid else lo = mid }
                FloatArray(words.size) { max(least[it], min(most[it], lo)) }
            }
            for (k in words.indices) {
                val base = at[k] * LayoutEngine.STRIDE
                if (records.get(base + WIDTH + 1) != LENGTH || abs(records.get(base + WIDTH) - widths[k]) > 0.25f) changed = true
                records.put(base + WIDTH, widths[k])
                records.put(base + WIDTH + 1, LENGTH)
                records.put(base + MIN_W, 0f)
                records.put(base + MIN_W + 1, LENGTH)
                records.put(base + SHRINK, 0f)
            }
            for (k in growers.indices) {
                val base = indices[growers[k]]!! * LayoutEngine.STRIDE
                val least = max(1f, grown[k])
                if (records.get(base + MIN_W + 1) != LENGTH || abs(records.get(base + MIN_W) - least) > 0.25f) changed = true
                records.put(base + MIN_W, least)
                records.put(base + MIN_W + 1, LENGTH)
            }
        }
        return changed
    }

    /** Whether a part is a row that scrolls: its line keeps its own width and it needs none of it. */
    private fun RegionNode.scrolls() = children.any { it.child.fromContent }

    /** The least width a part's words take: a text's longest word, a row's parts beside one another, a column's or box's widest. */
    private fun leastOf(n: RegionNode): Float {
        (n.box.width as? StyleLength.Fixed)?.let { return it.dp }
        if (n.scrolls()) return n.box.minWidth
        if (n.kind != NodeKind.CONTAINER) return unpackWidth(measure(indices[n]!!, Float.NaN, Float.NaN, 0f, 1, Float.NaN, 2))
        val across = n.children.map(::leastOf)
        val row = n.axis == StackAxis.ROW && !n.box.wrap
        val held = if (row) across.sum() + max(0f, n.box.gap) * max(0, across.size - 1) else across.maxOrNull() ?: 0f
        return max(n.box.minWidth, held + n.box.padding.left + n.box.padding.right)
    }

    private fun unpackWidth(packed: Long): Float = Float.fromBits((packed ushr 32).toInt())

    private fun collectNodes(n: RegionNode) {
        order += n
        if (n.kind == NodeKind.CONTAINER) for (c in n.children) collectNodes(c)
    }

    /** Whether a container has a size of its own on an axis before its content (open-pencil's `layoutSizing` other than HUG). */
    private fun sized(n: RegionNode, width: Boolean): Boolean {
        // layout-clamp: a ratio gives the axis that follows a size of its own once the other has one.
        if (n.box.aspect != null && (if (width) n.box.width else n.box.height) == null && ownSized(n, !width)) return true
        return ownSized(n, width)
    }

    private fun ownSized(n: RegionNode, width: Boolean): Boolean {
        val spec = if (width) n.box.width else n.box.height
        if (spec != null) return true
        if (n === root) return if (width) rootWide else rootTall
        val p = n.parent ?: return false
        return n.child.grow != null && p.axis == (if (width) StackAxis.ROW else StackAxis.COLUMN)
    }

    private fun length(at: Int, v: Float) {
        r[at] = v
        r[at + 1] = LENGTH
    }

    private fun percent(at: Int) {
        r[at] = 1f
        r[at + 1] = PERCENT
    }

    private fun record(n: RegionNode, index: Int, direction: LayoutDirection, availW: Float, availH: Float, c: Constraints?) {
        r.fill(0f)
        r.fill(Float.NaN, INSET, INSET + 4)
        r[RATIO] = Float.NaN
        r[BASELINE] = Float.NaN
        r[COLUMN + 1] = 1f
        r[ROW + 1] = 1f
        val b = n.box
        val p = n.parent.takeIf { index > 0 }
        r[PARENT] = if (p == null) -1f else indices.getValue(p).toFloat()
        val rtl = direction == LayoutDirection.Rtl
        r[DIRECTION] = if (rtl) 1f else 0f
        r[FLEX_DIRECTION] = 1f
        r[ALIGN_CONTENT] = 1f
        length(MIN_W, b.minWidth)
        length(MIN_H, b.minHeight)
        b.maxWidth?.let { length(MAX_W, it) }
        b.maxHeight?.let { length(MAX_H, it) }
        if (b.aspect != null) r[RATIO] = b.aspect
        (b.width as? StyleLength.Fixed)?.dp?.let { length(WIDTH, it) }
        (b.height as? StyleLength.Fixed)?.dp?.let { length(HEIGHT, it) }
        if (p == null) {
            // The region's own box in what it is offered: exact constraints are its size, a fill the bounded offer.
            // A drawer's own box that hugs, holding a part that fills its width, takes the bound it is offered (as the
            // canvas stretches the frame a filling child is drawn in); a styled container says its width itself.
            val fillsBound = c != null && !availW.isNaN() && n.type == "box" && n.children.any { it.child.fillWidth || (it.kind == NodeKind.CONTAINER && it.box.width == StyleLength.Fill) }
            val fixedW = c?.hasFixedWidth == true || atWidth || fillsBound
            rootWide = b.width != null || fixedW
            rootTall = b.height != null || c?.hasFixedHeight == true
            rootLeastW = (c?.minWidth ?: 0) > 0
            rootLeastH = (c?.minHeight ?: 0) > 0
            if (fixedW || (b.width == StyleLength.Fill && !availW.isNaN())) {
                length(WIDTH, if (fixedW) availW else min(availW, b.maxWidth ?: availW))
                r[MAX_W + 1] = 0f
            } else if (c != null) {
                if (c.minWidth > 0) length(MIN_W, max(b.minWidth, c.minWidth / density))
                if (!availW.isNaN()) length(MAX_W, min(b.maxWidth ?: availW, availW))
            }
            if (c?.hasFixedHeight == true || (b.height == StyleLength.Fill && !availH.isNaN())) {
                length(HEIGHT, if (c?.hasFixedHeight == true) availH else min(availH, b.maxHeight ?: availH))
                r[MAX_H + 1] = 0f
            } else if (c != null) {
                if (c.minHeight > 0) length(MIN_H, max(b.minHeight, c.minHeight / density))
                if (!availH.isNaN()) length(MAX_H, min(b.maxHeight ?: availH, availH))
            }
        } else {
            inParent(n, p)
        }
        when (n.kind) {
            NodeKind.CONTAINER -> {
                val pad = b.padding
                r[PADDING] = if (rtl) pad.right else pad.left
                r[PADDING + 1] = pad.top
                r[PADDING + 2] = if (rtl) pad.left else pad.right
                r[PADDING + 3] = pad.bottom
                if (b.clip) r[OVERFLOW] = 2f
                if (n.axis == StackAxis.STACK) {
                    r[DISPLAY] = 1f
                    // box-baseline: the canvas lays a Box's layers out apart, so a row aligned by baseline finds none in it.
                    r[BASELINE] = Float.NEGATIVE_INFINITY
                    r[JUSTIFY_ITEMS] = justify(b.justify)
                    r[ALIGN_ITEMS] = align(b.align)
                    r[TEMPLATE_COLUMNS] = if (sized(n, true)) 1f else 0f
                    r[TEMPLATE_COLUMNS + 1] = 1f
                    r[TEMPLATE_ROWS] = if (sized(n, false)) 1f else 0f
                    r[TEMPLATE_ROWS + 1] = 1f
                } else {
                    val row = n.axis == StackAxis.ROW
                    r[FLEX_DIRECTION] = if (row) 0f else 1f
                    r[WRAP] = if (row && b.wrap) 1f else 0f
                    r[JUSTIFY] = justify(b.justify)
                    r[ALIGN_ITEMS] = align(b.align)
                    if (b.wrap) r[ALIGN_CONTENT] = when (b.align) { CrossAlign.CENTER -> 2f; CrossAlign.END -> 3f; else -> 1f }
                    val cross = if (b.wrap) b.lineGap ?: b.gap else 0f
                    // A negative gap is none in CSS (open-pencil: the siblings' negative trailing margins).
                    r[COLUMN_GAP] = max(0f, if (row) b.gap else cross)
                    r[ROW_GAP] = max(0f, if (row) cross else b.gap)
                }
            }
            NodeKind.TEXT, NodeKind.OPAQUE -> {
                r[MEASURED] = 1f
                r[BASELINE] = if (aligned(n)) n.baseline else Float.NaN
            }
            NodeKind.BOX -> Unit
        }
    }

    /** Whether a leaf sits in a row aligned by baseline (its own or an ancestor's first child's). */
    private fun aligned(n: RegionNode): Boolean {
        var c = n
        var p = n.parent
        while (p != null) {
            if (p.axis == StackAxis.ROW && c.child.alignSelf == null && p.box.align == CrossAlign.BASELINE) return true
            c = p
            p = p.parent
        }
        return false
    }

    private fun inParent(n: RegionNode, p: RegionNode) {
        val b = n.box
        // A drawer that fills what it is given, with no width of its own, fills its place.
        val child = if (n.fillsRoom && b.width == null && !n.child.fillWidth) ChildBox(n.child.grow, true, n.child.fillHeight, n.child.maxWidth, n.child.maxHeight, n.child.alignSelf, n.child.padding, n.child.fixedWidth, n.child.minWidth, n.child.minHeight) else n.child
        if (p.axis == StackAxis.STACK) {
            r[COLUMN] = 1f
            r[ROW] = 1f
            r[JUSTIFY_SELF] = justify(p.box.justify)
            r[ALIGN_SELF] = align(child.alignSelf ?: p.box.align)
            if (child.fillWidth) { if (b.maxWidth == null) r[JUSTIFY_SELF] = 4f else percent(WIDTH) }
            if (child.fillHeight) { if (b.maxHeight == null) r[ALIGN_SELF] = 4f else percent(HEIGHT) }
            inRoom(n)
            return
        }
        val row = p.axis == StackAxis.ROW
        val fillsMain = if (row) child.fillWidth else child.fillHeight
        val fillsCross = if (row) child.fillHeight else child.fillWidth
        val grow = child.grow ?: if (fillsMain) 1f else null
        // compile-fill (`fillKept`): a child filling an axis of a box that hugs it keeps the length it was drawn
        // at as its least, so the box hugs at least that, as the Canvas stretched it.
        if (child.fillWidth) child.minWidth?.let { r[MIN_W] = max(r[MIN_W], it); r[MIN_W + 1] = 1f }
        if (child.fillHeight) child.minHeight?.let { r[MIN_H] = max(r[MIN_H], it); r[MIN_H + 1] = 1f }
        if (grow != null && !sized(p, row) && p === root && rootLeast(row)) {
            // design-run-fixes: a box that hugs in a slot (a Scaffold's body, at least the slot's length) shares what
            // its children leave of the slot with a growing child, which never holds less than its content.
            r[GROW] = grow
        } else if (grow != null && sized(p, row)) {
            r[GROW] = grow
            r[SHRINK] = 1f
            // A part drawn by its drawer keeps its own padding beside its share (the canvas's zero basis on a padded
            // frame); a container's padding is in its record already, unless a line inside it holds it (a scrolling row's).
            val pad = if (n.kind == NodeKind.CONTAINER && b.padding != Edges.ZERO) 0f else child.padding.let { if (row) it.left + it.right else it.top + it.bottom }
            when {
                child.fromContent -> Unit
                // layout-inputs: a part that holds nothing and keeps a ratio grows from the length the ratio gives it and never shrinks, as on the canvas.
                b.aspect != null && b.padding == Edges.ZERO && (n.kind == NodeKind.BOX || n.kind == NodeKind.CONTAINER && n.children.isEmpty()) -> r[SHRINK] = 0f
                else -> length(BASIS, pad)
            }
            val at = if (row) MIN_W else MIN_H
            r[at] = max(r[at], max(1f, pad))
            r[(if (row) WIDTH else HEIGHT) + 1] = 0f
        }
        child.alignSelf?.let { r[ALIGN_SELF] = align(it) }
        if (!row) inRoom(n)
        if (fillsCross) {
            val least = if (row) MIN_H else MIN_W
            r[least] = max(r[least], 1f)
            val cap = if (row) b.maxHeight else b.maxWidth
            // layout-inputs: at the start by its own `alignSelf` where the canvas gives its parent no size across.
            val at = child.alignSelf ?: p.box.align
            if (cap != null && at != CrossAlign.START && at != CrossAlign.BASELINE && sized(p, !row)) {
                percent(if (row) HEIGHT else WIDTH)
                r[ALIGN_SELF] = align(at)
            } else {
                r[ALIGN_SELF] = 4f
            }
        }
        // The platform's words, wider than drawn: a row short of room shares it (CSS shrinking, none under its longest word). Where they fit nothing changes.
        // A growing child where the row's width is not known (it hugs up to a maximum) shares it the same way.
        if (row && !p.box.wrap && (grow == null || !sized(p, row)) && b.width == null && n.holdsWords()) {
            r[SHRINK] = 1f
            if (b.minWidth == 0f) r[MIN_W + 1] = 0f
        }
    }

    /**
     * larger-text: words that hug in a column or a box are never wider than it, however large the person's text: a
     * row that hugs is short of room there and shares it. Where they fit nothing changes.
     */
    private fun inRoom(n: RegionNode) {
        if (n.kind == NodeKind.CONTAINER && n.box.width == null && n.box.maxWidth == null && n.holdsWords()) percent(MAX_W)
    }

    private fun RegionNode.holdsWords(): Boolean = kind == NodeKind.TEXT || kind == NodeKind.OPAQUE || (kind == NodeKind.CONTAINER && box.width == null && children.any { it.holdsWords() })

    private fun justify(j: Justify) = when (j) { Justify.START -> 1f; Justify.CENTER -> 2f; Justify.END -> 3f; Justify.BETWEEN -> 5f }
    private fun align(a: CrossAlign) = when (a) { CrossAlign.START -> 1f; CrossAlign.CENTER -> 2f; CrossAlign.END -> 3f; CrossAlign.BASELINE -> 5f }

    override fun measure(index: Int, knownW: Float, knownH: Float, w: Float, wKind: Int, h: Float, hKind: Int): Long {
        val n = order[index]
        val room = if (!knownW.isNaN()) knownW else if (wKind == 0 && !leastWidths) w else Float.POSITIVE_INFINITY
        val least = knownW.isNaN() && (wKind == 1 || leastWidths)
        val capped = min(room, n.box.maxWidth ?: room)
        val said = n.words?.also { RegionStats.texts++ }?.at(capped, least) ?: n.hook?.also { RegionStats.hooked++ }?.size(capped, least)
        if (said != null) {
            if (said.size > 2 && !said[2].isNaN()) n.baseline = said[2]
            return LayoutEngine.size(if (knownW.isNaN()) said[0] else knownW, if (knownH.isNaN()) said[1] else knownH)
        }
        val m = n.asks ?: return LayoutEngine.size(if (knownW.isNaN()) 0f else knownW, if (knownH.isNaN()) 0f else knownH)
        RegionStats.asked++
        return asks(n, m, n.type, knownW, knownH, room, least)
    }

    private fun asks(n: RegionNode, m: IntrinsicMeasurable, type: String, knownW: Float, knownH: Float, room: Float, least: Boolean): Long {
        val roomy = if (room.isFinite()) room else 0f
        // An intrinsic of a part that fills whatever it is given is unbounded, and a part that subcomposes (a
        // lazy list, a pager, BoxWithConstraints) refuses intrinsics: either takes the room, its height asked at it.
        fun sane(ask: () -> Int, or: Float, wide: Boolean): Float = try {
            val px = ask()
            // A part that says its exact size (a region, a looked control's exact column) is read at it (its px is that
            // rounded, a region's rounded up). Else a height is the simplest dp its px rounds from, and a width the whole
            // dp it rounds from or else its px (words rounded up, read back narrower, would fit smaller).
            val said = (m.parentData as? ExactData)?.size?.let { if (wide) it.width else it.height } ?: Float.NaN
            if (px >= UNBOUNDED) or else if (said.isFinite() && said <= px + 0.51f && said > px - 1f) said / density else if (wide) dpOf(px, density, whole = true) else dpOf(px, density)
        } catch (refused: RuntimeException) {
            if (DEBUG) System.err.println("orchel-layout: $type refused intrinsics: ${refused.message?.take(60)}")
            n.refused = true
            or
        }
        val width = if (!knownW.isNaN()) knownW else {
            val most = sane({ m.maxIntrinsicWidth(Constraints.Infinity) }, roomy, true)
            val fewest = { sane({ m.minIntrinsicWidth(Constraints.Infinity) }, most, true) }
            // Given less room than it can be narrow, a part draws in that room (a countdown smaller as one), as it is measured in it.
            if (least) min(most, fewest()) else if (room < most) min(room, max(room, min(most, fewest()))) else most
        }
        val height = if (!knownH.isNaN()) knownH else sane({ m.maxIntrinsicHeight(ceil(width * density - 0.01f).toInt().coerceAtLeast(0)) }, 0f, false).let {
            // A part that refused is as tall as it measured when last drawn at about this width.
            if (n.refused && !n.realH.isNaN() && kotlin.math.abs(n.realAt - width) < 0.5f) n.realH else it
        }
        if (DEBUG) System.err.println("orchel-layout: ask $type room=$room least=$least known=$knownW,$knownH -> $width x $height")
        return LayoutEngine.size(width, height)
    }

    internal companion object {
        val DEBUG = System.getProperty("orchel.layout.debug") != null
        /** Past this many px an intrinsic is a part filling an unbounded offer, not a size. */
        const val UNBOUNDED = 1 shl 20
        /** How deep rows short of room inside one another are shared. */
        const val SHARINGS = 4
        const val AUTO = 0f
        const val LENGTH = 1f
        const val PERCENT = 2f
        const val PARENT = 0
        const val DISPLAY = 1
        const val DIRECTION = 2
        const val OVERFLOW = 5
        const val FLEX_DIRECTION = 6
        const val WRAP = 7
        const val JUSTIFY = 8
        const val ALIGN_CONTENT = 9
        const val ALIGN_ITEMS = 10
        const val JUSTIFY_ITEMS = 11
        const val ALIGN_SELF = 12
        const val JUSTIFY_SELF = 13
        const val GROW = 14
        const val SHRINK = 15
        const val BASIS = 16
        const val WIDTH = 18
        const val HEIGHT = 20
        const val MIN_W = 22
        const val MIN_H = 24
        const val MAX_W = 26
        const val MAX_H = 28
        const val PADDING = 30
        const val INSET = 34
        const val COLUMN_GAP = 38
        const val ROW_GAP = 39
        const val RATIO = 40
        const val MEASURED = 41
        const val COLUMN = 42
        const val ROW = 44
        const val TEMPLATE_COLUMNS = 46
        const val TEMPLATE_ROWS = 48
        const val BASELINE = 54
    }
}

/**
 * A measure in whole px is a length Compose rounded (12 dp is 32 px at 2.625 px a dp): read back as the simplest
 * dp that rounds to it (12, not 12.19), so parts summed in a region add no px of their own, as the Canvas sums
 * them. At a density of whole px a dp nothing changes. A measured part is drawn at its length rounded up, never less.
 */
internal fun dpOf(px: Int, density: Float, whole: Boolean = false): Float {
    val raw = px / density
    for (step in if (whole) floatArrayOf(1f) else floatArrayOf(1f, 0.5f, 0.25f)) {
        val dp = (raw / step).roundToInt() * step
        if ((dp * density).roundToInt() == px) return dp
    }
    return raw
}

/** The largest edge a region gives a part, in px (Compose represents up to 2^18 with a small other side). */
private const val MOST_PX = (1 shl 18) - 1

/**
 * Exactly [width] by [height] pixels, as near as one `Constraints` holds: two very long sides do not fit
 * in one together, and asking for them throws, so the height gives way.
 */
internal fun exactly(width: Int, height: Int): Constraints = Constraints.fitPrioritizingWidth(width, width, height, height)
