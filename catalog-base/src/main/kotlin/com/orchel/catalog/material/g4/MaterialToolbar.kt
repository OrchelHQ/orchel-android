package com.orchel.catalog.material.g4

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.ToolbarComponent
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Toolbar` (parts `container`, `children`): Material 3
 * Expressive's `HorizontalFloatingToolbar`, always expanded and in the content rather than over it
 * (no scroll behaviour, the recipe's elevation), in Material's own colours and height and the
 * recipe's shape. It holds the controls in a row, read as one group in order, scrolling sideways when
 * they do not fit at large font scales.
 */
internal object MaterialToolbar : ToolbarComponent() {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun A2uiComponentScope.DrawToolbar(children: List<A2uiComponentReference>, modifier: Modifier) {
        val container = recipe("Toolbar").part("container")
        val scope = this
        HorizontalFloatingToolbar(
            expanded = true,
            // No clip here: the toolbar's own shape clips its content, and a clip round it would cut off
            // the floating shadow it draws outside its bounds (renderer-parity, census S7).
            modifier = modifier.fillMaxWidth().semantics { isTraversalGroup = true },
            contentPadding = PaddingValues(vertical = container.paddingY),
            shape = container.shape,
            expandedShadowElevation = container.elevationLevel,
        ) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = container.paddingX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(container.gap),
            ) {
                for (child in children) key(child.id, child.baseDataPath) { scope.ChildRef(child) }
            }
        }
    }
}
