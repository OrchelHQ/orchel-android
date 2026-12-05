package com.orchel.catalog.material.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.SearchBarComponent
import com.orchel.catalog.g4.SearchBarModel
import com.orchel.catalog.g4.rememberEchoedTextState
import com.orchel.catalog.icons.OrchelIcons

/**
 * [com.orchel.catalog.Material3Pack]'s `SearchBar` (parts `container`, `icon`, `input`, `placeholder`,
 * `clear`): Material's `DockedSearchBar`, never expanded (results are the surface's own content),
 * with `SearchBarDefaults.InputField` on a text state that shows the bound value and writes what the
 * person types; the search icon, the placeholder (its name while empty), a 48 dp clear button
 * while filled, and the IME's search key raising `action`.
 */
internal object MaterialSearchBar : SearchBarComponent() {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun A2uiComponentScope.DrawSearchBar(model: SearchBarModel, modifier: Modifier) {
        val state = rememberEchoedTextState(model.value, model::change)
        DockedSearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    state = state,
                    onSearch = { model.submit() },
                    expanded = false,
                    onExpandedChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(model.placeholder) },
                    leadingIcon = { Icon(OrchelIcons.get("search")!!, contentDescription = null) },
                    trailingIcon = if (state.text.isEmpty()) null else {
                        { IconButton(onClick = { state.clearText() }) { Icon(OrchelIcons.get("close")!!, contentDescription = G4Strings.CLEAR_SEARCH) } }
                    },
                )
            },
            expanded = false,
            onExpandedChange = {},
            modifier = modifier.fillMaxWidth(),
        ) {}
    }
}
