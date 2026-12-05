package com.orchel.host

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
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

internal val SIGNED_BUNDLE = Regex("""bundle@(\d+)\.json""")

/** The newest signed bundle of the app's profile, as the assets `orchel/seed.bundle` and `orchel/seed.sig`. */
@DisableCachingByDefault(because = "Copies two files")
abstract class PrepareBundleSeed : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val bundleFiles: ConfigurableFileCollection

    @get:Internal
    abstract val bundleDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val releases = bundleDirectory.orNull?.asFile
            ?: throw GradleException("No bundle folder: the app's project.json names no profile; set orchelHost.profile or orchelHost.bundles")
        val latest = releases.listFiles().orEmpty()
            .mapNotNull { SIGNED_BUNDLE.matchEntire(it.name)?.groupValues?.get(1)?.toInt() }
            .maxOrNull() ?: throw GradleException("No signed bundle in $releases")
        val signature = releases.resolve("bundle@$latest.sig")
        if (!signature.isFile) throw GradleException("Missing bundle signature: $signature")
        val out = outputDir.get().asFile.apply { deleteRecursively() }.resolve("orchel").apply { mkdirs() }
        releases.resolve("bundle@$latest.json").copyTo(out.resolve("seed.bundle"))
        signature.copyTo(out.resolve("seed.sig"))
    }
}

/** The project's release signing keys as committed (registry-signing-keys), as the asset `signing/keys.json`; nothing when the project has none. */
@DisableCachingByDefault(because = "Copies one file")
abstract class PrepareSigningPins : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val pins: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        pins.files.firstOrNull { it.isFile }?.copyTo(out.resolve("signing/keys.json"))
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
