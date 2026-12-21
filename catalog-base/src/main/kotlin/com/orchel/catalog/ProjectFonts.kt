package com.orchel.catalog

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Typeface
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.orchel.core.profile.BaseProfile
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * The project's own fonts (project-fonts): what the host plugin `ai.orchel.host` puts in a store build
 * from the app's `fonts/` folder, the manifest `orchel/fonts.json` (`orchel.project-fonts/1`) and the
 * files, unmodified, under `orchel/fonts/`. Read once per process, from the assets of the context the
 * text is drawn with, as `OrchelBuild` reads `orchel/build.json`. A binary without the asset, or with
 * one that does not parse, has no project fonts, and nothing fails: a pack naming one of its families
 * falls back to its next name. An entry naming a family the SDK carries is ignored, since the carried
 * file always draws.
 *
 * The Studio's emulator preview (preview-fonts) adds a second source: the same layout in a folder the
 * preview service fills before the preview host starts ([OrchelPreviewFonts.readFrom]). Its families
 * come after the binary's own, and it is read only in a debuggable binary, from inside the app's own
 * files, so a store build only ever draws what it carries.
 */
internal object ProjectFonts {
    const val ASSET = "orchel/fonts.json"
    const val SCHEMA = "orchel.project-fonts/1"
    private const val FOLDER = "orchel/fonts/"
    /** The preview's folder holds what the assets' `orchel/` does. */
    private const val MANIFEST = "fonts.json"
    private const val FILES = "fonts"
    private const val MAX_BYTES = 128 * 1024
    private const val MAX_FONTS = 64

    private val FILE = Regex("""^[a-z0-9][a-z0-9-]{0,62}\.(ttf|otf)$""")

    /**
     * One file of a project family: a variable file draws [minWeight] to [maxWeight] through its axis, a
     * static one is its one weight. [folder] is the preview's folder it is read from, or null for the
     * binary's assets. [italic] (census-batch-2): an italic face, read from the file by the service; an
     * italic entry may name a family the SDK carries, whose compiled faces are upright only.
     */
    data class Entry(val family: String, val file: String, val minWeight: Int, val maxWeight: Int, val variable: Boolean, val folder: File? = null, val italic: Boolean = false)

    @Volatile private var families: Map<String, List<Entry>>? = null

    /** The preview's folder ([OrchelPreviewFonts.readFrom]), once accepted. */
    @Volatile private var previewFolder: File? = null

    /**
     * Which set of the project's files draws: a new folder ([readFrom]) is a new generation, so Compose's own
     * caches of what a [ProjectFont] resolved to (a face, or none and the next font of the list) are not
     * reused for the new files (a face from an earlier screen that had none drew its fallback after).
     */
    @Volatile var generation = 0
        private set

    /** The typefaces drawn, by file and axis value, so a family's instance is read from the assets once. */
    private val typefaces = ConcurrentHashMap<String, Typeface>()

    /** The project's families in this process's binary, read on first use from [context]'s assets. */
    fun of(context: Context): Map<String, List<Entry>> = families ?: synchronized(this) {
        families ?: run {
            val own = read {
                try {
                    context.assets.open(ASSET)
                } catch (e: FileNotFoundException) {
                    null
                }
            }
            val folder = previewFolder ?: return@run own
            val pushed = read {
                try {
                    FileInputStream(File(folder, MANIFEST))
                } catch (e: FileNotFoundException) {
                    null
                }
            }
            own + pushed.filterKeys { it !in own }.mapValues { (_, files) -> files.map { it.copy(folder = folder) } }
        }.also { families = it }
    }

    /**
     * Whether [folder] may be read for [context]'s binary: only a debuggable one (a store build never
     * is), and only from inside its own files.
     */
    internal fun accepts(debuggable: Boolean, folder: File, filesDir: File): Boolean {
        if (!debuggable) return false
        val inside = try {
            val own = filesDir.canonicalFile
            generateSequence(folder.canonicalFile) { it.parentFile }.any { it == own }
        } catch (e: java.io.IOException) {
            false
        }
        return inside
    }

    /** See [OrchelPreviewFonts.readFrom]. */
    fun readFrom(context: Context, folder: File): Boolean {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!accepts(debuggable, folder, context.filesDir)) return false
        synchronized(this) {
            previewFolder = folder.canonicalFile
            families = null
            typefaces.clear()
            generation++
        }
        // The folder's families may draw where the assets' did not: their heights are looked for again.
        NaturalLineHeights.forget()
        return true
    }

    /** The families in what [open] gives, or none when it gives nothing, too much or what is not the contract. */
    internal fun read(open: () -> InputStream?): Map<String, List<Entry>> {
        val bytes = try {
            open()?.use { stream ->
                val buffer = ByteArray(MAX_BYTES + 1)
                var size = 0
                while (size < buffer.size) {
                    val n = stream.read(buffer, size, buffer.size - size)
                    if (n < 0) break
                    size += n
                }
                buffer.copyOf(size)
            }
        } catch (e: java.io.IOException) {
            null
        } ?: return emptyMap()
        if (bytes.size > MAX_BYTES) return emptyMap()
        return parse(bytes.decodeToString()) ?: emptyMap()
    }

    /** The manifest's families, without the carried ones; null when [text] is not `orchel.project-fonts/1` as the plugin writes it. */
    internal fun parse(text: String): Map<String, List<Entry>>? {
        val root = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        } ?: return null
        if ((root["schema"] as? JsonPrimitive)?.takeIf { it.isString }?.content != SCHEMA) return null
        val list = root["fonts"] as? JsonArray ?: return null
        if (list.size > MAX_FONTS) return null
        val entries = list.map { element ->
            val font = element as? JsonObject ?: return null
            fun string(key: String) = (font[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val family = string("family")?.takeIf { it.isNotEmpty() && it.length <= 63 } ?: return null
            val file = string("file")?.takeIf { FILE.matches(it) } ?: return null
            val weights = font["weights"] as? JsonObject ?: return null
            val min = (weights["min"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..1000 } ?: return null
            val max = (weights["max"] as? JsonPrimitive)?.intOrNull?.takeIf { it in min..1000 } ?: return null
            val variable = (font["variable"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
            // census-batch-2: an italic face (absent, upright); anything but a boolean is not the contract.
            val italic = when (val raw = font["italic"]) {
                null -> false
                else -> (raw as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
            }
            Entry(family, file, min, max, variable, italic = italic)
        }
        // A carried family's upright file always draws; its italic comes only from the project (census-batch-2).
        return entries.filter { it.italic || it.family !in BaseProfile.carriedFamilies }.groupBy { it.family }
    }

    /**
     * The file of [entries] that draws [weight], and the weight it draws at: the file covering it, else
     * the nearest by the CSS font-matching order (from 400 to 500 the heavier up to 500 first, then the
     * lighter, then the heavier; below 400 the lighter first; above 500 the heavier first), so a static
     * family's 700 file draws a 700 and its 400 file a 500.
     */
    internal fun choose(entries: List<Entry>, weight: Int, italic: Boolean = false): Pair<Entry, Int>? {
        // census-batch-2: the faces of the style asked for; a family with no italic face draws its upright ones (never slanted).
        val faces = entries.filter { it.italic == italic }.ifEmpty { entries.filter { !it.italic } }
        // A carried family's project entries are italic only: with none for this weight's style it is not the project's to draw.
        return faces.map { it to weight.coerceIn(it.minWeight, it.maxWeight) }.minByOrNull { (_, drawn) -> distance(weight, drawn) }
    }

    private fun distance(desired: Int, drawn: Int): Int = when {
        drawn == desired -> 0
        desired in 400..500 -> when {
            drawn in desired..500 -> drawn - desired
            drawn < desired -> 1000 + desired - drawn
            else -> 2000 + drawn - desired
        }
        desired < 400 -> if (drawn < desired) desired - drawn else 1000 + drawn - desired
        else -> if (drawn > desired) drawn - desired else 1000 + desired - drawn
    }

    /** Whether a file has an optical size axis (text-conformance), read from it once. */
    private val opticals = ConcurrentHashMap<String, Boolean>()

    private fun hasOpticalSize(context: Context, entry: Entry): Boolean =
        opticals.getOrPut("${entry.folder ?: ""}/${entry.file}#$generation") {
            try {
                val open = entry.folder?.let { FileInputStream(File(File(it, FILES), entry.file)) } ?: context.assets.open(FOLDER + entry.file)
                open.use { OPTICAL_SIZE in variationAxes(it.readBytes()) }
            } catch (e: java.io.IOException) {
                false
            }
        }

    /** [family] at [weight] (and, where its file has the axis, at the optical size of [size]) from the project's files, or null (and the next font of the pack's list draws) when the binary lacks it or it does not load. */
    fun load(context: Context, family: String, weight: FontWeight, italic: Boolean = false, size: Float? = null): Typeface? {
        val (entry, drawn) = choose(of(context)[family] ?: return null, weight.weight, italic) ?: return null
        val optical = size?.takeIf { entry.variable && hasOpticalSize(context, entry) }
        val file = if (entry.variable) "${entry.file}@$drawn${optical?.let { "/$it" }.orEmpty()}" else entry.file
        val key = if (entry.folder != null) "preview:$file" else file
        typefaces[key]?.let { return it }
        val variation = if (entry.variable) FontVariation.Settings(*listOfNotNull(FontVariation.weight(drawn), optical?.let { FontVariation.Setting(OPTICAL_SIZE, it) }).toTypedArray()) else FontVariation.Settings()
        return try {
            val font = (
                if (entry.folder != null) {
                    Font(file = File(File(entry.folder, FILES), entry.file), weight = weight, style = if (entry.italic) FontStyle.Italic else FontStyle.Normal, variationSettings = variation)
                } else {
                    Font(path = FOLDER + entry.file, assetManager = context.assets, weight = weight, style = if (entry.italic) FontStyle.Italic else FontStyle.Normal, variationSettings = variation)
                }
                ) as AndroidFont
            font.typefaceLoader.loadBlocking(context, font)
        } catch (e: RuntimeException) {
            null
        }?.also { typefaces[key] = it }
    }
}

/** The variation axes a TrueType or OpenType [file] has, by tag; none for a static file or one that is no font. */
internal fun variationAxes(file: ByteArray): Set<String> = try {
    val font = java.nio.ByteBuffer.wrap(file)
    fun tag(at: Int) = String(file, at, 4, Charsets.ISO_8859_1)
    val table = (0 until font.getShort(4)).map { 12 + 16 * it }.firstOrNull { tag(it) == "fvar" }
    if (table == null) {
        emptySet()
    } else {
        val fvar = font.getInt(table + 8)
        val axes = fvar + font.getShort(fvar + 4)
        val step = font.getShort(fvar + 10)
        (0 until font.getShort(fvar + 8)).mapTo(mutableSetOf()) { tag(axes + it * step) }
    }
} catch (e: IndexOutOfBoundsException) {
    emptySet()
}

/**
 * One weight of a project family (project-fonts), as a pack's font list holds it: which file draws is
 * decided when the text is drawn, with the drawing context's assets, so building a pack's tokens needs
 * no context and reads no file. It claims the weight asked for, so nothing is synthesised over it, and
 * is OptionalLocal: a binary without the family yields to the next font.
 */
internal class ProjectFont(
    val family: String,
    override val weight: FontWeight,
    override val style: FontStyle = FontStyle.Normal,
    /** The text's size, for a file with an optical size axis (text-conformance). */
    val size: Float? = null,
    private val generation: Int = ProjectFonts.generation,
) : AndroidFont(FontLoadingStrategy.OptionalLocal, Loader, FontVariation.Settings()) {

    // The generation of the project's files ([ProjectFonts.generation]) is part of what it is, so Compose resolves it again for new files.
    override fun equals(other: Any?): Boolean =
        other is ProjectFont && other.family == family && other.weight == weight && other.style == style && other.size == size && other.generation == generation

    override fun hashCode(): Int = (((31 * family.hashCode() + weight.hashCode()) * 31 + style.hashCode()) * 31 + size.hashCode()) * 31 + generation

    override fun toString(): String = "ProjectFont($family, ${weight.weight}${if (style == FontStyle.Italic) ", italic" else ""})"

    private object Loader : TypefaceLoader {
        // census-batch-2: an italic one draws the family's italic file; a family with none, its upright file (claimed italic, so never slanted).
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface? =
            (font as? ProjectFont)?.let { ProjectFonts.load(context, it.family, it.weight, it.style == FontStyle.Italic, it.size) }

        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? = loadBlocking(context, font)
    }
}
