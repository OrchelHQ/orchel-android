package com.orchel.catalog.g1

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.core.contract.RichTextContract

/**
 * The More and Less control of a clamped `Text` or `RichText` (catalog-range), shared by every pack:
 * with `maxLines` and `expandable`, the text is cut at its lines and, when it overflows them, a control
 * below it opens it whole and closes it again ([RichTextContract]). The control's words; the device's
 * own words where Android has them, which it has not for these, so they are the catalog's.
 */
object MoreLess {
    const val MORE = "More"
    const val LESS = "Less"

    /** What a struck text announces as its state ("read out as deleted"). */
    const val STRUCK = "Deleted"
}

/**
 * [text] drawn by its pack at the lines [contract] gives (null: all), reporting whether it overflows
 * them, with [more] drawn below it while the text overflows or is open: the control's label and what
 * pressing it does. Without `expandable` this is [text] alone at `maxLines`.
 */
@Composable
fun Expandable(
    contract: RichTextContract,
    modifier: Modifier,
    text: @Composable (modifier: Modifier, lines: Int?, overflowed: (Boolean) -> Unit) -> Unit,
    more: @Composable (label: String, toggle: () -> Unit) -> Unit,
) {
    if (!contract.expandable || contract.maxLines == null) return text(modifier, contract.maxLines, {})
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflows by remember { mutableStateOf(false) }
    Column(modifier) {
        text(Modifier, contract.lines(expanded)) { if (!expanded) overflows = it }
        if (expanded || contract.offersMore(overflows)) more(if (expanded) MoreLess.LESS else MoreLess.MORE) { expanded = !expanded }
    }
}

/** The More and Less control's semantics: a button. */
fun Modifier.moreControl(): Modifier = semantics { role = Role.Button }

/** A struck text's semantics: its state read out as deleted. */
fun Modifier.struck(struck: Boolean): Modifier = if (!struck) this else semantics { stateDescription = MoreLess.STRUCK }
