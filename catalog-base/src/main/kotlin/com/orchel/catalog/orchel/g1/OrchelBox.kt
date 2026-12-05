package com.orchel.catalog.orchel.g1

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.g1.BoxContract
import com.orchel.catalog.g1.BoxScrim
import com.orchel.catalog.g1.Layer

/** [com.orchel.catalog.orchel.OrchelPack]'s `Box` (parts `container`, `children`): foundation `Box` (Unstyled's `Stack` is the same), the later child on top; those over a scrimmed Image on its tone ([BoxScrim]). */
internal object OrchelBox : BoxContract() {
    @Composable
    override fun A2uiComponentScope.Draw(children: List<A2uiComponentReference>, alignment: Alignment, modifier: Modifier, scrim: BoxScrim?) {
        val scope = this
        Box(modifier, contentAlignment = alignment) {
            children.forEachIndexed { index, reference -> key(reference.id, reference.baseDataPath) { scrim.Layer(index) { scope.Child(reference) } } }
        }
    }
}
