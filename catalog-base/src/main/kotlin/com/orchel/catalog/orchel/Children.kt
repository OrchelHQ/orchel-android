package com.orchel.catalog.orchel

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

/** A child by its reference: drawn once it is ready; nothing while it loads or if it failed. */
@Composable
internal fun A2uiComponentScope.Child(reference: A2uiComponentReference, modifier: Modifier = Modifier) =
    Draw(observeA2uiComponentState(reference), modifier)

/** A single child by id, in this component's data context (a Card's body, a Button's label). */
@Composable
internal fun A2uiComponentScope.Child(id: String, modifier: Modifier = Modifier) =
    Draw(observeA2uiComponentState(id), modifier)

@Composable
internal fun Draw(state: A2uiComponentState, modifier: Modifier) {
    if (state is A2uiComponentState.Success) A2uiComponent(state.component, modifier)
}

/** The child's own `weight`, when it has one and is ready. */
internal fun A2uiComponentState.weight(): Float? =
    (this as? A2uiComponentState.Success)?.component?.properties?.get(A2uiBasicCatalogV1.WeightProperty)?.toFloat()

/**
 * A2UI's accessibility attributes as Material's A2UI components apply them: a clickable control is
 * named by its label and its description becomes the click label; anything else is described by
 * its label and description together.
 */
internal fun Modifier.a2uiAccessibility(attributes: A2uiBasicCatalogV1.AccessibilityAttributes?, clickable: Boolean): Modifier {
    if (attributes == null) return this
    val label = attributes.label?.takeIf { it.isNotBlank() }
    val description = attributes.description?.takeIf { it.isNotBlank() }
    val spoken = if (clickable) label else listOfNotNull(label, description).joinToString(" - ").ifEmpty { null }
    return semantics {
        if (spoken != null) contentDescription = spoken
        if (clickable && description != null) onClick(label = description, action = null)
    }
}
