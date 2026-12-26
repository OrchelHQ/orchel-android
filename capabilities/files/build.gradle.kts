// app-files: a file from the system's document picker (`device.file`), kept in the app's files, and a file
// the backend sent shown by another app (`device.open`). Its manifest declares no permission.
plugins {
    alias(libs.plugins.android.library)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's files device capability, a DevicePlugin an app adds to its host."

android {
    namespace = "com.orchel.capabilities.files"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    api(project(":shell"))
    implementation(libs.androidx.activity)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // The provider and the copy are Android's own, run on the JVM.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
}
