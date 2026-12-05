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
 * - **Seed and pins**, in every build: the newest signed bundle of the app's profile as the assets
 *   `orchel/seed.bundle` and `orchel/seed.sig` ([OrchelHostExtension.seedBundle]), and the project's
 *   signing keys as `signing/keys.json` when it has them.
 * - **Build inputs**, with `-Porchel.buildInputs=<file>` or `ORCHEL_BUILD_INPUTS` (a path relative to the
 *   host's Gradle root, or absolute; `orchel.build-inputs/1`): the application ID, version code and name
 *   on the default config, the upload key as every release build type's signing config (passwords read
 *   from the variables the file names), and the asset `orchel/build.json` (environment and origins) that
 *   the SDK's `OrchelBuild` reads. A release build (any build type that is not debuggable) refuses a plain
 *   `http` origin and a password variable that is not set, naming the origin or the variable only.
 * - **Without inputs** the host's own identity, version and signing stand and there is no `build.json`.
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
        host.bundles.convention(host.appDirectory.dir(host.profile.map { "bundles/$it" }))
        host.seedBundle.convention(
            host.bundles.map { dir -> dir.asFile.listFiles().orEmpty().any { SIGNED_BUNDLE.matches(it.name) } }.orElse(false),
        )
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

            if (host.seedBundle.get()) {
                val seed = project.tasks.register("prepare${name}BundleSeed", PrepareBundleSeed::class.java) {
                    bundleDirectory.set(host.bundles)
                    bundleFiles.from(host.bundles)
                }
                assets.addGeneratedSourceDirectory(seed, PrepareBundleSeed::outputDir)
                prepared += seed
            }

            val keys = project.tasks.register("prepare${name}SigningPins", PrepareSigningPins::class.java) {
                pins.from(host.signingPins)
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
