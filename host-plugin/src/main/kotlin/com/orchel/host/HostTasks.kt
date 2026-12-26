package com.orchel.host

import groovy.json.JsonException
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.File
import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * The release the app carries (bundle-parts-device): from [baselineDirectory], a folder in the
 * baseline's layout (`index.json`, `index.sig`, `parts/<sha256>`, as the platform's `write_release`
 * and Forge write it), the assets `orchel/baseline/index.json`, `index.sig` and `parts/<sha256>` for
 * the parts an Android device reads: the child indexes, the shared part, the Android pack and every
 * screens part, never another platform's pack. The SDK reads them in place. Each is checked against
 * the length and SHA-256 its index gives it (bundle-parts-forge): a part the index names that the
 * folder lacks, or whose bytes are not the index's, fails the build, naming it, as does a missing
 * index or signature.
 */
@DisableCachingByDefault(because = "Copies files")
abstract class PrepareBaseline : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val baselineFiles: ConfigurableFileCollection

    @get:Internal
    abstract val baselineDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val folder = baselineDirectory.orNull?.asFile
            ?: throw GradleException("No baseline folder: the app's project.json names no profile; set orchelHost.profile or orchelHost.baseline")
        val index = folder.resolve("index.json").takeIf { it.isFile } ?: throw GradleException("No baseline index: ${folder.resolve("index.json")} (a release build carries its release: Forge writes it; locally, make release-parts)")
        val signature = folder.resolve("index.sig").takeIf { it.isFile } ?: throw GradleException("No baseline signature: ${folder.resolve("index.sig")}")
        val parts = folder.resolve("parts")
        /** A part's file, checked against the length and SHA-256 [entry] gives it. */
        fun part(entry: Any?): Pair<String, File> {
            val ref = entry as? Map<*, *> ?: throw GradleException("Not a part entry in $index: $entry")
            val sha = ref["sha256"] as? String
            val bytes = (ref["bytes"] as? Number)?.toLong()
            if (sha == null || !SHA256.matches(sha) || bytes == null) throw GradleException("Not a part entry in $index: $entry")
            val file = parts.resolve(sha).takeIf { it.isFile } ?: throw GradleException("Missing baseline part: ${parts.resolve(sha)}")
            if (file.length() != bytes || sha256(file) != sha) throw GradleException("Baseline part does not match its length and sha256 in the index: $file")
            return sha to file
        }
        val root = JsonSlurper().parse(index) as? Map<*, *> ?: throw GradleException("Not a release index: $index")
        if (root["bundle"] != "orchel.bundle-index/2") throw GradleException("Not a release index (orchel.bundle-index/2): $index")
        val carried = linkedMapOf<String, File>()
        val entries = (root["parts"] as? List<*>) ?: (root["indexes"] as? List<*>).orEmpty().flatMap { ref ->
            val (sha, file) = part(ref)
            carried[sha] = file
            ((JsonSlurper().parse(file) as? Map<*, *>)?.get("parts") as? List<*>) ?: throw GradleException("Not a child index: $file")
        }
        if (entries.isEmpty()) throw GradleException("A release index with no parts: $index")
        for (entry in entries) {
            val ref = entry as? Map<*, *>
            if (ref?.get("kind") == "pack" && ref["platform"] != "android") continue
            val (sha, file) = part(entry)
            carried[sha] = file
        }
        val out = outputDir.get().asFile.apply { deleteRecursively() }.resolve("orchel/baseline").apply { mkdirs() }
        index.copyTo(out.resolve("index.json"))
        signature.copyTo(out.resolve("index.sig"))
        out.resolve("parts").mkdirs()
        for ((sha, file) in carried) file.copyTo(out.resolve("parts/$sha"))
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65_536)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val SHA256 = Regex("[0-9a-f]{64}")
    }
}

/**
 * The project's release signing keys as committed (registry-signing-keys), as the asset
 * `signing/keys.json`. A [release] build always carries them and fails without them, naming the file:
 * when it is missing, is not a pins document naming a key, or lists the development key, which anyone
 * can sign with ([SigningPins]). A debug build carries the file when the project has one, and without
 * it the SDK trusts the development key there.
 */
@DisableCachingByDefault(because = "Copies one file")
abstract class PrepareSigningPins : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val pins: ConfigurableFileCollection

    /** Whether the variant is a release build: any build type that is not debuggable. */
    @get:Input
    abstract val release: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val file = pins.files.firstOrNull { it.isFile }
        if (release.get()) SigningPins.problem(file ?: pins.files.firstOrNull())?.let { throw GradleException(it) }
        file?.copyTo(out.resolve("signing/keys.json"))
    }
}

/**
 * The asset `orchel/build.json` (`orchel.build-info/1`) of a build with inputs. In a release variant it
 * first refuses what the inputs cannot make a release of (a plain-http origin, a password variable that
 * is not set, a missing keystore); each problem names a field, a variable or a path, never a value.
 */
@DisableCachingByDefault(because = "Writes one small file")
abstract class WriteOrchelBuild : DefaultTask() {
    @get:Input
    abstract val buildInfo: Property<String>

    @get:Input
    abstract val problems: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        val found = problems.get()
        if (found.isNotEmpty()) {
            throw GradleException(found.joinToString("\n", "Orchel build inputs: this release build cannot be made:\n") { "  - $it" })
        }
        val out = outputDir.get().asFile.apply { deleteRecursively() }.resolve("orchel").apply { mkdirs() }
        out.resolve("build.json").writeText(buildInfo.get())
    }
}

/**
 * What a development build is told of its project (store-hosts), as the asset `orchel/development.json`:
 * the `profile` whose channel it reads, since it may carry no baseline to take it from, and `testPeople`,
 * the names the app's backend definitions give a development runtime (`auth.subjects`), in their order
 * and once each, for the host's own strip to offer. Written for a debuggable build without inputs and no
 * other, so a store build names nobody. A definition that does not read is the backend's own checks' to
 * report.
 */
@DisableCachingByDefault(because = "Writes one small file")
abstract class WriteDevelopment : DefaultTask() {
    @get:Input
    @get:Optional
    abstract val profile: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val backends: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        val people = backends.files.sortedBy { it.name }.flatMap { file ->
            val definition = try {
                JsonSlurper().parse(file) as? Map<*, *>
            } catch (_: JsonException) {
                null
            }
            ((definition?.get("auth") as? Map<*, *>)?.get("subjects") as? List<*>).orEmpty().filterIsInstance<String>()
        }.distinct()
        val out = outputDir.get().asFile.apply { deleteRecursively() }.resolve("orchel").apply { mkdirs() }
        out.resolve("development.json").writeText(JsonOutput.toJson(mapOf("profile" to profile.orNull, "testPeople" to people)))
    }
}

/**
 * The project's own fonts (project-fonts): `fonts/fonts.json` held to `orchel.project-fonts/1`, each
 * file checked against its `sha256`, then each font file and licence text copied unmodified as the assets
 * `orchel/fonts/<file>`, and the manifest as it is as `orchel/fonts.json`, which `catalog-base` reads. A
 * failure names the file only, before anything compiles.
 */
@DisableCachingByDefault(because = "Copies files")
abstract class PrepareProjectFonts : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val manifest: RegularFileProperty

    /** The manifest's folder, so a changed or added font file reruns the check. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val folder: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val file = manifest.get().asFile
        val from = file.absoluteFile.parentFile
        val source = "${from.name}/${file.name}"
        val fonts = ProjectFonts.parse(file.readText(), source)
        fonts.verify(from, source)
        val out = outputDir.get().asFile.apply { deleteRecursively() }.resolve("orchel").apply { mkdirs() }
        val assets = out.resolve("fonts").apply { mkdirs() }
        for (name in fonts.files) from.resolve(name).copyTo(assets.resolve(name))
        file.copyTo(out.resolve("fonts.json"))
    }
}
