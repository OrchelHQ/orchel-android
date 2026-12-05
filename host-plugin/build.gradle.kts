// The host plugin `ai.orchel.host`, published as `ai.orchel:host-gradle-plugin:<orchel.version>` with its
// plugin marker (release-hosts). Applied by an app's Android host after `com.android.application`; see
// `src/main/kotlin/com/orchel/host/OrchelHostPlugin.kt` for what it does.
//
// Publishing matches the SDK's (`../build.gradle.kts`, sdk-publish): the same version, POM, signing and
// local repository, so `scripts/verify-publication.sh` checks it as one of the SDK's artifacts.
import com.vanniktech.maven.publish.DeploymentValidation
import com.vanniktech.maven.publish.GradlePlugin
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Kotlin at Gradle's own embedded version, so a host's build scripts read the plugin's classes.
    `kotlin-dsl`
    alias(libs.plugins.maven.publish)
}

// The SDK's version: one property for the SDK and its plugin.
val orchelVersion: String = providers.fileContents(layout.projectDirectory.file("../gradle.properties")).asText
    .map { text -> Properties().apply { load(text.reader()) }.getProperty("orchel.version") ?: error("No orchel.version in ../gradle.properties") }
    .get()
group = "ai.orchel"
version = orchelVersion
description = "The Orchel host plugin: an app's Android host made a store build from one build-inputs file."

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

gradlePlugin {
    plugins {
        create("host") {
            id = "ai.orchel.host"
            implementationClass = "com.orchel.host.OrchelHostPlugin"
            displayName = "Orchel host"
            description = project.description
        }
    }
}

// The functional tests apply `com.android.application` from the same classpath as the plugin under test,
// so both see one copy of the Android Gradle plugin's API.
val testAgp: Configuration = configurations.create("testAgp")

dependencies {
    compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
    testAgp("com.android.tools.build:gradle:${libs.versions.agp.get()}")
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(testAgp)
}

tasks.test {
    useJUnit()
    // Each functional test configures a real Android project.
    maxParallelForks = 1
}

val signingKey: Provider<String> = providers.environmentVariable("SIGNING_KEY")
    .orElse(providers.gradleProperty("signingInMemoryKey"))
    .filter { it.isNotBlank() }
val signingKeyPassword: Provider<String> = providers.environmentVariable("SIGNING_KEY_PASSWORD")
    .orElse(providers.gradleProperty("signingInMemoryKeyPassword"))
    .orElse("")
// A relative `-Porchel.publicationDir` resolves against the SDK's root, as the SDK's own build does.
val publicationDir: Provider<Directory> = providers.gradleProperty("orchel.publicationDir")
    .map { layout.projectDirectory.dir("..").dir(it) }
    .orElse(layout.projectDirectory.dir("../build/publication-repo"))
val mirrorUrl = "https://github.com/OrchelHQ/orchel-android"

mavenPublishing {
    configure(GradlePlugin(JavadocJar.Empty(), SourcesJar.Sources()))
    coordinates("ai.orchel", "host-gradle-plugin", orchelVersion)
    publishToMavenCentral(automaticRelease = false, validateDeployment = DeploymentValidation.VALIDATED)
    if (signingKey.isPresent) signAllPublications()
    pom {
        name.set("Orchel host-gradle-plugin")
        description.set(project.description)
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

publishing {
    repositories {
        maven {
            name = "orchelLocal"
            url = publicationDir.get().asFile.toURI()
        }
    }
}
