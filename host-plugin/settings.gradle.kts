// The host plugin `ai.orchel.host` (release-hosts): its own build, so an app's host can take it from a
// checkout of the SDK with `pluginManagement { includeBuild("<sdk>/host-plugin") }`, and from Maven
// Central otherwise. It shares the SDK's pins (`../gradle/libs.versions.toml`) and version
// (`orchel.version` in `../gradle.properties`).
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
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "host-gradle-plugin"
