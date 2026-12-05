// The SDK's pins (`gradle/libs.versions.toml`) as a published Gradle version catalog (sdk-publish),
// `ai.orchel:versions:<orchel.version>`. An app's host reads it as its `libs` catalog:
//
//     dependencyResolutionManagement {
//         versionCatalogs { create("libs") { from("ai.orchel:versions:<version>") } }
//     }
plugins {
    `version-catalog`
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK for Android's version catalog: the pins an app's host builds the SDK with."

catalog {
    versionCatalog {
        from(files("../gradle/libs.versions.toml"))
    }
}
