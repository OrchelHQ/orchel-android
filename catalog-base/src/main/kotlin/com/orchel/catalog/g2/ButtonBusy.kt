package com.orchel.catalog.g2

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha

/**
 * A busy Button's content (catalog-gaps), shared by every pack: the icon and label stay laid out, so
 * the button keeps its size, and stay in its semantics, so it keeps its name, but are not drawn; the
 * pack's [indicator] is drawn centred in their place. Not busy, the content is drawn as it is.
 */
@Composable
fun BusySwap(busy: Boolean, indicator: @Composable () -> Unit, content: @Composable () -> Unit) {
    if (!busy) return content()
    Box(contentAlignment = Alignment.Center, propagateMinConstraints = false) {
        Box(Modifier.alpha(0f)) { content() }
        indicator()
    }
}
