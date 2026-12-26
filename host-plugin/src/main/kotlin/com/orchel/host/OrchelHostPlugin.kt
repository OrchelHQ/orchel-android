package com.orchel.host

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import groovy.json.JsonSlurper
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskProvider

/**
 * `ai.orchel.host` (release-hosts): what an app's Android host needs from Orchel to build, in one plugin
 * applied after `com.android.application`, so a host written once never changes for a store build.
 *
 * - **Baseline and pins**, in every build: the release the app carries, from `bundles/<profile>/baseline`
 *   in the baseline's layout, as the assets `orchel/baseline/` with the parts an Android device reads,
 *   each checked against its hash ([OrchelHostExtension.baseline], [PrepareBaseline]), and the project's
 *   signing keys as `signing/keys.json` ([PrepareSigningPins]). A release build (any build type that is
 *   not debuggable) always carries both and fails without either, naming the missing index or the pins
 *   file; it also fails on pins that list the development key, which anyone can sign with, so a build
 *   that ships never trusts it. A debug build carries the pins when the project has them.
 * - **Build inputs**, with `-Porchel.buildInputs=<file>` or `ORCHEL_BUILD_INPUTS` (a path relative to the
 *   host's Gradle root, or absolute; `orchel.build-inputs/1`): the application ID, version code and name
 *   on the default config, the upload key as every release build type's signing config (passwords read
 *   from the variables the file names), and the asset `orchel/build.json` (environment and origins) that
 *   the SDK's `OrchelBuild` reads. A release build (any build type that is not debuggable) refuses a plain
 *   `http` origin and a password variable that is not set, naming the origin or the variable only.
 * - **Without inputs** the host's own identity, version and signing stand and there is no `build.json`; a
 *   debug build carries `orchel/development.json`, the project's profile and the names of its backend's
 *   test people ([WriteDevelopment]), which no release build does.
 * - **The project's fonts** (project-fonts), when the app's repository has `fonts/fonts.json`
 *   ([OrchelHostExtension.fonts]): the manifest held to `orchel.project-fonts/1` (no family the SDK
 *   carries, no file twice), each file to its `sha256`, then the fonts and their licence texts unmodified
 *   as the assets `orchel/fonts/` and the manifest as `orchel/fonts.json`, which `catalog-base` reads. A
 *   failure names the file only and fails the build before anything compiles. Without the manifest there
 *   is no task and nothing changes.
 */
class OrchelHostPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val host = project.extensions.create("orchelHost", OrchelHostExtension::class.java)
        host.appDirectory.convention(project.layout.dir(project.provider { project.rootDir.absoluteFile.parentFile }))
        host.profile.convention(
            project.providers.fileContents(host.appDirectory.file("project.json")).asText.map { text ->
                ((JsonSlurper().parseText(text) as? Map<*, *>)?.get("profile") as? String)?.takeIf { it.isNotBlank() }
            },
        )
        host.baseline.convention(host.appDirectory.dir(host.profile.map { "bundles/$it/baseline" }))
        host.shipsBaseline.convention(host.baseline.map { dir -> dir.asFile.resolve("index.json").isFile }.orElse(false))
        host.signingPins.convention(host.appDirectory.file("signing/keys.json"))
        host.fonts.convention(host.appDirectory.file("fonts/fonts.json"))

        var android = false
        project.pluginManager.withPlugin("com.android.application") {
            android = true
            configure(project, host)
        }
        project.afterEvaluate {
            if (!android) throw GradleException("ai.orchel.host is for an app's Android host: apply com.android.application in the same plugins block")
        }
    }

    private fun configure(project: Project, host: OrchelHostExtension) {
        val inputs = inputsFile(project)?.let { file ->
            val text = project.providers.fileContents(project.layout.projectDirectory.file(file.absolutePath)).asText.orNull
                ?: throw GradleException("Orchel build inputs: no file at $file")
            BuildInputs.parse(text, file.absoluteFile.parentFile, file.path)
        }
        val components = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)

        // Filled in finalizeDsl, read in onVariants (which AGP runs after it).
        val releaseBuildTypes = mutableSetOf<String>()
        val releaseProblems = mutableListOf<String>()

        components.finalizeDsl { dsl: ApplicationExtension ->
            dsl.buildTypes.filter { !it.isDebuggable }.mapTo(releaseBuildTypes) { it.name }
            if (inputs == null) return@finalizeDsl
            dsl.defaultConfig.applicationId = inputs.applicationId
            dsl.defaultConfig.versionCode = inputs.versionCode
            dsl.defaultConfig.versionName = inputs.versionName
            releaseProblems += inputs.insecureOrigins()
            val signing = inputs.signing ?: return@finalizeDsl
            // Read at configuration, as the Android plugin's signing config takes them; only presence is ever reported.
            val storePassword = project.providers.environmentVariable(signing.storePasswordEnv).orNull
            val keyPassword = project.providers.environmentVariable(signing.keyPasswordEnv).orNull
            if (storePassword == null) releaseProblems += "android.signing.storePasswordEnv names ${signing.storePasswordEnv}, which is not set"
            if (keyPassword == null && signing.keyPasswordEnv != signing.storePasswordEnv) {
                releaseProblems += "android.signing.keyPasswordEnv names ${signing.keyPasswordEnv}, which is not set"
            }
            if (!signing.keystore.isFile) releaseProblems += "android.signing.keystore: no file at ${signing.keystore}"
            if (storePassword == null || keyPassword == null || !signing.keystore.isFile) return@finalizeDsl
            val upload = dsl.signingConfigs.create("orchelUpload").apply {
                storeFile = signing.keystore
                this.storePassword = storePassword
                keyAlias = signing.alias
                this.keyPassword = keyPassword
            }
            dsl.buildTypes.filter { !it.isDebuggable }.forEach { it.signingConfig = upload }
        }

        components.onVariants(components.selector().all()) { variant: ApplicationVariant ->
            val name = variant.name.replaceFirstChar { it.uppercase() }
            val assets = variant.sources.assets ?: throw GradleException("ai.orchel.host: variant ${variant.name} has no assets")
            val prepared = mutableListOf<TaskProvider<out Task>>()

            // A release build always carries its release (bundle-parts-forge): without a baseline it fails, naming it.
            if (host.shipsBaseline.get() || variant.buildType in releaseBuildTypes) {
                val baseline = project.tasks.register("prepare${name}Baseline", PrepareBaseline::class.java) {
                    baselineDirectory.set(host.baseline)
                    // Empty when no profile names a folder, so the task runs and says so instead of
                    // Gradle failing on the absent value while it snapshots the inputs.
                    baselineFiles.from(host.baseline.map { listOf(it) }.orElse(emptyList()))
                }
                assets.addGeneratedSourceDirectory(baseline, PrepareBaseline::outputDir)
                prepared += baseline
            }

            val keys = project.tasks.register("prepare${name}SigningPins", PrepareSigningPins::class.java) {
                pins.from(host.signingPins)
                // A release build never trusts the development key: it fails without the project's own pins.
                release.set(variant.buildType in releaseBuildTypes)
            }
            assets.addGeneratedSourceDirectory(keys, PrepareSigningPins::outputDir)
            prepared += keys

            // Only when the project has fonts, so a build without them has no task and no assets for them.
            val fonts = host.fonts.orNull?.asFile
            if (fonts != null && fonts.isFile) {
                val projectFonts = project.tasks.register("prepare${name}ProjectFonts", PrepareProjectFonts::class.java) {
                    manifest.set(host.fonts)
                    folder.from(fonts.absoluteFile.parentFile)
                }
                assets.addGeneratedSourceDirectory(projectFonts, PrepareProjectFonts::outputDir)
                prepared += projectFonts
            }

            if (inputs != null) {
                val release = variant.buildType in releaseBuildTypes
                val info = project.tasks.register("generate${name}OrchelBuild", WriteOrchelBuild::class.java) {
                    buildInfo.set(inputs.buildInfoJson())
                    problems.set(if (release) releaseProblems.toList() else emptyList())
                }
                assets.addGeneratedSourceDirectory(info, WriteOrchelBuild::outputDir)
                prepared += info
            } else if (variant.buildType !in releaseBuildTypes) {
                val development = project.tasks.register("write${name}Development", WriteDevelopment::class.java) {
                    profile.set(host.profile)
                    backends.from(host.profile.map { profile ->
                        host.appDirectory.dir("backends/$profile").get().asFileTree.matching { include("*.backend.json") }
                    }.orElse(project.files().asFileTree))
                }
                assets.addGeneratedSourceDirectory(development, WriteDevelopment::outputDir)
                prepared += development
            }

            // Before anything compiles, so a release that cannot be made fails at once.
            project.tasks.matching { it.name == "pre${name}Build" }.configureEach { dependsOn(prepared) }
        }
    }

    private fun inputsFile(project: Project): File? {
        val path = project.providers.gradleProperty("orchel.buildInputs")
            .orElse(project.providers.environmentVariable("ORCHEL_BUILD_INPUTS"))
            .orNull?.takeIf { it.isNotBlank() } ?: return null
        return File(path).let { if (it.isAbsolute) it else project.rootDir.resolve(path) }
    }
}
