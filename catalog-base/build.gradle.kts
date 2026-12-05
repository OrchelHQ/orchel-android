plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's base component catalog on Material 3, with its theme presets and font set."

android {
    namespace = "com.orchel.catalog"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        // PackParityTest reads the synced catalog (scripts/sync-contracts.sh) from core's test resources.
        getByName("test").resources.directories.add("../core/src/commonTest/resources")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    api(project(":core"))

    val composeBom = platform(libs.compose.bom)
    api(composeBom)
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)

    api(libs.a2ui.model)
    api(libs.a2ui.engine)
    api(libs.a2ui.compose.runtime)
    api(libs.a2ui.compose.ui)
    api(libs.a2ui.material3)

    // Media (catalog-base-components, decision 4): Coil for images and Media3 for video and audio,
    // both given the media OkHttp client (OrchelMediaHttp), whose interceptor enforces the media rule.
    implementation(libs.okhttp)
    api(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    api(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    api(libs.media3.ui.compose)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}
