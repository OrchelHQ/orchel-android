// base-reach: The store's rating prompt (`device.review`), through Play's in-app review, which only this module brings.
// Its manifest declares this plugin's permissions and nothing else, so an app without it has none of them.
plugins {
    alias(libs.plugins.android.library)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's review device capability, a DevicePlugin an app adds to its host."

android {
    namespace = "com.orchel.capabilities.review"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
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
    api(project(":shell"))
    implementation(libs.play.review)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
