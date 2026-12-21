package com.orchel.catalog.style

import com.orchel.catalog.g1.feedsExact
import com.orchel.catalog.g1.reportsExact
import com.orchel.catalog.g1.exactSize
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.LocalRecipes
import com.orchel.core.pack.AvatarTones
import com.orchel.catalog.PartLook
import com.orchel.catalog.g1.AvatarMarks
import com.orchel.catalog.g1.mediaStatus
import com.orchel.catalog.g1.moreControl
import com.orchel.catalog.g2.ExternalLinks
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.orchel.a2uiAccessibility
import com.orchel.catalog.recipe
import com.orchel.catalog.fontFamilyOf
import com.orchel.catalog.reportLooks
import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaRef
import com.orchel.core.media.MediaSource
import com.orchel.core.richtext.RichInline
import kotlin.math.roundToInt

/*
 * census-batch-8, items 1 to 3: a Card's, a RichText's and an Avatar's looks, each drawn by one drawer
 * under every drawer set, keeping the component's behaviour and what is spoken.
 */

/** The parts these looks tag, for a ruler. */
object FinishLookParts {
    const val FRAME = "look.frame"
    const val RING = "look.ring"
    const val STATUS = "look.status"
    const val INITIALS = "look.initials"
    const val IMAGE = "look.image"
    const val MORE = "look.more"
    const val LINK = "look.link"
}

// -- Card --------------------------------------------------------------------------------------------

/** A looked Card in a state: each key given replaces the look's; [shadow] [ShadowSpec.NONE] is flat. */
private class CardState(val base: StateSpec, val border: BorderSpec?)

/** A Card's look, read once. */
private class CardLookSpec(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw)
    val pressed = state(raw["pressed"], reader)
    val disabled = state(raw["disabled"], reader)

    private fun state(raw: Any?, reader: StyleReader): CardState? = reader.state(raw)?.let { CardState(it, reader.border((raw as Map<*, *>)["border"])) }
}

/**
 * A Card drawn by its [raw] look (census-batch-8): its box (size, padding, fill or gradient, corners,
 * edge, shadow, clip, background blur), the child laid out in it less the padding, filling it. With an
 * action ([onClick]) the whole card is one button named by its content, pressed in `pressed` (absent, a
 * veil of the content's colour at the pack's pressed opacity, clipped to the card) and, not [enabled],
 * in `disabled` (absent, the whole card at the pack's disabled opacity), taking no press.
 */
@Composable
internal fun A2uiComponentScope.LookCard(
    childId: String,
    onClick: (() -> Unit)?,
    enabled: Boolean,
    accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
    raw: Map<*, *>,
    modifier: Modifier,
) {
    val names = currentStyleNames()
    val look = remember(raw, names) { CardLookSpec(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val opacity = LocalOrchelTokens.current.opacity
    val acting = onClick != null
    val state = when {
        acting && !enabled -> look.disabled
        acting && pressed -> look.pressed
        else -> null
    }
    val base = look.box
    val box = if (state == null) base else base.copy(
        fill = state.base.fill ?: base.fill,
        fillSource = if (state.base.fill != null) state.base.fillSource else base.fillSource,
        border = state.border ?: base.border,
        shadow = state.base.shadow ?: base.shadow,
    )
    val alpha = when {
        acting && !enabled -> look.disabled?.base?.opacity ?: if (look.disabled == null) opacity.disabled else 1f
        acting && pressed -> look.pressed?.base?.opacity ?: 1f
        else -> 1f
    }
    val ink = LocalOrchelContentColor.current
    val shape = box.radius.shape()
    val target = if (onClick == null) {
        Modifier.a2uiAccessibility(accessibility, clickable = false).semantics { isTraversalGroup = true }
    } else {
        Modifier
            .lookFocusRing(focusVisible(interactions), packFocusRing("Card", "container"), box.radius)
            .a2uiAccessibility(accessibility, clickable = true)
    }
    val press = if (onClick == null) Modifier else Modifier.clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    val p = box.padding
    Box(
        modifier
            .boxSize(box.width, box.height, box.minWidth, box.minHeight, box.maxWidth, box.maxHeight)
            .aspectFollow(box.aspect, box.width, box.height)
            .then(target)
            .lookOpacity(alpha)
            .styledBox(box, behind = LocalBackdrop.current)
            .pressVeil(acting && enabled && pressed && look.pressed == null, shape, ink, opacity.pressed)
            .then(press)
            .padding(start = p.left.dp, top = p.top.dp, end = p.right.dp, bottom = p.bottom.dp),
        propagateMinConstraints = true,
    ) {
        Child(childId)
    }
}

// -- Avatar ------------------------------------------------------------------------------------------

/** An Avatar's look, read once. */
private class AvatarLookSpec(raw: Map<*, *>, reader: StyleReader) {
    val size = StyleReader.number(raw["size"]) ?: 40f
    val corners = StyleReader.number(raw["radius"])?.let { Corners.of(it) } ?: Corners.of(size / 2f)
    /** proof-lists (base@14): `fill: auto`, the pack's avatar palette entry the initials pick ([AvatarTones]). */
    val autoFill = raw["fill"] == AvatarTones.AUTO
    val fill = if (autoFill) null else reader.names.colour(raw["fill"])
    val fillSource = raw["fill"]?.takeIf { !autoFill }?.let(reader::fillPaint)
    val shadow = reader.names.shadow(raw["shadow"])
    val border = reader.border(raw["border"])
    val initials = reader.type(raw["initials"] as? Map<*, *>)
    val contain = raw["fit"] == "contain"
    private val ringRaw = raw["ring"] as? Map<*, *>
    val ringWidth = StyleReader.number(ringRaw?.get("width")) ?: 0f
    val ringColor = reader.names.colour(ringRaw?.get("color"))
    val ringGap = StyleReader.number(ringRaw?.get("gap")) ?: 0f
    private val statusRaw = raw["status"] as? Map<*, *>
    val hasStatus = statusRaw != null
    val statusSize = StyleReader.number(statusRaw?.get("size")) ?: 10f
    val statusFill = reader.names.colour(statusRaw?.get("fill"))
    val statusBorder = reader.border(statusRaw?.get("border"))
    val statusPlace = statusRaw?.get("place") as? String ?: "bottomEnd"
    val statusInset = StyleReader.number(statusRaw?.get("inset")) ?: 0f
    val overlap = StyleReader.number(raw["overlap"]) ?: 0f

    /** The ring's reach outside the frame: its gap and width. */
    val reach: Float get() = if (ringColor != null && ringWidth > 0f) ringGap + ringWidth else 0f
}

/**
 * An Avatar drawn by its [raw] look (census-batch-8): the frame (`size`, corners, fill, shadow) with the
 * picture in it (`fit`) or, while it loads, when it fails or when there is none, the initials on the
 * fill; a ring outside it past its gap (the avatar's box grows by both on every side); the status dot
 * (when `status` is given) at the frame's corner, `inset` from it; drawn `overlap` over the part before
 * it in a row. One image named by its description (else hidden), its status family read out.
 */
@Composable
internal fun LookAvatar(url: String?, initials: String?, description: String?, marks: AvatarMarks, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { AvatarLookSpec(raw, StyleReader(names)) }
    val image = rememberMediaImage(url, setOf(MediaSource.ASSET))
    val recipe = recipe("Avatar")
    // proof-lists: `fill: auto` draws the palette entry these initials pick (the first with none), in this
    // appearance, the initials in its content colour unless the look names theirs; one template, each row its own pair.
    val auto = if (look.autoFill) LocalRecipes.current.avatarColors(initials) else null
    val fill = auto?.fill ?: look.fill ?: marks.colors?.fill ?: recipe.part("container").background
    val fillSource = auto?.let { FillPaint(it.fillSource, null) } ?: look.fillSource
    val ink = look.initials.color ?: auto?.content ?: marks.colors?.content ?: recipe.part("initials").content
    val statusFill = look.statusFill ?: marks.status?.let { recipe.part("status", it.detail).background }
    val reach = look.reach
    val whole = look.size + 2 * reach
    val density = LocalDensity.current
    val overlapPx = with(density) { look.overlap.dp.roundToPx() }
    Box(
        // Over the part before it: its box less the overlap in its row, drawn that far back toward the
        // start; outside the component's own node, so its box is the whole avatar where it is drawn.
        (if (overlapPx > 0) Modifier.overlapping(overlapPx) else Modifier)
            .then(modifier)
            .exactSize(whole, whole)
            .clearAndSetSemantics {
                mediaStatus = image.status
                if (description != null) {
                    contentDescription = description
                    role = Role.Image
                } else {
                    hideFromAccessibility()
                }
                marks.spokenStatus?.let { stateDescription = it }
            },
    ) {
        val ringColor = look.ringColor
        if (reach > 0f && ringColor != null) {
            val ringCorners = look.corners.list.map { if (it <= 0f) 0f else it + reach }
            Box(
                Modifier.fillMaxSize().testTag(FinishLookParts.RING)
                    .reportLooks { listOf(PartLook(part = "ring", borderWidth = look.ringWidth.dp, borderColor = ringColor, radius = ringCorners.first().dp, source = mapOf("border.width" to PROPERTY, "border.colour" to PROPERTY))) }
                    .drawBehind {
                        val w = look.ringWidth * density.density
                        val r = (ringCorners.first() * density.density - w / 2f).coerceAtLeast(0f)
                        drawRoundRect(ringColor, Offset(w / 2f, w / 2f), Size(size.width - w, size.height - w), CornerRadius(r, r), style = Stroke(w))
                    },
            )
        }
        val frame = BoxSpec(fill = fill, fillSource = fillSource, radius = look.corners, border = look.border, shadow = look.shadow)
        Box(
            // The frame clips the picture; its edge is drawn inside it, over the picture ([EdgeOver]).
            Modifier.align(Alignment.Center).size(look.size.dp).testTag(FinishLookParts.FRAME).lookBox("container", frame, clip = true),
            contentAlignment = Alignment.Center,
        ) {
            val painter = image.painter
            if (image.status != MediaImage.Status.LOADED || url == null || painter == null) {
                if (initials != null) StyledWords(initials, look.initials.copy(color = ink), Modifier.testTag(FinishLookParts.INITIALS).inkLook("initials", ink), align = Justify.CENTER, maxLines = 1)
            } else {
                Image(painter, null, Modifier.fillMaxSize().testTag(FinishLookParts.IMAGE), contentScale = if (look.contain) ContentScale.Fit else ContentScale.Crop)
            }
            EdgeOver(frame)
        }
        if (marks.status != null && look.hasStatus && statusFill != null) {
            val end = look.statusPlace.endsWith("End")
            val bottom = look.statusPlace.startsWith("bottom")
            val x = reach + if (end) look.size - look.statusInset - look.statusSize else look.statusInset
            val y = reach + if (bottom) look.size - look.statusInset - look.statusSize else look.statusInset
            Box(
                Modifier.offset { IntOffset((x * density.density).roundToInt(), (y * density.density).roundToInt()) }
                    .size(look.statusSize.dp).testTag(FinishLookParts.STATUS)
                    .designedBox("status", Corners.of(look.statusSize / 2f), statusFill, null, look.statusBorder, null),
            )
        }
    }
}

// -- RichText ----------------------------------------------------------------------------------------

/** One kind of run's look over the text's: each key given replaces the text's (its size and line height stay). */
internal class RunLook(raw: Map<*, *>?, reader: StyleReader) {
    val given = raw != null
    val color = reader.names.colour(raw?.get("color"))
    val weight = StyleReader.number(raw?.get("weight"))?.toInt()
    val italic = raw?.get("italic") as? Boolean
    val font = raw?.get("font") as? String
    val decoration = TextLine.of(raw?.get("decoration"))
    val decorationColor = reader.names.colour(raw?.get("decorationColor"))
    val fill = reader.names.colour(raw?.get("fill"))
    val pressed = (raw?.get("pressed") as? Map<*, *>)?.let { RunLook(it, reader) }
}

/** A RichText's look, read once. */
internal class RichLook(raw: Map<*, *>, reader: StyleReader) {
    private val textRaw = (raw["text"] as? Map<*, *>).orEmpty()

    /** The paragraphs' text and the box keys beside it (`align`, `width`, `minWidth`, `maxWidth`, `grow`). */
    val text = reader.text(textRaw + raw.filterKeys { it in setOf("align", "width", "minWidth", "maxWidth", "grow") })
    val paragraphGap = StyleReader.number(raw["paragraphGap"]) ?: 0f
    val strong = RunLook(raw["strong"] as? Map<*, *>, reader)
    val emphasis = RunLook(raw["emphasis"] as? Map<*, *>, reader)
    val code = RunLook(raw["code"] as? Map<*, *>, reader)
    val link = RunLook(raw["link"] as? Map<*, *>, reader)
    private val moreRaw = raw["more"] as? Map<*, *>
    val more = moreRaw?.let { reader.type(it["text"] as? Map<*, *>) }
    val moreGap = StyleReader.number(moreRaw?.get("gap")) ?: 0f
}

/** The annotation a looked RichText marks a line of its own colour with: `<line>|<argb>`. */
private const val LINE_TAG = "orchel-line"

/**
 * The spans of a looked RichText over [body]: each kind of run in its look over the text's (absent,
 * strong at [strongWeight], emphasis italic, code in the platform's mono family on [codeFill], a link in
 * [linkInk] underlined); a link a link that opens in the browser only when [MediaPolicy] admits it, its
 * `pressed` partner while pressed. A line in a colour of its own is marked for [LookRichTexts] to draw.
 */
@Composable
internal fun lookSpans(look: RichLook, body: TextStyle, strongWeight: FontWeight, codeFill: Color, linkInk: Color): (List<RichInline>) -> AnnotatedString {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun span(run: RunLook, fallback: SpanStyle): SpanStyle {
        if (!run.given) return fallback
        val italic = run.italic
        val weight = run.weight?.let { FontWeight(it.coerceIn(1, 1000)) }
        val family = if (run.font != null || italic != null) {
            fontFamilyOf(listOfNotNull(run.font) + look.text.type.families.filter { it != run.font }, weight ?: body.fontWeight ?: FontWeight.Normal, italic ?: look.text.type.italic, body.fontSize.takeIf { it.isSp }?.value)
        } else null
        val ink = run.color ?: body.color
        return SpanStyle(
            color = run.color ?: Color.Unspecified,
            fontWeight = weight,
            fontStyle = italic?.let { if (it) FontStyle.Italic else FontStyle.Normal },
            fontFamily = family,
            fontSynthesis = if (family != null || italic != null) NO_SLANT else null,
            textDecoration = run.decoration?.takeIf { platformDrawn(run.decorationColor, ink) }?.decoration(),
            background = run.fill ?: Color.Unspecified,
        )
    }
    fun AnnotatedString.Builder.line(run: RunLook, ink: Color, from: Int) {
        val line = run.decoration ?: return
        val color = run.decorationColor
        if (!platformDrawn(color, run.color ?: ink)) addStringAnnotation(LINE_TAG, "${line.wire}|${color!!.value}", from, length)
    }
    return { inlines ->
        buildAnnotatedString {
            inlines.forEach { run ->
                val from = length
                when (run) {
                    is RichInline.Text -> append(run.text)
                    is RichInline.Strong -> {
                        withStyle(span(look.strong, SpanStyle(fontWeight = strongWeight))) { append(run.text) }
                        line(look.strong, body.color, from)
                    }
                    is RichInline.Emphasis -> {
                        withStyle(span(look.emphasis, SpanStyle(fontStyle = FontStyle.Italic))) { append(run.text) }
                        line(look.emphasis, body.color, from)
                    }
                    is RichInline.Code -> {
                        withStyle(span(look.code, SpanStyle(fontFamily = FontFamily.Monospace, background = codeFill))) { append(run.text) }
                        line(look.code, body.color, from)
                    }
                    is RichInline.Link -> {
                        val admitted = MediaPolicy.DEFAULT.admit(run.url, setOf(MediaSource.LINK)) as? MediaRef.Remote
                        if (admitted == null) {
                            append(run.text)
                        } else {
                            val style = if (look.link.given) span(look.link, SpanStyle()) else SpanStyle(color = linkInk, textDecoration = TextDecoration.Underline)
                            val partner = look.link.pressed?.let { p ->
                                val ink = p.color ?: look.link.color ?: body.color
                                SpanStyle(
                                    color = p.color ?: Color.Unspecified,
                                    textDecoration = (p.decoration ?: look.link.decoration)?.takeIf { platformDrawn(p.decorationColor ?: look.link.decorationColor, ink) }?.decoration(),
                                )
                            }
                            withLink(LinkAnnotation.Clickable(com.orchel.catalog.g1.RICH_LINK_TAG, TextLinkStyles(style, pressedStyle = partner)) { ExternalLinks.open(context, admitted) }) { append(run.text) }
                            line(look.link, body.color, from)
                        }
                    }
                }
            }
        }
    }
}

/**
 * How a looked RichText draws each of its texts: in its style, each box exactly its lines times the
 * line height, a line in a colour of its own drawn over the words it marks.
 */
internal fun lookTextDrawer(type: TypeSpec, body: TextStyle, links: LinkClaim): com.orchel.catalog.g1.PackTextDrawer = { text, style, modifier, maxLines, onLayout ->
    val density = LocalDensity.current
    // The first link run's box (the render map's `link`), on the line it starts on, in the text's own coordinates.
    val first = text.getLinkAnnotations(0, text.length).firstOrNull()
    val claimed = remember(first != null) { first != null && links.claim() }
    var linkBox by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val lines = remember { IntArray(1) { 1 } }
    val laid = remember { arrayOfNulls<TextLayoutResult>(1) }
    // Where the words sit in their box (a right-to-left box puts narrower words at its right).
    var wordsX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val coloured = remember(text, style) {
        text.getStringAnnotations(LINE_TAG, 0, text.length).mapNotNull { a ->
            val (wire, argb) = a.item.split('|').takeIf { it.size == 2 } ?: return@mapNotNull null
            val line = TextLine.of(wire) ?: return@mapNotNull null
            ColouredLine(a.start, a.end, line, Color(argb.toULong()), style)
        }
    }
    // A paragraph's box is its lines times the look's line height; a heading's is the pack's.
    val exact = style.fontSize == body.fontSize && style.lineHeight == body.lineHeight
    // The paragraph's exact box, relayed through the box round it, so a RichText's blocks stack in exact px.
    val relay = remember { com.orchel.catalog.g1.ExactSize() }
    Box(modifier.reportsExact(relay)) {
        BasicText(
            text,
            Modifier.feedsExact(relay).onPlaced { wordsX = it.positionInParent().x }
                .then(if (exact) Modifier.exactLines(type, lines, density) else Modifier).colouredLines(coloured) { laid[0] },
            style = style,
            onTextLayout = { layout ->
                lines[0] = layout.lineCount
                laid[0] = layout
                if (claimed && first != null) {
                    val start = first.start.coerceIn(0, (layout.layoutInput.text.length - 1).coerceAtLeast(0))
                    val line = layout.getLineForOffset(start)
                    val end = minOf(first.end, layout.getLineEnd(line, visibleEnd = true))
                    val boxes = (start until end.coerceAtLeast(start + 1)).map { layout.getBoundingBox(it) }
                    val top = layout.getLineTop(line)
                    val bottom = layout.getLineBottom(line)
                    // Offset as the line box centres the text ([exactLines]).
                    val shift = if (exact) ((maxOf(lines[0], 1) * with(density) { style.lineHeight.toPx() }).let { if (it.isNaN()) 0f else (it - layout.size.height) / 2f }) else 0f
                    linkBox = androidx.compose.ui.geometry.Rect(boxes.minOf { it.left }, top + shift, boxes.maxOf { it.right }, bottom + shift)
                }
                onLayout(layout)
            },
            overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
            maxLines = maxLines ?: Int.MAX_VALUE,
        )
        linkBox?.let { r ->
            Box(
                // The layout's own coordinates (left to right whatever the direction): placed absolutely.
                Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((wordsX + r.left).roundToInt(), r.top.roundToInt()) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .testTag(FinishLookParts.LINK)
                    .inkLook("link", (text.getLinkAnnotations(0, text.length).firstOrNull()?.item as? LinkAnnotation.Clickable)?.styles?.style?.color),
            )
        }
    }
}

/** Which of a looked RichText's texts reports the first link run: the first to claim it. */
internal class LinkClaim {
    private var taken = false

    fun claim(): Boolean = !taken.also { taken = true }
}

/** A looked RichText's More or Less control: its words in `more.text`, `more.gap` under the last line, a button. */
@Composable
internal fun LookMore(look: RichLook, word: String, fallback: TextStyle, toggle: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val modifier = Modifier.exactPadding(top = look.moreGap).testTag(FinishLookParts.MORE)
        .moreControl()
        .clickable(interactionSource = interactions, indication = null, onClick = toggle)
    val type = look.more
    if (type != null) StyledWords(word, type, modifier.inkLook("more", type.color), maxLines = 1) else BasicText(word, modifier, style = fallback)
}

/**
 * A RichText drawn by its [raw] look (census-batch-8): its paragraphs in the look's `text` (alignment,
 * width keys), `paragraphGap` between its blocks, each kind of run in its look, a link's `pressed`
 * partner, and the More or Less control in `more`; headings, lists, quotes and rules keep the pack's
 * recipe parts. It keeps its words and what is spoken, `maxLines`, `expandable` and its links' rule.
 */
@Composable
fun LookRichText(document: com.orchel.core.richtext.RichDocument, tone: com.orchel.catalog.g1.TextTone?, contract: com.orchel.core.contract.RichTextContract, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { RichLook(raw, StyleReader(names)) }
    val density = LocalDensity.current
    val recipe = recipe("RichText")
    val label = recipe.part("label", tone?.detail.orEmpty())
    val fallback = com.orchel.catalog.g1.tonedContent(tone?.wire, label.content, LocalOrchelContentColor.current)
    val direction = LocalLayoutDirection.current
    val body = remember(look, density, fallback, direction) { styledTextStyle(look.text.type, look.text.align, density, fallback, direction) }
    val strong = recipe.part("label", "BaseEmphasized").type.fontWeight ?: FontWeight.Bold
    val spans = lookSpans(look, body, strong, recipe.part("code").background, recipe.part("link").content)
    val looked = remember(look, body) { com.orchel.catalog.g1.LookedRich(body, look.paragraphGap.dp, spans) }
    val links = remember { LinkClaim() }
    val drawer = remember(look, body) { lookTextDrawer(look.text.type, body, links) }
    com.orchel.catalog.g1.Expandable(
        contract,
        modifier.textWidth(look.text),
        // The text's box is the render map's `label`.
        text = { m, lines, overflowed -> com.orchel.catalog.g1.RichTextLayout(document, tone, recipe, lines, overflowed, m.testTag(LookParts.LABEL).inkLook("label", body.color), drawer, looked) { com.orchel.catalog.g1.PlainRule(it) } },
        more = { word, toggle -> LookMore(look, word, recipe.part("more").text, toggle) },
    )
}

/**
 * Drawn [px] back over the part before it, its box that much narrower in its row: measured at the width
 * offered plus the overlap (a region gives the narrower width), its intrinsics the narrower ones too.
 */
private fun Modifier.overlapping(px: Int): Modifier = layout { m, c ->
    val widened = if (c.hasBoundedWidth) androidx.compose.ui.unit.Constraints(if (c.minWidth > 0) c.minWidth + px else 0, c.maxWidth + px, c.minHeight, c.maxHeight) else c
    val p = m.measure(widened)
    layout((p.width - px).coerceAtLeast(0), p.height) { p.placeRelative(-px, 0) }
}
