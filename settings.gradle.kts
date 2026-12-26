pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "orchel-android-sdk"

include(":core")
include(":catalog-base")
include(":renderer-compose")
include(":shell")
// Google's sign-in sheet, for an app that offers it: optional (backend-sign-in).
include(":account-google")
// The device capabilities (device-capabilities, base-reach), one module per plugin so an app's build declares only
// the permissions of the plugins it adds.
include(":capabilities-biometrics", ":capabilities-bluetooth", ":capabilities-camera", ":capabilities-files", ":capabilities-handoff", ":capabilities-haptics", ":capabilities-location", ":capabilities-notifications", ":capabilities-photos", ":capabilities-review", ":capabilities-scanner", ":capabilities-share")
listOf("biometrics", "bluetooth", "camera", "files", "handoff", "haptics", "location", "notifications", "photos", "review", "scanner", "share").forEach { project(":capabilities-$it").projectDir = file("capabilities/$it") }
include(":catalog-testing")
// The SDK's pins as a published Gradle version catalog, `ai.orchel:versions` (sdk-publish), which an
// app's host reads as its `libs` catalog.
include(":versions")
// Not published, and not in the public mirror (`release/mirror-paths`), so included only where present:
// the catalog proof, and the preview host (blank-project-run), an application with the SDK's shell and
// nothing of any app, for projects that have no Android host of their own.
listOf("catalog-proof", "preview-host").filter { file(it).isDirectory }.forEach { include(":$it") }
