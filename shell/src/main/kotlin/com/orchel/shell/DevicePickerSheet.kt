package com.orchel.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.recipe

/** How a test finds the picker's controls. */
object DevicePickerTags {
    const val SHEET = "orchel.picker"
    const val CHOICE = "orchel.picker.choice"
    const val CANCEL = "orchel.picker.cancel"
}

/**
 * The nearby-device list (device-capabilities): native chrome drawn like the confirmation sheet, in the
 * active pack's sheet recipe. Each row is a device the scan found, in the order found, named as it
 * advertises itself or in the host's words for an unnamed one; Cancel, the scrim and back pick none.
 */
@Composable
internal fun DevicePickerSheet(picker: DevicePicker, copy: ShellCopy) {
    val picking by picker.open.collectAsStateWithLifecycle()
    val open = picking ?: return
    PickerSheet(open, copy, picker::choose, picker::cancel)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(picking: DevicePicker.Picking, copy: ShellCopy, onChoose: (PickerChoice) -> Unit, onCancel: () -> Unit) {
    val found by picking.found.collectAsStateWithLifecycle()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val density = LocalDensity.current
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    val recipe = recipe("BottomSheet", null, setOf("open", "expanded"))
    val pane = recipe.part("contentSheet")
    val body = recipe.part("content")
    val shape = if (pane.radius == Dp.Unspecified) BottomSheetDefaults.ExpandedShape else RoundedCornerShape(topStart = pane.corner, topEnd = pane.corner, bottomEnd = ZeroCornerSize, bottomStart = ZeroCornerSize)
    val rule = recipe("Divider").part("line").background.takeOrElse { DividerDefaults.color }
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = state,
        shape = shape,
        containerColor = pane.background,
        contentColor = colors.text.strong,
        modifier = Modifier.testTag(DevicePickerTags.SHEET),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Column(Modifier.fillMaxWidth().padding(start = body.paddingX, end = body.paddingX, bottom = body.paddingY)) {
                Text(
                    copy.pickDevice,
                    style = recipe.part("title").type,
                    modifier = Modifier.focusable().semantics { heading() }.padding(bottom = tokens.space.space100),
                )
                // The scan is still looking while the sheet is open.
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = tokens.space.space100))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    found.forEachIndexed { index, choice ->
                        if (index > 0) HorizontalDivider(color = rule)
                        Text(
                            choice.name?.takeIf { it.isNotBlank() } ?: copy.unnamedDevice,
                            style = tokens.wire.body,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = tokens.size.target)
                                .clickable { onChoose(choice) }
                                .padding(vertical = tokens.space.space150)
                                .testTag(DevicePickerTags.CHOICE),
                        )
                    }
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().heightIn(min = tokens.size.target).testTag(DevicePickerTags.CANCEL),
                    colors = ButtonDefaults.textButtonColors(contentColor = recipe("Button", "borderless").part("label").content),
                ) { Text(copy.cancel) }
            }
        }
    }
}
