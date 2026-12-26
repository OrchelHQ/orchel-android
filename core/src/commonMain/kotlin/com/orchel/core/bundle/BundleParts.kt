package com.orchel.core.bundle

import com.orchel.core.icons.BundleIcons
import com.orchel.core.icons.IconDrawing
import com.orchel.core.icons.IconsPartBody
import com.orchel.core.platform.sha256
import com.orchel.core.platform.toLowerHex
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BundleActions
import com.orchel.core.protocol.BundleDocument
import com.orchel.core.protocol.BundleFlow
import com.orchel.core.protocol.BundlePacks
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.BundleRequires
import com.orchel.core.protocol.BundleScope
import com.orchel.core.protocol.BundleStates
import com.orchel.core.protocol.BundleTemplate
import com.orchel.core.protocol.JsonNesting
import com.orchel.core.protocol.SurfaceRules
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One part a release's index lists (`index.schema.json`): its kind, hash and length, and what it holds. */
@Serializable
data class IndexPart(
    val kind: String,
    val sha256: String,
    val bytes: Long,
    /** A `pack` part's platform. */
    val platform: String? = null,
    /** A `screens` part's template ids, sorted. */
    val screens: List<String>? = null,
    /**
     * A `screens` part's needed components, sorted (native-components, D5): every node's component
     * over its templates but a node's that carries a fallback ([ReleaseFit.hardComponents]).
     */
    val components: List<String>? = null,
    /** An `icons` part's icon names, sorted (bundle-icons): empty only in a release's one icons part. */
    val icons: List<String>? = null,
    /** A `media` part's asset name, `^[a-z0-9][a-z0-9_-]{0,63}$` (release-pictures): what `orchel-asset://<name>` names. */
    val name: String? = null,
    /** A `media` part's picture type: `image/png`, `image/jpeg` or `image/webp`. */
    val type: String? = null,
    /** A `media` part's pixels per dp: 1, 2 or 3. */
    val scale: Int? = null,
    /** A chunked picture's chunk, 0-based; absent when the picture is one part. */
    val chunk: Int? = null,
    /** A chunked picture's chunk count (2 or more). */
    val chunks: Int? = null,
    /** A chunked picture's whole: its SHA-256 and length once its chunks are joined in order. */
    val whole: IndexRef? = null,
)

/** A child index the root lists in place of its parts, trusted by its hash as a part is. */
@Serializable
data class IndexRef(val sha256: String, val bytes: Long)

/** A release's signed index (`orchel.bundle-index/2`): its reference, what it requires, and its parts or child indexes. */
@Serializable
data class BundleIndex(
    val bundle: String,
    val profile: String,
    val version: Int,
    val requires: BundleRequires,
    val parts: List<IndexPart>? = null,
    val indexes: List<IndexRef>? = null,
) {
    val ref: BundleRef get() = BundleRef(profile, version)

    companion object {
        const val FORMAT = "orchel.bundle-index/2"
        const val CHILD_FORMAT = "orchel.bundle-index-part/2"
        const val PART_FORMAT = "orchel.bundle-part/2"
        const val SHARED = "shared"
        const val PACK = "pack"
        const val ICONS = "icons"
        const val SCREENS = "screens"
        const val MEDIA = "media"
    }
}

@Serializable
internal data class ChildIndex(val bundle: String, val parts: List<IndexPart>)

/**
 * A shared part (shared-split): the first of a release's consecutive shared parts carries the head,
 * its one flow, the `rules` its screens are chosen by (release-channel) and, when the release has state
 * rules, `states.version`; a later one carries none of them, only scopes, actions or both. Which one a part is depends on its position, so [BundleParts.Head]
 * holds those rules; the schema's own shape (no empty map, `states` holding something) is held here.
 */
@Serializable
internal data class SharedPart(
    val part: String,
    val kind: String,
    val flows: Map<String, BundleFlow>? = null,
    val actions: Map<String, BundleActions>? = null,
    val states: SharedStates? = null,
    val rules: Map<String, SurfaceRules>? = null,
) {
    val shaped: Boolean get() =
        (flows == null || flows.size == 1) && (actions == null || actions.isNotEmpty()) && (states == null || states.shaped)
}

/** A shared part's `states`: the version (first part only) and the scopes it holds, at least one of the two. */
@Serializable
internal data class SharedStates(val version: Int? = null, val scopes: Map<String, BundleScope>? = null) {
    val shaped: Boolean get() = (version != null || scopes != null) && (scopes == null || scopes.isNotEmpty())
}

/** A pack part: its entry stays raw until the whole-bundle check decodes it (`PACK_SCHEMA`, as before). */
@Serializable
internal data class PackPart(val part: String, val kind: String, val platform: String, val pack: JsonElement)

@Serializable
internal data class ScreensPart(val part: String, val kind: String, val templates: Map<String, BundleTemplate>)

/**
 * A release whose index verified and whose shape holds: its [index], its parts in index order across
 * child indexes ([all], the position a refusal names), the child indexes it was read through, and the
 * [digest] of its signed index's bytes when known: what the device remembers its whole check by
 * (lazy-release).
 */
class IndexedRelease internal constructor(
    val index: BundleIndex,
    val all: List<IndexPart>,
    val children: List<IndexRef>,
    val digest: String? = null,
) {
    val ref: BundleRef get() = index.ref

    /** Each template id the release carries, by the position of the screens part that holds it (the index's `screens` lists). */
    val screens: Map<String, Int> by lazy {
        buildMap { all.forEachIndexed { position, part -> part.screens?.forEach { put(it, position) } } }
    }

    /**
     * The parts a device of [platform] reads, with their positions: the shared parts, its own pack,
     * every icons part (they serve both platforms) and every screens part.
     */
    fun needed(platform: String): List<IndexedValue<IndexPart>> =
        all.withIndex().filter { (_, part) -> part.kind != BundleIndex.PACK || part.platform == platform }

    /**
     * Each picture the release carries, by its asset name (release-pictures): its type and scale, the
     * whole picture's hash and length, and its parts in chunk order (one for a picture within one download).
     */
    val pictures: Map<String, ReleasePicture> by lazy {
        val chunks = all.withIndex().filter { it.value.kind == BundleIndex.MEDIA }.groupBy { checkNotNull(it.value.name) }
        chunks.mapValues { (name, parts) ->
            val first = parts.first().value
            ReleasePicture(name, checkNotNull(first.type), checkNotNull(first.scale), first.whole?.sha256 ?: first.sha256, first.whole?.bytes ?: first.bytes, parts)
        }
    }

    /** Every hash this release keeps on a device of [platform]: its parts and its child indexes. */
    fun hashes(platform: String): Set<String> = needed(platform).map { it.value.sha256 }.toSet() + children.map { it.sha256 }
}

/**
 * One picture of a release (release-pictures): `orchel-asset://[name]`, of [type], at [scale] pixels per
 * dp, [bytes] long with the SHA-256 [sha256] once its [parts] are joined in order.
 */
class ReleasePicture internal constructor(
    val name: String,
    val type: String,
    val scale: Int,
    val sha256: String,
    val bytes: Long,
    internal val parts: List<IndexedValue<IndexPart>>,
)

/** A media part's body, never parsed: it is the picture's bytes, trusted by its hash (release-pictures). */
internal object MediaBody

/** An index or part that failed, with the refusal it is reported as. */
class PartRefusal(val finding: BundleFinding, val detail: BundleRefusal)

/**
 * Format 2 on the device (bundle-parts-device; `format.md` of bundle-parts-contract): the index's
 * signature over its exact bytes, its shape, each part bounded by its stated bytes and trusted by its
 * hash, then its schema, and the parts assembled in index order into the one bundle document the
 * whole-bundle rules ([BundleVerifier.check]) judge. Never reads another platform's pack; reads every
 * icons part (bundle-icons), the first carrying the set's head.
 */
object BundleParts {
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }
    private val SHA256 = Regex("^[0-9a-f]{64}$")
    private val PLATFORMS = setOf(BundlePacks.ANDROID, BundlePacks.IOS)

    /** The lowercase hex SHA-256 of [bytes]. */
    fun hash(bytes: ByteArray): String = sha256(bytes).toLowerHex()

    private fun rule(rule: BundleRule, vararg path: String, part: Int? = null) =
        PartRefusal(BundleFinding.BUNDLE_RULES, BundleRefusal(rule, BundleRefusal.pointer(*path), part = part))

    private fun partRule(position: Int, field: String = "parts") = rule(BundleRule.PART, field, position.toString(), part = position)

    /** A part (or child index) over one download, or past what its index states: `BUNDLE_LIMIT` `partBytes`. */
    fun partLimit(position: Int, most: Long, has: Long?, field: String = "parts") = PartRefusal(
        BundleFinding.BUNDLE_LIMIT,
        BundleRefusal(BundleRule.LIMIT, BundleRefusal.pointer(field, position.toString()), BundleLimit.PART_BYTES, most, has, position),
    )

    /** An index over one download: `BUNDLE_LIMIT` `indexBytes`. */
    fun indexLimit(has: Long?) = PartRefusal(
        BundleFinding.BUNDLE_LIMIT,
        BundleRefusal(BundleRule.LIMIT, "", BundleLimit.INDEX_BYTES, BaseProfile.Budgets.BUNDLE_BYTES.toLong(), has),
    )

    /** A document of a release nesting past what is read, at [path]: `BUNDLE_LIMIT` `depth`; null when it does not. */
    internal fun nestingProblem(bytes: ByteArray, position: Int? = null, vararg path: String): PartRefusal? {
        val has = JsonNesting.of(bytes)
        if (has <= JsonNesting.MOST) return null
        return PartRefusal(
            BundleFinding.BUNDLE_LIMIT,
            BundleRefusal(BundleRule.LIMIT, BundleRefusal.pointer(*path), BundleLimit.DEPTH, JsonNesting.MOST.toLong(), has.toLong(), position),
        )
    }

    /** A part's hash or length is wrong, or it is not a part of its kind: `BUNDLE_RULES` rule `PART`. */
    fun wrongPart(position: Int, field: String = "parts") = partRule(position, field)

    /** Whether [signature] over [bytes] holds under the key [keyId] that [trust] holds. */
    fun signed(bytes: ByteArray, signature: ByteArray, keyId: String, trust: BundleTrust): Boolean {
        val key = trust.publicKey(keyId) ?: return false
        return BundleVerifier.signatureValid(bytes, signature, key)
    }

    /**
     * Whether [bytes] this phone already holds are signed by [keyId], a key of [trust]'s chain, revoked
     * since or not (release-trust): they were verified when they arrived.
     */
    fun held(bytes: ByteArray, signature: ByteArray, keyId: String, trust: BundleTrust): Boolean {
        val key = trust.heldKey(keyId) ?: return false
        return BundleVerifier.signatureValid(bytes, signature, key)
    }

    /** The key of the chain that signed the app's own [bytes] (a baseline names none), or null. */
    fun signer(bytes: ByteArray, signature: ByteArray, trust: BundleTrust): String? =
        trust.keys().entries.firstOrNull { (_, key) -> BundleVerifier.signatureValid(bytes, signature, key) }?.key

    /**
     * [bytes] as the index of [ref] (its signature already checked): the format, reference and
     * shape. Its child indexes, if any, are named and read later through [withChildren].
     */
    fun index(ref: BundleRef?, bytes: ByteArray): Result<BundleIndex> {
        if (bytes.size > BaseProfile.Budgets.BUNDLE_BYTES) return failure(indexLimit(bytes.size.toLong()))
        nestingProblem(bytes)?.let { return failure(it) }
        val index = decode(BundleIndex.serializer(), bytes) ?: return failure(rule(BundleRule.SCHEMA))
        if (index.bundle != BundleIndex.FORMAT) return failure(rule(BundleRule.FORMAT, "bundle"))
        if (ref != null && index.profile != ref.profile) return failure(rule(BundleRule.FORMAT, "profile"))
        if (ref != null && index.version != ref.version) return failure(rule(BundleRule.FORMAT, "version"))
        if ((index.parts == null) == (index.indexes == null)) return failure(rule(BundleRule.SCHEMA))
        index.indexes?.forEachIndexed { position, child ->
            if (!SHA256.matches(child.sha256) || child.bytes < 1) return failure(partRule(position, "indexes"))
            if (child.bytes > BaseProfile.Budgets.BUNDLE_BYTES) return failure(partLimit(position, BaseProfile.Budgets.BUNDLE_BYTES.toLong(), child.bytes, "indexes"))
        }
        return Result.Ok(index)
    }

    /**
     * The release of [index] once its child indexes are read: [child] gives each child's bytes (from
     * the store, the baseline or the Registry), already bounded by its stated bytes, or a refusal.
     * Each child is trusted by its hash, then its schema; then the whole parts list's shape holds.
     */
    suspend fun withChildren(index: BundleIndex, digest: String? = null, child: suspend (Int, IndexRef) -> Result<ByteArray>): Result<IndexedRelease> {
        val refs = index.indexes.orEmpty()
        val all = if (index.indexes == null) index.parts.orEmpty() else buildList {
            refs.forEachIndexed { position, ref ->
                val bytes = when (val read = child(position, ref)) {
                    is Result.Ok -> read.value
                    is Result.Failed -> return read
                }
                if (bytes.size.toLong() != ref.bytes || hash(bytes) != ref.sha256) return failure(wrongPart(position, "indexes"))
                nestingProblem(bytes, position, "indexes", position.toString())?.let { return failure(it) }
                val document = decode(ChildIndex.serializer(), bytes)?.takeIf { it.bundle == BundleIndex.CHILD_FORMAT }
                    ?: return failure(wrongPart(position, "indexes"))
                addAll(document.parts)
            }
        }
        shapeProblem(all)?.let { return failure(it) }
        return Result.Ok(IndexedRelease(index, all, refs, digest))
    }

    /**
     * The parts list's shape (`format.md`): each hash and length well formed and within one download,
     * the shared parts first and consecutive (none first is part 0, a shared part after another kind
     * is refused at its position; shared-split), then packs by platform, then icons parts by their
     * first icon name, then screens parts by their first screen id, so a doubled kind or a part out of
     * that order is refused at its position; screens parts name sorted template ids, and a screen in
     * two parts is refused at the later one; icons parts name sorted icons, only the first may name
     * none, and an icon in two parts is refused at the later one (rule PART, as the platform's
     * `_order_problem`). Media parts come last, by name, a chunked picture's chunks consecutive and in
     * order ([mediaProblem]; release-pictures). A release with no icons part is refused at `/parts`.
     */
    private fun shapeProblem(parts: List<IndexPart>): PartRefusal? {
        val screens = mutableSetOf<String>()
        val drawn = mutableSetOf<String>()
        var iconParts = 0
        var previous: Pair<Int, String>? = null
        var picture: IndexPart? = null
        var joined = 0L
        parts.forEachIndexed { position, part ->
            if (!SHA256.matches(part.sha256) || part.bytes < 1) return partRule(position)
            if (part.bytes > BaseProfile.Budgets.BUNDLE_BYTES) return partLimit(position, BaseProfile.Budgets.BUNDLE_BYTES.toLong(), part.bytes)
            mediaProblem(position, part, picture, joined)?.let { return it }
            if (part.kind == BundleIndex.MEDIA) {
                joined = if ((part.chunk ?: 0) == 0) part.bytes else joined + part.bytes
                picture = part
                // A later chunk of the picture before it: its order was held by that picture's first chunk.
                if ((part.chunk ?: 0) > 0) return@forEachIndexed
            }
            val rank = RANKS[part.kind] ?: return partRule(position)
            if ((part.kind == BundleIndex.PACK) != (part.platform != null) || (part.kind == BundleIndex.SCREENS) != (part.screens != null)) return partRule(position)
            if ((part.kind == BundleIndex.SCREENS) != (part.components != null)) return partRule(position)
            if ((part.kind == BundleIndex.ICONS) != (part.icons != null)) return partRule(position)
            val ids = part.screens
            if (ids != null && (ids.isEmpty() || ids != ids.sorted())) return partRule(position)
            val names = part.icons
            if (names != null) {
                if (names != names.sorted() || (iconParts > 0 && names.isEmpty())) return partRule(position)
                if (names.any { !drawn.add(it) }) return partRule(position)
                iconParts++
            }
            if (part.platform != null && part.platform !in PLATFORMS) return partRule(position)
            if (position == 0 && part.kind != BundleIndex.SHARED) return partRule(0)
            val key = rank to (part.platform ?: ids?.first() ?: names?.firstOrNull() ?: part.name ?: "")
            val before = previous
            if (part.kind == BundleIndex.SHARED && before != null && before.first != RANKS.getValue(BundleIndex.SHARED)) return partRule(position)
            if (part.kind != BundleIndex.SHARED && before != null && (key.first < before.first || (key.first == before.first && key.second <= before.second))) return partRule(position)
            previous = key
            if (ids != null && ids.any { !screens.add(it) }) return partRule(position)
        }
        if (parts.isEmpty()) return partRule(0)
        picture?.let { last -> if (last.chunks != null && last.chunk != last.chunks - 1) return partRule(parts.lastIndex) }
        return if (iconParts == 0) rule(BundleRule.PART, "parts", part = 0) else null
    }

    private val RANKS = mapOf(BundleIndex.SHARED to 0, BundleIndex.PACK to 1, BundleIndex.ICONS to 2, BundleIndex.SCREENS to 3, BundleIndex.MEDIA to 4)

    private val NAME = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")

    /** The picture types a release carries, each with the first bytes its body starts with. */
    const val PNG = "image/png"
    const val JPEG = "image/jpeg"
    const val WEBP = "image/webp"

    /**
     * A media entry's own shape (release-pictures), given the media entry before it ([before]) and the
     * bytes of its picture's chunks so far ([joined]): only a media entry carries `name`, `type` and
     * `scale`, each well formed; `chunk`, `chunks` and `whole` come together, a chunked picture's whole
     * is over one download and every chunk but its last exactly one download, and a chunk after the
     * first follows its picture's previous chunk with the same name, type, scale, count and whole, the
     * last making the whole's length; a picture's chunks are not left unfinished by another entry. A
     * name in two pictures is refused by the order (by name, strictly). Rule PART at [position].
     */
    private fun mediaProblem(position: Int, part: IndexPart, before: IndexPart?, joined: Long): PartRefusal? {
        val media = part.kind == BundleIndex.MEDIA
        val chunked = part.chunk != null
        val open = before != null && before.chunks != null && before.chunk != before.chunks - 1
        if (!media) {
            val any = part.name != null || part.type != null || part.scale != null || part.chunk != null || part.chunks != null || part.whole != null
            return if (any || open) partRule(position) else null
        }
        val name = part.name ?: return partRule(position)
        if (!NAME.matches(name) || part.type !in TYPES || part.scale == null || part.scale !in 1..3) return partRule(position)
        if (chunked != (part.chunks != null) || chunked != (part.whole != null)) return partRule(position)
        val chunk = part.chunk ?: 0
        if (chunked) {
            val count = checkNotNull(part.chunks)
            val whole = checkNotNull(part.whole)
            val download = BaseProfile.Budgets.BUNDLE_BYTES.toLong()
            if (count < 2 || chunk !in 0 until count || !SHA256.matches(whole.sha256) || whole.bytes <= download) return partRule(position)
            // Every chunk but the last is exactly one download (the platform's `bundle_media`).
            if (chunk < count - 1 && part.bytes != download) return partRule(position)
            val made = (if (chunk == 0) 0L else joined) + part.bytes
            if (chunk == count - 1 && made != whole.bytes) return partRule(position)
            if (chunk < count - 1 && made >= whole.bytes) return partRule(position)
        }
        if (chunk > 0) {
            val previous = before ?: return partRule(position)
            val same = previous.name == name && previous.type == part.type && previous.scale == part.scale &&
                previous.chunks == part.chunks && previous.whole == part.whole && previous.chunk == chunk - 1
            if (!same) return partRule(position)
        } else if (open) {
            return partRule(position)
        }
        return null
    }

    private val TYPES = setOf(PNG, JPEG, WEBP)

    /** Whether [bytes] start as a picture of [type] does: PNG's signature, JPEG's SOI marker, WebP's RIFF header. */
    fun isType(type: String, bytes: ByteArray): Boolean = when (type) {
        PNG -> bytes.startsWith(PNG_SIGNATURE)
        JPEG -> bytes.startsWith(JPEG_SIGNATURE)
        WEBP -> bytes.size >= 12 && bytes.startsWith(RIFF) && bytes.copyOfRange(8, 12).contentEquals(WEBP_TAG)
        else -> false
    }

    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val RIFF = "RIFF".encodeToByteArray()
    private val WEBP_TAG = "WEBP".encodeToByteArray()

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    /**
     * One part as read ([bytes], at most its stated length plus one): its length and hash, then its
     * schema for its [IndexPart.kind], at [position]. A body past its stated bytes is `partBytes`.
     */
    fun checked(position: Int, entry: IndexPart, bytes: ByteArray): PartRefusal? {
        if (bytes.size.toLong() > entry.bytes) return partLimit(position, entry.bytes, bytes.size.toLong())
        return (open(position, entry, bytes) as? Result.Failed)?.refusal
    }

    /**
     * One held part's [bytes] checked against its index entry and decoded once (lazy-release): its
     * length and hash, then its schema for its kind; any break is rule PART at [position]. The value is
     * what [Head.add] and [templatesOf] take.
     */
    internal fun open(position: Int, entry: IndexPart, bytes: ByteArray): Result<Any> =
        if (!intact(entry, bytes)) failure(wrongPart(position)) else decode(position, entry, bytes)

    /** Whether [bytes] are the part [entry] names: its stated length and its hash. */
    internal fun intact(entry: IndexPart, bytes: ByteArray): Boolean = bytes.size.toLong() == entry.bytes && hash(bytes) == entry.sha256

    /** Intact [bytes] of [entry] decoded by the schema of its kind, once; a part that is not one is rule PART at [position]. */
    internal fun decode(position: Int, entry: IndexPart, bytes: ByteArray): Result<Any> {
        if (entry.kind != BundleIndex.MEDIA) nestingProblem(bytes, position, "parts", position.toString())?.let { return failure(it) }
        return parsed(entry, bytes)?.let { Result.Ok(it) } ?: failure(wrongPart(position))
    }

    /** The templates of a part [open] decoded, or null when it is not a screens part. */
    internal fun templatesOf(part: Any): Map<String, BundleTemplate>? = (part as? ScreensPart)?.templates

    private fun parsed(entry: IndexPart, bytes: ByteArray): Any? = when (entry.kind) {
        BundleIndex.SHARED -> decode(SharedPart.serializer(), bytes)
            ?.takeIf { it.part == BundleIndex.PART_FORMAT && it.kind == entry.kind && it.shaped }
        BundleIndex.PACK -> decode(PackPart.serializer(), bytes)
            ?.takeIf { it.part == BundleIndex.PART_FORMAT && it.kind == entry.kind && it.platform == entry.platform }
        BundleIndex.SCREENS -> decode(ScreensPart.serializer(), bytes)
            ?.takeIf { it.part == BundleIndex.PART_FORMAT && it.kind == entry.kind && it.templates.keys.sorted() == entry.screens &&
                    ReleaseFit.hardComponents(it.templates.values.flatMap { t -> t.template.components }) == entry.components }
        BundleIndex.ICONS -> decode(IconsPartBody.serializer(), bytes)
            ?.takeIf { it.part == BundleIndex.PART_FORMAT && it.kind == entry.kind && it.icons.keys.sorted() == entry.icons && it.head != null }
        // A picture's bytes, never parsed: its first chunk must start as its type does.
        BundleIndex.MEDIA -> MediaBody.takeIf { (entry.chunk ?: 0) > 0 || isType(checkNotNull(entry.type), bytes) }
        else -> null
    }

    /**
     * The one bundle document of [release] for a device of [platform], from [parts] (each part's
     * bytes by its hash, already checked by [checked]), assembled in index order whatever order they
     * arrived in: its [Head] with every screens part's templates. A whole document, for a test or a
     * tool; a device opens a release in pieces (lazy-release) and never holds every template.
     */
    fun assemble(release: IndexedRelease, platform: String, parts: Map<String, ByteArray>): Result<BundleDocument> {
        val head = Head(release, platform)
        val templates = linkedMapOf<String, BundleTemplate>()
        for ((position, entry) in release.needed(platform)) {
            val bytes = parts[entry.sha256] ?: return failure(wrongPart(position))
            val part = when (val read = decode(position, entry, bytes)) {
                is Result.Ok -> read.value
                is Result.Failed -> return read
            }
            if (part === MediaBody) continue
            val screens = templatesOf(part)
            if (screens != null) templates.putAll(screens) else head.add(position, part)?.let { return failure(it) }
        }
        return when (val document = head.document()) {
            is Result.Ok -> Result.Ok(document.value.copy(templates = templates))
            is Result.Failed -> document
        }
    }

    /**
     * What every screen of [release] shares, for a device of [platform] (lazy-release): its shared,
     * pack and icons parts merged in index order into a bundle document with no templates, which the
     * head rules judge at start. The shared parts merge as [Shared.merge] says (shared-split). A pack
     * part for another platform stands in as an empty entry, never read, so the whole-bundle rules see
     * which platforms the release serves. The icons parts merge into one [BundleIcons]: the first
     * carries the set's head and no other does (rule PART at the one that breaks it).
     */
    internal class Head(private val release: IndexedRelease, private val platform: String) {
        private val shared = Shared()
        private var pack: JsonElement? = null
        private var head: IconsPartBody? = null
        private val drawings = linkedMapOf<String, IconDrawing>()

        private val strings = SharedStrings()

        /** Adds the part at [position], as [open] decoded it; a screens part is not the head's. */
        fun add(position: Int, part: Any): PartRefusal? {
            when (part) {
                is SharedPart -> shared.merge(position, strings.of(part))?.let { return it }
                is PackPart -> pack = part.pack
                is IconsPartBody -> {
                    if ((head == null) != (part.head == true)) return wrongPart(position)
                    if (head == null) head = part
                    drawings.putAll(part.icons)
                }
                else -> return wrongPart(position)
            }
            return null
        }

        fun document(): Result<BundleDocument> {
            val flows = shared.flows ?: return failure(partRule(0))
            val icons = head?.let {
                BundleIcons(
                    set = checkNotNull(it.set), style = checkNotNull(it.style), stroke = it.stroke, box = checkNotNull(it.box),
                    upstream = checkNotNull(it.upstream), notice = checkNotNull(it.notice), roles = checkNotNull(it.roles), icons = drawings,
                )
            } ?: return failure(rule(BundleRule.PART, "parts", part = 0))
            val version = shared.version
            if (version != null && shared.scopes.isEmpty()) return failure(partRule(0))
            val platforms = release.all.filter { it.kind == BundleIndex.PACK }.mapNotNull { it.platform }.toSet()
            val placeholder = JsonObject(emptyMap())
            val packs = if (platforms.isEmpty()) null else BundlePacks(
                android = if (BundlePacks.ANDROID !in platforms) null else if (platform == BundlePacks.ANDROID) pack else placeholder,
                ios = if (BundlePacks.IOS !in platforms) null else if (platform == BundlePacks.IOS) pack else placeholder,
            )
            val index = release.index
            return Result.Ok(
                BundleDocument(
                    bundle = BundleIndex.FORMAT,
                    profile = index.profile,
                    version = index.version,
                    requires = index.requires,
                    templates = emptyMap(),
                    flows = flows,
                    states = version?.let { BundleStates(it, shared.scopes) },
                    actions = shared.actions.takeIf { it.isNotEmpty() },
                    packs = packs,
                    icons = icons,
                    rules = shared.rules,
                ),
            )
        }
    }

    /**
     * The keys and string values of the scopes a release's shared parts hold, each kept once
     * (lazy-release): an app of many screens has a scope per screen, and their schemas repeat the same
     * few words (`type`, `maxLength`, `x-orchel-class`, `public`…), which the device would otherwise
     * hold once per node for the life of the release. The documents are equal to what was read.
     */
    private class SharedStrings {
        private val keys = HashMap<String, String>()
        private val values = HashMap<String, JsonPrimitive>()

        fun of(part: SharedPart): SharedPart {
            val states = part.states ?: return part
            val scopes = states.scopes ?: return part
            return part.copy(states = states.copy(scopes = scopes.mapValues { (_, entry) -> entry.copy(scope = of(entry.scope) as JsonObject) }))
        }

        private fun of(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(LinkedHashMap<String, JsonElement>(element.size * 2).also { map -> for ((key, value) in element) map[keys.getOrPut(key) { key }] = of(value) })
            is JsonArray -> JsonArray(element.map(::of))
            is JsonPrimitive -> values.getOrPut(element.toString()) { element }
        }
    }

    /**
     * The shared parts merged in index order (shared-split; the platform's `_merge_shared`): the first,
     * at position 0, carries the flow, the rules and, when the release has state rules, the state version;
     * a later one carries none of them and holds a scope or an action; the scopes are concatenated and the actions
     * merged. Each break is rule PART at that part's position: a first part with no flow, no rules or
     * states with no version, a later part with the head or holding nothing, a scope with no state
     * version before it, a scope or action id another shared part holds. [assemble] then refuses a
     * state version with no scope at part 0.
     */
    private class Shared {
        var flows: Map<String, BundleFlow>? = null
        var rules: Map<String, SurfaceRules>? = null
        var version: Int? = null
        val scopes = linkedMapOf<String, BundleScope>()
        val actions = linkedMapOf<String, BundleActions>()

        fun merge(position: Int, part: SharedPart): PartRefusal? {
            val states = part.states
            if (position == 0) {
                if (part.flows == null || part.rules == null || (states != null && states.version == null)) return partRule(position)
                flows = part.flows
                rules = part.rules
                version = states?.version
            } else {
                if (part.flows != null || part.rules != null || states?.version != null) return partRule(position)
                if (states == null && part.actions == null) return partRule(position)
                if (states != null && version == null) return partRule(position)
            }
            val held = states?.scopes.orEmpty()
            if (held.keys.any { it in scopes }) return partRule(position)
            scopes.putAll(held)
            val declared = part.actions.orEmpty()
            if (declared.keys.any { it in actions }) return partRule(position)
            actions.putAll(declared)
            return null
        }
    }

    private fun <T> decode(serializer: KSerializer<T>, bytes: ByteArray): T? = try {
        json.decodeFromString(serializer, bytes.decodeToString())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun failure(refusal: PartRefusal) = Result.Failed(refusal)

    /** A step that holds, or the refusal it is reported as. */
    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>
        class Failed(val refusal: PartRefusal) : Result<Nothing>
    }
}
