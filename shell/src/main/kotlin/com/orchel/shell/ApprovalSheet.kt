package com.orchel.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.recipe
import com.orchel.core.account.AccountEvents
import com.orchel.core.action.Approval
import com.orchel.core.action.SheetCheck
import com.orchel.core.action.SheetLine

/** How a test finds the sheet's controls: Confirm's words are the declaration's, and may be the button's that opened it. */
object ApprovalSheetTags {
    const val CONFIRM = "orchel.approval.confirm"
    const val CANCEL = "orchel.approval.cancel"
    /** The line that says the owner check failed or cannot run (device-capabilities). */
    const val CHECK = "orchel.approval.check"
}

/**
 * A consequential action's confirmation sheet (consequential-actions; FR-K-08): native chrome the SDK
 * draws, never a catalog component and never in a surface. The title, labels and Confirm's words are
 * the signed declaration's, the values the trust zone's, and only [ShellCopy] speaks otherwise. The
 * values live in the shell's view model: nothing here remembers them.
 */
@Composable
internal fun ApprovalSheet(shell: FlowShell, copy: ShellCopy) {
    val view by shell.actionView.collectAsStateWithLifecycle()
    val approval = view.approval
    val sheet = when (approval) {
        is Approval.Sheet -> approval
        is Approval.Confirming -> approval.sheet
        else -> null
    }
    // The field that opened it gives up the keyboard, so the sheet is seen whole.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(sheet != null) {
        if (sheet != null) {
            keyboard?.hide()
            focus.clearFocus()
        }
    }
    if (sheet != null) {
        ConfirmationSheet(sheet, confirming = approval is Approval.Confirming, copy, shell::confirm, shell::cancelApproval)
    }
}

/** The sheet before an account is deleted: native chrome like a consequential action's, in the host's words. */
@Composable
internal fun AccountDeleteSheet(shell: FlowShell, copy: ShellCopy) {
    val view by shell.account.collectAsStateWithLifecycle()
    if (!view.confirmingDelete) return
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) {
        keyboard?.hide()
        focus.clearFocus()
    }
    val sheet = Approval.Sheet(
        AccountEvents.DELETE, copy.deleteAccount, copy.deleteAccountConfirm,
        listOf(SheetLine(copy.deleteAccountWhat, copy.deleteAccountAll)),
    )
    ConfirmationSheet(sheet, confirming = view.busy, copy, shell::confirmAccountDelete, shell::cancelAccountDelete)
}

/**
 * The window is Material's sheet dialog, so it is that window's view that refuses a touch the system
 * flags as passing through another app's window (`filterTouchesWhenObscured`, `FLAG_WINDOW_IS_OBSCURED`):
 * an overlay cannot get Confirm pressed by a person who cannot see it. A window that only overlaps
 * elsewhere on the screen does not stop it, as it does not stop any Android control by this flag, so a
 * chat bubble does not disable the app.
 *
 * Confirm is pinned under the rows, which scroll, at any font scale. Scrim, drag and back count as
 * Cancel and never confirm; once confirming nothing dismisses it, since the request has gone. The title
 * takes focus on opening, so a screen reader starts there and reads on through the values, and Confirm
 * is never where focus lands by itself.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ConfirmationSheet(sheet: Approval.Sheet, confirming: Boolean, copy: ShellCopy, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val busy by rememberUpdatedState(confirming)
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy },
    )
    // The sheet's window would otherwise take its own density, and drop the host's text scale.
    val density = LocalDensity.current
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    val recipe = recipe("BottomSheet", null, setOf("open", "expanded"))
    val pane = recipe.part("contentSheet")
    val body = recipe.part("content")
    val confirmButton = recipe("Button", "primary")
    // A `material` pack fixes the sheet's radius, so it keeps Material's expanded shape.
    val shape = if (pane.radius == Dp.Unspecified) BottomSheetDefaults.ExpandedShape else RoundedCornerShape(topStart = pane.corner, topEnd = pane.corner, bottomEnd = ZeroCornerSize, bottomStart = ZeroCornerSize)
    // And its divider's colour, as `MaterialDivider` does.
    val rule = recipe("Divider").part("line").background.takeOrElse { DividerDefaults.color }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onCancel() },
        sheetState = state,
        shape = shape,
        containerColor = pane.background,
        contentColor = colors.text.strong,
    ) {
        val window = LocalView.current
        DisposableEffect(window) {
            window.filterTouchesWhenObscured = true
            window.rootView.filterTouchesWhenObscured = true
            onDispose { }
        }
        val titleFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { titleFocus.requestFocus() }
        CompositionLocalProvider(LocalDensity provides density) {
        Column(Modifier.fillMaxWidth().padding(start = body.paddingX, end = body.paddingX, bottom = body.paddingY)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(
                    sheet.title,
                    style = recipe.part("title").type,
                    modifier = Modifier.focusRequester(titleFocus).focusable().semantics { heading() }.padding(bottom = tokens.space.space100),
                )
                val checkLine = when (sheet.check) {
                    SheetCheck.NOT_CONFIRMED -> copy.notConfirmed
                    SheetCheck.UNAVAILABLE -> copy.authenticationUnavailable
                    else -> null
                }
                if (checkLine != null) {
                    // device-capabilities: the owner check failed or cannot run; nothing was sent.
                    Text(
                        checkLine,
                        style = tokens.wire.bodySmall,
                        color = colors.status.error.text,
                        modifier = Modifier.padding(bottom = tokens.space.space100).semantics { liveRegion = LiveRegionMode.Polite }.testTag(ApprovalSheetTags.CHECK),
                    )
                }
                if (sheet.changed) {
                    Text(
                        copy.sheetChanged,
                        style = tokens.wire.bodySmall,
                        color = colors.status.error.text,
                        modifier = Modifier.padding(bottom = tokens.space.space100).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                sheet.lines.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider(color = rule)
                    Line(line)
                }
            }
            Button(
                onClick = onConfirm,
                enabled = !confirming && sheet.check != SheetCheck.CHECKING && sheet.check != SheetCheck.UNAVAILABLE,
                modifier = Modifier.padding(top = tokens.layout.gutter).fillMaxWidth().heightIn(min = tokens.size.target).testTag(ApprovalSheetTags.CONFIRM),
                shape = confirmButton.part("container").shape,
                colors = ButtonDefaults.buttonColors(containerColor = confirmButton.part("container").background, contentColor = confirmButton.part("label").content),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(tokens.space.space100), verticalAlignment = Alignment.CenterVertically) {
                    if (confirming) CircularProgressIndicator(Modifier.size(tokens.size.icon.medium))
                    Text(sheet.confirm)
                }
            }
            TextButton(
                onClick = { if (!busy) onCancel() },
                enabled = !confirming,
                modifier = Modifier.fillMaxWidth().heightIn(min = tokens.size.target).testTag(ApprovalSheetTags.CANCEL),
                colors = ButtonDefaults.textButtonColors(contentColor = recipe("Button", "borderless").part("label").content),
            ) { Text(copy.cancel) }
        }
        }
    }
}

/** One label and its value, side by side while they fit and one under the other when they do not; one stop for a screen reader. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Line(line: SheetLine) {
    val tokens = LocalOrchelTokens.current
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = tokens.size.target).padding(vertical = tokens.space.space150).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(line.label, style = tokens.wire.body, color = LocalOrchelColors.current.text.sub, modifier = Modifier.padding(end = tokens.layout.gutter))
        Text(line.value, style = tokens.wire.body)
    }
}
