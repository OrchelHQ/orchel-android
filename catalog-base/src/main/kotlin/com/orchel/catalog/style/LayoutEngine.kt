package com.orchel.catalog.style

import java.io.File
import java.nio.ByteBuffer

/*
 * one-layout-engine: the canvas's own layout engine (open-pencil's Taffy fork at the commit the canvas
 * pins, layout-engine/PIN), reached through one JNI call per laid out tree. A tree is written as the
 * fork's fixed-size records ([RegionEngine]); a leaf it cannot size from its record (a text, a part
 * with a size hook or measured through the framework) is measured through [Measurer]. The library is
 * the app's own `liborchel_layout.so` on a device; on a JVM (the tests, the render worker) the one
 * built for that machine: `-Dorchel.layout.lib=<path>`, else the copy `:catalog-testing` carries.
 */
object LayoutEngine {
    /** Floats in one node's record (the fork's `field::STRIDE`). */
    const val STRIDE = 55

    /** Measures leaf [index]: each known size NaN when unknown, each available size with its kind (0 definite, 1 min-content, 2 max-content); returns [size]. */
    fun interface Measurer {
        fun measure(index: Int, knownW: Float, knownH: Float, w: Float, wKind: Int, h: Float, hKind: Int): Long
    }

    private val loaded: Unit by lazy { load() }

    /** Lays out [count] records (root first, parents before children) in [w] by [h] (NaN: max-content) and writes `count * 4` floats to [out]: left, top, width, height in the parent. */
    fun layOut(records: ByteBuffer, count: Int, tracks: ByteBuffer?, trackCount: Int, w: Float, h: Float, measure: Measurer?, out: ByteBuffer) {
        loaded
        compute(records, count, tracks, trackCount, w, h, measure, out)
    }

    @JvmStatic private external fun compute(records: ByteBuffer, count: Int, tracks: ByteBuffer?, trackCount: Int, w: Float, h: Float, measure: Measurer?, out: ByteBuffer)

    /** A width and height in one long, as the JNI glue reads a measure's answer. */
    fun size(w: Float, h: Float): Long = (w.toRawBits().toLong() shl 32) or (h.toRawBits().toLong() and 0xffffffffL)

    private fun load() {
        try {
            System.loadLibrary("orchel_layout")
        } catch (onDevice: UnsatisfiedLinkError) {
            // Only where the app has no library of its own, so on a device nothing names another.
            System.getProperty("orchel.layout.lib")?.takeIf { it.isNotEmpty() }?.let { return System.load(it) }
            // A JVM: the library built for this machine, from the test classpath (`:catalog-testing`).
            val os = System.getProperty("os.name").lowercase().let { if ("mac" in it) "darwin" else "linux" }
            val arch = System.getProperty("os.arch").let { if (it == "amd64" || it == "x86_64") "x86_64" else "aarch64" }
            val name = if (os == "darwin") "liborchel_layout.dylib" else "liborchel_layout.so"
            val bytes = LayoutEngine::class.java.getResourceAsStream("/orchel/layout/$os-$arch/$name")?.use { it.readBytes() } ?: throw onDevice
            val file = File.createTempFile("orchel_layout", name).apply { deleteOnExit(); writeBytes(bytes) }
            System.load(file.absolutePath)
        }
    }
}
