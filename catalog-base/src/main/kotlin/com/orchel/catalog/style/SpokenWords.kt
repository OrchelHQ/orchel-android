package com.orchel.catalog.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString

/**
 * The words a looked control's parts draw (its label child's text, an icon's description), gathered
 * so the control says them on its own node. TalkBack is handed a control's role (its class: a button,
 * a switch, a check box; a tab's role description) only from a node with no semantics under it
 * (Compose 1.13), and a looked control's parts each carry a test tag, so the control's node takes its
 * words and its parts are cleared from what TalkBack reads ([speaksAsOne]); the render map, which
 * reads the unmerged tree, still finds every part.
 */
internal class SpokenWords {
    private class Said(val key: Any, val words: String, val described: Boolean)

    private val parts = mutableStateListOf<Said>()

    /** The parts' texts in the order they were drawn. */
    val texts: List<String> get() = parts.filter { !it.described }.map { it.words }

    /** Every part's words in the order they were drawn, texts and descriptions (an icon's, an avatar's) alike. */
    val descriptions: List<String> get() = if (parts.any { it.described }) parts.map { it.words } else emptyList()

    fun put(key: Any, words: String, described: Boolean) {
        val at = parts.indexOfFirst { it.key === key }
        val said = Said(key, words, described)
        if (at >= 0) parts[at] = said else parts += said
    }

    fun remove(key: Any) {
        parts.removeAll { it.key === key }
    }
}

/** The control whose words the parts drawn here say ([SpokenWords]); none outside a looked control. */
internal val LocalSpokenWords = compositionLocalOf<SpokenWords?> { null }

/**
 * A part's [words] said by the control it is drawn in ([SpokenWords]); nothing outside one. [described]:
 * they are the part's description (an icon's, an avatar's), handed on as one, not as its text.
 */
@Composable
internal fun SaysWords(words: String?, described: Boolean = false) {
    val sink = LocalSpokenWords.current ?: return
    val key = remember { Any() }
    DisposableEffect(sink, words, described) {
        if (words.isNullOrBlank()) sink.remove(key) else sink.put(key, words, described)
        onDispose { sink.remove(key) }
    }
}

/**
 * The control's node says [words] itself, its parts cleared from what TalkBack reads, so the role on
 * this node reaches TalkBack ([SpokenWords]). Placed after (inside) the modifier that gives the role,
 * the click and the state, which it keeps; a name given before it (a content description) still wins.
 */
internal fun Modifier.speaksAsOne(words: List<String?>, descriptions: List<String> = emptyList()): Modifier = clearAndSetSemantics {
    // One string each: TalkBack is handed only a node's first text and first description (Compose 1.13).
    val said = words.filterNot { it.isNullOrBlank() }.joinToString(" ")
    if (said.isNotEmpty()) this[SemanticsProperties.Text] = listOf(AnnotatedString(said))
    // A part's description (an icon's, an avatar's) makes the whole the node's description, which TalkBack reads over its text.
    if (descriptions.isNotEmpty()) this[SemanticsProperties.ContentDescription] = listOf(descriptions.joinToString(" "))
}

/** [speaksAsOne] with the words given. */
internal fun Modifier.speaksAsOne(vararg words: String?): Modifier = speaksAsOne(words.toList())
