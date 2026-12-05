package com.orchel.core.richtext

import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaSource
import com.orchel.core.profile.BaseProfile

/**
 * `RichText.text` read as the catalog's Markdown subset (catalog-range; the grammar in the platform's
 * `packages/contracts/conformance/rich-text/README.md`, seam note 17), parsed once here for both
 * platforms. The tree holds no styling: a drawer maps each node to its pack's recipe parts (`label`,
 * `heading`, `list`, `quote`, `rule`, `code`, `link`). `RichTextConformanceTest` holds it to every case
 * of the platform's `cases.json`, the same cases the Studio's parser passes.
 */
data class RichDocument(val blocks: List<RichBlock>)

/** One block of a [RichDocument]. */
sealed interface RichBlock {
    data class Paragraph(val inlines: List<RichInline>) : RichBlock

    /** A heading of [level] 1 to 3. */
    data class Heading(val level: Int, val inlines: List<RichInline>) : RichBlock

    /** A list one level deep: numbered from [start] when [ordered], else bullets ([start] null). */
    data class ListBlock(val ordered: Boolean, val start: Int?, val items: List<List<RichInline>>) : RichBlock

    data class Quote(val inlines: List<RichInline>) : RichBlock

    data object Rule : RichBlock
}

/**
 * One run of a block's text. No run holds another, every [text] is non-empty, and two [Text] runs are
 * never next to each other. A [Link] is only ever an allowed one: a refused link is its label as [Text].
 */
sealed interface RichInline {
    val text: String

    data class Text(override val text: String) : RichInline

    data class Strong(override val text: String) : RichInline

    data class Emphasis(override val text: String) : RichInline

    data class Code(override val text: String) : RichInline

    /** A link a person may open: [url] passed `Link`'s rule against the link origins. */
    data class Link(override val text: String, val url: String) : RichInline
}

/**
 * The parser. One pass over the lines, then one pass over each block's text, so its time grows with the
 * source's length; it never backtracks past a block. No escapes, no HTML, no pictures, no nesting.
 */
object RichText {
    /** The catalog's `RichText.text` bound. */
    const val MAX_LENGTH = 8192

    /**
     * [source] as a tree. A link is allowed when its URL passes `Link`'s rule against [linkOrigins]
     * (the binary's `media.linkOrigins` unless told otherwise); a refused one draws its label as text.
     * A source over [MAX_LENGTH] is read up to it (the validator refuses a longer literal before here).
     */
    fun parse(source: String, linkOrigins: List<String> = BaseProfile.Media.linkOrigins): RichDocument {
        val policy = MediaPolicy(linkOrigins = linkOrigins)
        val allowed = { url: String -> policy.problem(url, LINK) == null }
        val lines = source.take(MAX_LENGTH).replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trim(' ') }
        val blocks = mutableListOf<RichBlock>()
        var open: Open? = null

        fun close() {
            when (val block = open) {
                is Open.Paragraph -> blocks += RichBlock.Paragraph(inlines(block.lines.joinToString(" "), allowed))
                is Open.Quote -> if (block.lines.isNotEmpty()) blocks += RichBlock.Quote(inlines(block.lines.joinToString(" "), allowed))
                is Open.List -> blocks += RichBlock.ListBlock(block.ordered, block.start, block.items.map { inlines(it, allowed) })
                null -> Unit
            }
            open = null
        }

        for (line in lines) {
            if (line.isEmpty()) {
                close()
                continue
            }
            if (line == "---") {
                close()
                blocks += RichBlock.Rule
                continue
            }
            val heading = heading(line)
            if (heading != null) {
                close()
                blocks += RichBlock.Heading(heading.first, inlines(heading.second, allowed))
                continue
            }
            val item = listItem(line)
            if (item != null) {
                val current = open
                if (current is Open.List && current.ordered == item.ordered) {
                    current.items += item.text
                } else {
                    close()
                    open = Open.List(item.ordered, item.start, mutableListOf(item.text))
                }
                continue
            }
            if (line == ">" || line.startsWith("> ")) {
                val rest = line.removePrefix(">").removePrefix(" ").trim(' ')
                val current = open
                if (current !is Open.Quote) {
                    close()
                    open = Open.Quote(mutableListOf())
                }
                if (rest.isNotEmpty()) (open as Open.Quote).lines += rest
                continue
            }
            val current = open
            if (current is Open.Paragraph) {
                current.lines += line
            } else {
                close()
                open = Open.Paragraph(mutableListOf(line))
            }
        }
        close()
        return RichDocument(blocks)
    }

    private val LINK = setOf(MediaSource.LINK)

    private sealed interface Open {
        class Paragraph(val lines: MutableList<String>) : Open
        class Quote(val lines: MutableList<String>) : Open
        class List(val ordered: Boolean, val start: Int?, val items: MutableList<String>) : Open
    }

    private class Item(val ordered: Boolean, val start: Int?, val text: String)

    /** `#` to `###`, one space, then at least one character. */
    private fun heading(line: String): Pair<Int, String>? {
        val level = line.takeWhile { it == '#' }.length
        if (level !in 1..3 || line.length < level + 2 || line[level] != ' ') return null
        return level to line.substring(level + 1)
    }

    /** `- ` then at least one character, or 1 to 9 digits, `. ` then at least one character. */
    private fun listItem(line: String): Item? {
        if (line.length >= 3 && line.startsWith("- ")) return Item(false, null, line.substring(2))
        val digits = line.takeWhile { it in '0'..'9' }.length
        if (digits !in 1..9 || line.length < digits + 3 || line[digits] != '.' || line[digits + 1] != ' ') return null
        return Item(true, line.substring(0, digits).toInt(), line.substring(digits + 2))
    }

    /** A block's text as runs, read left to right, the first rule that fits winning at each character. */
    internal fun inlines(text: String, allowed: (String) -> Boolean): List<RichInline> {
        val out = mutableListOf<RichInline>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) out += RichInline.Text(plain.toString())
            plain.clear()
        }
        fun run(inline: RichInline) {
            if (inline is RichInline.Text) plain.append(inline.text) else {
                flush()
                out += inline
            }
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        run(RichInline.Code(text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        plain.append(c)
                        i++
                    }
                }
                c == '*' && text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    val inner = if (end > i + 2) text.substring(i + 2, end) else null
                    if (inner != null && fits(inner)) {
                        run(RichInline.Strong(inner))
                        i = end + 2
                    } else {
                        plain.append("**")
                        i += 2
                    }
                }
                c == '*' -> {
                    val end = closingStar(text, i + 1)
                    val inner = if (end > i + 1) text.substring(i + 1, end) else null
                    if (inner != null && fits(inner)) {
                        run(RichInline.Emphasis(inner))
                        i = end + 1
                    } else {
                        plain.append(c)
                        i++
                    }
                }
                c == '!' && i + 1 < text.length && text[i + 1] == '[' -> {
                    val link = link(text, i + 1)
                    if (link != null) {
                        // A picture is characters as written; nothing is fetched.
                        plain.append(text, i, link.end)
                        i = link.end
                    } else {
                        plain.append(c)
                        i++
                    }
                }
                c == '[' -> {
                    val link = link(text, i)
                    if (link != null) {
                        run(if (allowed(link.url)) RichInline.Link(link.label, link.url) else RichInline.Text(link.label))
                        i = link.end
                    } else {
                        plain.append(c)
                        i++
                    }
                }
                else -> {
                    plain.append(c)
                    i++
                }
            }
        }
        flush()
        return out
    }

    /** A strong or emphasised text: non-empty, not starting or ending with a space. */
    private fun fits(inner: String) = inner.isNotEmpty() && !inner.startsWith(' ') && !inner.endsWith(' ')

    /** The first `*` from [from] that is not part of a `**` pair (a pair met on the way is passed over whole); -1 for none. */
    private fun closingStar(text: String, from: Int): Int {
        var j = from
        while (j < text.length) {
            if (text[j] == '*') {
                if (j + 1 < text.length && text[j + 1] == '*') {
                    j += 2
                    continue
                }
                return j
            }
            j++
        }
        return -1
    }

    private class LinkForm(val label: String, val url: String, val end: Int)

    /** `[label](url)` from [open]: a label of at least one character with no `[`, a URL of at least one with no space, ending at the first `)`. */
    private fun link(text: String, open: Int): LinkForm? {
        val close = text.indexOf(']', open + 1)
        if (close <= open + 1) return null
        val label = text.substring(open + 1, close)
        if ('[' in label) return null
        if (close + 1 >= text.length || text[close + 1] != '(') return null
        val end = text.indexOf(')', close + 2)
        if (end <= close + 2) return null
        val url = text.substring(close + 2, end)
        if (' ' in url) return null
        return LinkForm(label, url, end + 1)
    }
}
