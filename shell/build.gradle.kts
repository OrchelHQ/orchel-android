import com.vanniktech.maven.publish.AndroidMultiVariantLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's generic shell: hosts one flow driven by its flow artifact."

// Both build types publish (sdk-publish): `src/debug` carries the development inspection and trace the
// Studio's preview reads from a debuggable app, `src/release` neither, so a host's debug build takes the
// debug variant and its release build the release one, as with the checkout.
mavenPublishing {
    configure(AndroidMultiVariantLibrary(JavadocJar.Empty(), SourcesJar.Sources(), includedBuildTypeValues = setOf("debug", "release")))
}

android {
    namespace = "com.orchel.shell"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // JVM shell tests decode the golden envelopes and bundles that core's tests use.
        getByName("test").resources.directories.add("../core/src/commonTest/resources")
        // The canonical-layouts trust zone both the JVM and the instrumented pane tests drive.
        getByName("test").kotlin.directories.add("src/testShared/kotlin")
        getByName("test").kotlin.directories.add("../core/src/testShared/kotlin")
        getByName("androidTest").kotlin.directories.add("src/testShared/kotlin")
        getByName("androidTest").kotlin.directories.add("../core/src/testShared/kotlin")
        getByName("androidTest").assets.directories.add("../core/src/commonTest/resources")
    }

    testOptions {
        unitTests {
            // Robolectric draws the shell's own screen with the module's real resources (screen-availability: the unavailable state).
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.graphicsMode", "NATIVE") }
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    api(project(":core"))
    api(project(":renderer-compose"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.savedstate)
    // store-release: Play's immediate in-app update below the environment's minimum app version.
    implementation(libs.play.app.update)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // The shell's screen drawn on the JVM (Robolectric), as the renderer's JVM tests draw a surface.
    testImplementation(project(":catalog-testing"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.androidx.test.ext.junit)

    androidTestImplementation(project(":catalog-testing"))
    // DailyCheckInTest reads the transport's egress ledger, an OkHttp event listener.
    androidTestImplementation(libs.okhttp)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.manifest)
}
