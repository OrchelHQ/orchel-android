// Plugins are declared here and applied per module. Android modules use AGP's built-in Kotlin.
import com.vanniktech.maven.publish.DeploymentValidation
import com.vanniktech.maven.publish.MavenPublishBaseExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.maven.publish) apply false
}

// Publishing (sdk-publish). A module publishes when it applies `libs.plugins.maven.publish`, and then
// as `ai.orchel:<module>:<orchel.version>`; its platform (Android release variant, Kotlin
// Multiplatform, version catalog) is the plugin's own choice unless the module names one, as `shell`
// does. `scripts/verify-publication.sh` checks the exact set, so a module never publishes by accident.
//
// - Local: `publishAllPublicationsToOrchelLocalRepository` writes a Maven repository to
//   `-Porchel.publicationDir=<dir>` (default `build/publication-repo`). With no signing key, unsigned.
// - Central: `publishToMavenCentral` uploads one deployment, validated and left for a person to
//   publish in the portal (never released automatically), with `mavenCentralUsername` and
//   `mavenCentralPassword` (`ORG_GRADLE_PROJECT_…`, the release workflow's secrets).
// - Signing: an ASCII-armoured secret key in `SIGNING_KEY` and its passphrase in
//   `SIGNING_KEY_PASSWORD` (or the plugin's `signingInMemoryKey` and `signingInMemoryKeyPassword`
//   properties). With neither, nothing is signed.
val orchelVersion: String = providers.gradleProperty("orchel.version").get()
val signingKey: Provider<String> = providers.environmentVariable("SIGNING_KEY")
    .orElse(providers.gradleProperty("signingInMemoryKey"))
    .filter { it.isNotBlank() }
val signingKeyPassword: Provider<String> = providers.environmentVariable("SIGNING_KEY_PASSWORD")
    .orElse(providers.gradleProperty("signingInMemoryKeyPassword"))
    .orElse("")
val publicationDir: Provider<Directory> = providers.gradleProperty("orchel.publicationDir")
    .map { layout.projectDirectory.dir(it) }
    .orElse(layout.buildDirectory.dir("publication-repo"))
val mirrorUrl = "https://github.com/OrchelHQ/orchel-android"

// one-layout-engine: every Android module's JVM tests (Robolectric) load the canvas's layout engine built
// for this machine (catalog-base's buildLayoutEngine, layout-engine/build.sh).
subprojects {
    listOf("com.android.library", "com.android.application").forEach { plugin ->
        pluginManager.withPlugin(plugin) {
            tasks.withType<Test>().configureEach {
                dependsOn(":catalog-base:buildLayoutEngine")
                val os = if (System.getProperty("os.name").lowercase().contains("mac")) "dylib" else "so"
                systemProperty("orchel.layout.lib", rootProject.file("layout-engine/build/out/host/liborchel_layout.$os").absolutePath)
                providers.gradleProperty("orchel.layoutDebug").orNull?.let { systemProperty("orchel.layout.debug", it) }
            }
        }
    }
}

subprojects {
    pluginManager.withPlugin("com.vanniktech.maven.publish") {
        group = "ai.orchel"
        version = orchelVersion
        val module = this@subprojects
        extensions.configure<MavenPublishBaseExtension> {
            coordinates("ai.orchel", module.name, orchelVersion)
            publishToMavenCentral(automaticRelease = false, validateDeployment = DeploymentValidation.VALIDATED)
            if (signingKey.isPresent) signAllPublications()
            pom {
                name.set(module.provider { "Orchel ${module.name}" })
                description.set(module.provider { module.description ?: "The Orchel SDK for Android: ${module.name}." })
                url.set(mirrorUrl)
                inceptionYear.set("2026")
                licenses {
                    license {
                        name.set("Apache-2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set("orchel")
                        name.set("Orchel")
                        url.set("https://orchel.ai")
                    }
                }
                organization {
                    name.set("Orchel")
                    url.set("https://orchel.ai")
                }
                scm {
                    url.set(mirrorUrl)
                    connection.set("scm:git:$mirrorUrl.git")
                    developerConnection.set("scm:git:$mirrorUrl.git")
                }
            }
        }
        if (signingKey.isPresent) {
            extensions.configure<SigningExtension> { useInMemoryPgpKeys(signingKey.get(), signingKeyPassword.get()) }
        }
        extensions.configure<PublishingExtension> {
            repositories {
                maven {
                    name = "orchelLocal"
                    url = publicationDir.get().asFile.toURI()
                }
            }
        }
    }
}
