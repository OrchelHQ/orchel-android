// What instrumented tests share, the renderer's suites and a host's generated contract tests alike
// (catalog-editor), and the JVM harness the screenshot and layout tests run on (jvm-screenshots).
// A host depends on it from androidTest (or test) only.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "Test helpers for Orchel catalogs: measuring, semantics checks and the JVM screenshot harness. For tests only."

android {
    namespace = "com.orchel.catalog.testing"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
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
    api(project(":renderer-compose"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui.test.junit4)
    api(libs.compose.ui.test.junit4.accessibility)
    api(libs.androidx.test.runner)
    api(libs.androidx.test.ext.junit)

    // JvmHarness (jvm-screenshots) names Robolectric and Roborazzi; a JVM test brings them, an
    // instrumented one never loads the harness, so neither reaches a device's test APK.
    compileOnly(libs.robolectric)
    compileOnly(libs.roborazzi)
    compileOnly(libs.roborazzi.compose)
}
