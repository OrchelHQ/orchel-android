// device-capabilities: Local notifications scheduled and cancelled by id (`device.notify`, `device.notify-cancel`).
// Its manifest declares this plugin's permissions and nothing else, so an app without it has none of them.
plugins {
    alias(libs.plugins.android.library)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's notifications device capability, a DevicePlugin an app adds to its host."

android {
    namespace = "com.orchel.capabilities.notifications"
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
    implementation(libs.androidx.activity)
    implementation(libs.androidx.core.ktx)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
