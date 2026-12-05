package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.ToolbarComponent
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Toolbar` (parts `container`, `children`) on Compose
 * foundation: a pill hugging the controls in a row, read as one group in order, scrolling sideways
 * when they do not fit at large font scales.
 */
internal object OrchelToolbar : ToolbarComponent() {
    @Composable
    override fun A2uiComponentScope.DrawToolbar(children: List<A2uiComponentReference>, modifier: Modifier) {
        val container = recipe("Toolbar").part("container")
        val scope = this
        // A toolbar hugs its controls (design-foundations): a pill as wide as what it holds, on the
        // gutter, the controls at the recipe's gap; the row scrolls sideways when they do not fit.
        Row(modifier.fillMaxWidth().semantics { isTraversalGroup = true }.horizontalScroll(rememberScrollState())) {
            Row(
                Modifier.partSurface(container).heightIn(min = container.minHeight).padding(horizontal = container.paddingX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(container.gap),
            ) {
                for (child in children) key(child.id, child.baseDataPath) { scope.ChildRef(child) }
            }
        }
    }
}
