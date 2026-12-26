# Orchel Android SDK

The Orchel SDK for Android renders server-driven screens natively inside an app's Jetpack Compose
host: a fixed catalog of compiled components, screens delivered as signed, declarative A2UI bundles,
and no downloaded code. Apps built with [Orchel](https://orchel.ai) use it; any Android app can.

This repository is the SDK's public source: one commit per release, tagged with its version. It is
the source of the artifacts on Maven Central under `ai.orchel`.

## Using the SDK

Every module is on Maven Central as `ai.orchel:<module>:<version>`:

| Module | What it is |
|---|---|
| `core` | Contract models, the base profile and its validator, declared actions, hydration, transport, diagnostics (Kotlin Multiplatform; Android uses its JVM variant) |
| `catalog-base` | The base component catalog on Material 3, its theme presets and font set |
| `renderer-compose` | The Jetpack Compose renderer for A2UI surfaces |
| `shell` | The generic shell that hosts one flow |
| `account-google` | Google sign-in through Credential Manager, for an app that offers it |
| `capabilities-biometrics`, `-bluetooth`, `-camera`, `-handoff`, `-haptics`, `-location`, `-notifications`, `-photos`, `-review`, `-scanner`, `-share` | One device capability each; an app adds only the ones it uses, and with them only their permissions |
| `catalog-testing` | Test helpers for a catalog: measuring, semantics checks, a JVM screenshot harness (tests only) |
| `versions` | The SDK's pins as a Gradle version catalog |

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from("ai.orchel:versions:<version>") } }
}

// app/build.gradle.kts
dependencies {
    implementation("ai.orchel:shell:<version>")
    implementation("ai.orchel:capabilities-camera:<version>") // only the capabilities the app uses
    androidTestImplementation("ai.orchel:catalog-testing:<version>")
}
```

### The host plugin

`ai.orchel.host` (`ai.orchel:host-gradle-plugin:<version>`) makes an app's host a store build from one
build-inputs file (`orchel.build-inputs/1`): applied after `com.android.application`, it ships the
newest signed bundle of the app's profile as the seed and the project's signing keys, and with
`-Porchel.buildInputs=<file>` (or `ORCHEL_BUILD_INPUTS`) sets the application ID, version and upload
key and writes `orchel/build.json`, which `OrchelBuild.read(context)` in `shell` reads. When the app's
repository has `fonts/fonts.json` (`orchel.project-fonts/1`), it checks each font file's hash and ships
the fonts and their licence texts as the assets `orchel/fonts/`, which `catalog-base` draws with no host
code.

```kotlin
// app/build.gradle.kts
plugins {
    id("com.android.application")
    id("ai.orchel.host") version "<version>"
}
```

Android 8.0 (API 26) and up. The SDK builds with Gradle 9.8, the Android Gradle plugin 9.4.1 and
Kotlin 2.4.20, and runs Gradle on JDK 21. iOS apps use the Orchel iOS SDK
([OrchelHQ/orchel-ios](https://github.com/OrchelHQ/orchel-ios)), not `core`'s Maven artifacts.

## Building from source

```bash
./gradlew :shell:assembleRelease
./gradlew publishAllPublicationsToOrchelLocalRepository -Porchel.publicationDir=/path/to/repo
./gradlew -p host-plugin publishAllPublicationsToOrchelLocalRepository -Porchel.publicationDir=/path/to/repo
```

The second writes every module to a local Maven repository, unsigned, and the third the host plugin
(its own build, `host-plugin/`). The tests and test hosts are
not part of this repository.

## Licence

Apache License 2.0; see `LICENSE` and `NOTICE`. The bundled fonts are under the SIL Open Font
License 1.1, kept beside its files (no icons are bundled: they arrive in an app's release); code adapted
from Compose Unstyled keeps its MIT header (`catalog-base/THIRD_PARTY*.md`).
