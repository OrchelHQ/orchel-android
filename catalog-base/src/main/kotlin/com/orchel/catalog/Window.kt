package com.orchel.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowClasses
import com.orchel.core.state.WindowSize

/**
 * The window's size classes as a surface draws with them (window-size), set by the surface around its
 * components: what the host measured, or a host's override (the Studio's width switch, a test). Null
 * outside a surface; [currentWindowClasses] then measures the window itself.
 */
val LocalWindowClasses = compositionLocalOf<WindowClasses?> { null }

/**
 * The size classes of the window this composition is in: [LocalWindowClasses] when a surface set it,
 * else Material's V1 classes over the window's container size in dp (`LocalWindowInfo.containerSize`,
 * the window, not the display). Computed in composition, so a component reads the new classes in the
 * frame the window changes.
 */
@Composable
fun currentWindowClasses(): WindowClasses {
    LocalWindowClasses.current?.let { return it }
    return measuredWindowClasses()
}

/** Material's V1 classes over the window's container size, ignoring any override. */
@Composable
fun measuredWindowClasses(): WindowClasses {
    val size = LocalWindowInfo.current.containerSize
    if (size.width <= 0 || size.height <= 0) return WindowClasses.DEFAULT
    val density = LocalDensity.current.density
    return WindowSize.of(size.width / density, size.height / density)
}

/** The window's container width in dp (canonical-layouts: how a host shares it between panes); null before it is measured. */
@Composable
fun measuredWindowWidthDp(): Float? {
    val width = LocalWindowInfo.current.containerSize.width
    return if (width <= 0) null else width / LocalDensity.current.density
}

/** The width class this composition draws at; see [currentWindowClasses]. */
@Composable
fun currentWidthClass(): SizeClass = currentWindowClasses().width
