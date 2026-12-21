package com.orchel.core.bundle

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.protocol.BundleTemplate
import com.orchel.core.protocol.Template
import kotlin.concurrent.Volatile

/** A held part's bytes, and whether the store kept them (deleted when they fail, so fetched again) or the baseline carries them. */
internal class HeldPart(val bytes: ByteArray, val kept: Boolean)

/** A screens part as opened: its templates, or why it could not be, with whether its bytes were damaged rather than wrong. */
internal sealed interface PartOpen {
    class Ok(val templates: Map<String, BundleTemplate>) : PartOpen

    /** A kept part whose length or hash no longer holds: deleted, so it is fetched again. */
    class Damaged(val refusal: PartRefusal) : PartOpen

    class Refused(val refusal: PartRefusal) : PartOpen
}

/** What the whole check of a release's screens said. */
internal sealed interface ScreensCheck {
    data object Passed : ScreensCheck
    class Refused(val refusal: PartRefusal) : ScreensCheck

    /** Kept parts failed their hash and were deleted (the check before a switch only): fetch them again. */
    data object Damaged : ScreensCheck
}

/**
 * A release's screens parts on the device (lazy-release; the bundled-screens design, section 8): a
 * template is read from the part the index names for it when it is first asked for, its part checked
 * against its hash and decoded, and the template judged by the template rules once. The parts opened
 * are kept in a small cache, at most [openParts] of them and [OPEN_BYTES] of their bytes, the least
 * recently used dropped first (the most recent always kept), so the device never holds every template.
 *
 * A part or template that fails on opening is refused as the whole check would refuse it (rule PART at
 * the part's position, or the template's rule and path) and reported once through [refused], which
 * marks the release so the next start steps down from it. [check] is the rest of the whole check,
 * streaming one part at a time; a release whose whole check passed, now or at an earlier start, is
 * [checked].
 */
internal class ReleaseScreens(
    val release: IndexedRelease,
    private val read: (IndexPart) -> HeldPart?,
    private val discard: (String) -> Unit,
    private val rules: ReleaseChecks,
    private val refused: (PartRefusal) -> Unit,
    private val openParts: Int,
) {
    private val lock = CoreLock()

    /** The parts open now, by position, least recently used first. */
    private val open = LinkedHashMap<Int, Map<String, BundleTemplate>>()
    private var openBytes = 0L

    /** Each template judged so far: null when it passed, else the rule and path that broke. */
    private val judged = HashMap<String, BundleRefusal?>()

    @Volatile
    private var failure: PartRefusal? = null

    @Volatile
    private var state = UNCHECKED

    /** Every template id the release carries, from its index. */
    val ids: Set<String> get() = release.screens.keys

    /** Whether the whole check has passed for this release. */
    val checked: Boolean get() = state == CHECKED

    /** The positions of the parts open now, least recently used first; for tests. */
    internal val opened: List<Int> get() = lock.withLock { open.keys.toList() }

    fun markChecked() {
        state = CHECKED
    }

    /** Claims the whole check for one caller: false when it passed already or another runs it. */
    fun claim(): Boolean = lock.withLock {
        if (state != UNCHECKED || failure != null) return@withLock false
        state = CHECKING
        true
    }

    /** The whole check ended without passing: it may run again (at the next start). */
    fun release() {
        lock.withLock { if (state == CHECKING) state = UNCHECKED }
    }

    /**
     * The template [name] of [bundle], read from its part when that is not open, judged once; null when
     * the release has none, or when its part or the template failed (then reported once).
     */
    fun template(bundle: VerifiedBundle, name: String): Template? = lock.withLock {
        val position = release.screens[name] ?: return@withLock null
        val templates = when (val opened = openLocked(position)) {
            is PartOpen.Ok -> opened.templates
            is PartOpen.Damaged -> return@withLock fail(opened.refusal)
            is PartOpen.Refused -> return@withLock fail(opened.refusal)
        }
        val entry = templates[name] ?: return@withLock null
        if (name in judged) return@withLock if (judged[name] == null) entry.template else null
        val refusal = rules.template(bundle, name, entry)
        judged[name] = refusal
        if (refusal == null) entry.template else fail(PartRefusal(BundleFinding.BUNDLE_RULES, refusal))
    }

    /** At start: the part holding [name] opened and the template judged, with nothing reported; null when both hold. */
    fun preload(bundle: VerifiedBundle, name: String): PartOpen? = lock.withLock {
        val position = release.screens[name] ?: return@withLock null
        val templates = when (val opened = openLocked(position)) {
            is PartOpen.Ok -> opened.templates
            else -> return@withLock opened
        }
        val entry = templates[name] ?: return@withLock null
        val refusal = rules.template(bundle, name, entry)
        judged[name] = refusal
        refusal?.let { PartOpen.Refused(PartRefusal(BundleFinding.BUNDLE_RULES, it)) }
    }

    /**
     * The whole check's screens, streaming (lazy-release): each screens part in index order read,
     * checked against its hash and decoded (or taken from the cache when open), every template not yet
     * judged judged, its surface kept, and the part dropped; then the flow rule over every template's
     * surface. Never holds more than one part beyond the cache. With [refetch] (the check before a
     * switch) a kept part that fails its hash is deleted and the check goes on, ending [ScreensCheck.Damaged];
     * otherwise it is deleted and the release refused at its position. Nothing is reported here.
     */
    fun check(bundle: VerifiedBundle, refetch: Boolean): ScreensCheck {
        val surfaces = HashMap<String, String>(release.screens.size)
        var damaged = false
        for ((position, part) in release.all.withIndex()) {
            if (part.kind != BundleIndex.SCREENS) continue
            val templates = lock.withLock { open[position] } ?: when (val opened = read(position, part)) {
                is PartOpen.Ok -> opened.templates
                is PartOpen.Damaged -> if (refetch) {
                    damaged = true
                    continue
                } else {
                    return ScreensCheck.Refused(opened.refusal)
                }
                is PartOpen.Refused -> return ScreensCheck.Refused(opened.refusal)
            }
            if (damaged) continue
            for ((name, entry) in templates) {
                surfaces[name] = entry.template.surface
                val (seen, earlier) = lock.withLock { (name in judged) to judged[name] }
                val refusal = if (seen) earlier else rules.template(bundle, name, entry).also { found -> lock.withLock { judged[name] = found } }
                if (refusal != null) return ScreensCheck.Refused(PartRefusal(BundleFinding.BUNDLE_RULES, refusal))
            }
        }
        // Every picture (release-pictures): each part against its hash, the chunks joined against the whole, the bytes against the type.
        for (picture in release.pictures.values) {
            when (val read = readPicture(picture)) {
                is PictureRead.Ok -> Unit
                is PictureRead.Damaged -> if (refetch) damaged = true else return ScreensCheck.Refused(read.refusal)
                is PictureRead.Refused -> return ScreensCheck.Refused(read.refusal)
            }
        }
        if (damaged) return ScreensCheck.Damaged
        return rules.flows(bundle, surfaces)?.let { ScreensCheck.Refused(PartRefusal(BundleFinding.BUNDLE_RULES, it)) } ?: ScreensCheck.Passed
    }

    /** The release failed on opening or in its whole check: reported once; null, for a template that is not drawn. */
    fun fail(refusal: PartRefusal): Template? {
        val first = lock.withLock {
            if (failure != null) return@withLock false
            failure = refusal
            if (state == CHECKING) state = UNCHECKED
            true
        }
        if (first) refused(refusal)
        return null
    }

    /**
     * The bytes of the picture [name] as held (release-pictures): its chunks joined, checked against the
     * whole's hash and its type; null when the release carries none by that name, or when it fails (then
     * reported once and the release refused from the next start, as a template that fails).
     */
    fun picture(name: String): ByteArray? {
        val picture = release.pictures[name] ?: return null
        return when (val read = readPicture(picture)) {
            is PictureRead.Ok -> read.bytes
            is PictureRead.Damaged -> fail(read.refusal).let { null }
            is PictureRead.Refused -> fail(read.refusal).let { null }
        }
    }

    private sealed interface PictureRead {
        class Ok(val bytes: ByteArray) : PictureRead
        class Damaged(val refusal: PartRefusal) : PictureRead
        class Refused(val refusal: PartRefusal) : PictureRead
    }

    private fun readPicture(picture: ReleasePicture): PictureRead {
        val chunks = ArrayList<ByteArray>(picture.parts.size)
        for ((position, part) in picture.parts) {
            val held = read(part) ?: return PictureRead.Refused(BundleParts.wrongPart(position))
            if (!BundleParts.intact(part, held.bytes)) {
                val refusal = BundleParts.wrongPart(position)
                if (!held.kept) return PictureRead.Refused(refusal)
                discard(part.sha256)
                return PictureRead.Damaged(refusal)
            }
            chunks += held.bytes
        }
        val first = picture.parts.first().index
        val bytes = if (chunks.size == 1) chunks[0] else ByteArray(chunks.sumOf { it.size }).also { joined ->
            var at = 0
            for (chunk in chunks) {
                chunk.copyInto(joined, at)
                at += chunk.size
            }
        }
        if (bytes.size.toLong() != picture.bytes || BundleParts.hash(bytes) != picture.sha256 || !BundleParts.isType(picture.type, bytes)) {
            return PictureRead.Refused(BundleParts.wrongPart(first))
        }
        return PictureRead.Ok(bytes)
    }

    private fun openLocked(position: Int): PartOpen {
        open.remove(position)?.let { templates ->
            open[position] = templates
            return PartOpen.Ok(templates)
        }
        val part = release.all[position]
        val opened = read(position, part)
        if (opened is PartOpen.Ok) {
            open[position] = opened.templates
            openBytes += part.bytes
            while (open.size > openParts.coerceAtLeast(1) || (openBytes > OPEN_BYTES && open.size > 1)) {
                val eldest = open.keys.first()
                open.remove(eldest)
                openBytes -= release.all[eldest].bytes
            }
        }
        return opened
    }

    /** The part at [position] read as held, checked against its index entry and decoded. */
    private fun read(position: Int, part: IndexPart): PartOpen {
        val held = read(part) ?: return PartOpen.Refused(BundleParts.wrongPart(position))
        if (!BundleParts.intact(part, held.bytes)) {
            val refusal = BundleParts.wrongPart(position)
            if (!held.kept) return PartOpen.Refused(refusal)
            discard(part.sha256)
            return PartOpen.Damaged(refusal)
        }
        val templates = (BundleParts.decode(position, part, held.bytes) as? BundleParts.Result.Ok)?.value?.let(BundleParts::templatesOf)
            ?: return PartOpen.Refused(BundleParts.wrongPart(position))
        return PartOpen.Ok(templates)
    }

    companion object {
        /** The most bytes of screens parts kept open at once (the most recent part is always kept). */
        const val OPEN_BYTES = 4L * 1024 * 1024

        /** How many screens parts are kept open at once, by default. */
        const val OPEN_PARTS = 4

        private const val UNCHECKED = 0
        private const val CHECKING = 1
        private const val CHECKED = 2
    }
}
