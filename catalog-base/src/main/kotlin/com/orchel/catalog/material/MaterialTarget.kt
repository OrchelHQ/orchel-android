package com.orchel.catalog.material

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import com.orchel.catalog.orchel.touchTarget

/**
 * Material's minimum interactive size round a Material control drawn smaller (a 40 dp icon button, a
 * 32 dp chip), laid out by the drawers' own [touchTarget] in place of Material's, so its node tells
 * where the control is drawn inside the 48 dp target (renderer-parity, "the same box"). The layout is
 * Material's: at least `LocalMinimumInteractiveComponentSize` each way, the control centred in it.
 * [content] gets the target's modifier, to put on the Material composable outside its own modifiers;
 * inside it Material's enforcement is off, so the target is not laid out twice. Use it round a
 * control with no interactive content of its own.
 */
@Composable
internal fun MaterialTarget(content: @Composable (target: Modifier) -> Unit) {
    val size: Dp = LocalMinimumInteractiveComponentSize.current
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        content(if (size.isSpecified) Modifier.touchTarget(size) else Modifier)
    }
}
