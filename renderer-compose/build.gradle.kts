plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // JVM screenshots (jvm-screenshots): `recordRoborazziDebug` writes the galleries, `compareRoborazziDebug` diffs them.
    alias(libs.plugins.roborazzi)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's Jetpack Compose renderer for A2UI surfaces."

android {
    namespace = "com.orchel.renderer"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The golden envelopes core's unit tests use (scripts/sync-contracts.sh), as instrumented-test assets.
    sourceSets {
        getByName("androidTest").assets.directories.add("../core/src/commonTest/resources/contracts")
        // The sample app's generated media, so the gallery helper can resolve orchel-asset:// names.
        getByName("androidTest").res.directories.add("src/androidTest/res-samples")
        // The harness and the gallery fixture both the instrumented and the JVM tests drive (jvm-screenshots).
        getByName("androidTest").kotlin.directories.add("src/testShared/kotlin")
        // The core's test releases in parts (bundle-parts-device), for the hot-bundle font test.
        getByName("androidTest").kotlin.directories.add("../core/src/testShared/kotlin")
        getByName("test").kotlin.directories.add("src/testShared/kotlin")
        // The core's test releases (bundle-parts-registry): the worker's fixture is the published release, read through its parts.
        getByName("test").kotlin.directories.add("../core/src/testShared/kotlin")
        // On the JVM the goldens are read from the classpath, and the sample media from the test's resources.
        getByName("test").resources.directories.add("../core/src/commonTest/resources/contracts")
        // The device tests' own screens (`presets/`), which PresetsJvmTest holds to the validator.
        getByName("test").resources.directories.add("src/androidTest/assets")
        getByName("test").res.directories.add("src/androidTest/res-samples")
        // census-batch-3's styled-depth: its drawn effect pictures as the app's compiled assets (scripts/sync-contracts.sh).
        getByName("test").res.directories.add("src/test/res-design")
        getByName("androidTest").res.directories.add("src/test/res-design")
        // A store build's project fonts (project-fonts) as the host plugin writes them, `orchel/fonts.json`
        // and `orchel/fonts/`, for both runners' `ProjectFontsScenarios`.
        getByName("test").assets.directories.add("src/testShared/assets")
        getByName("androidTest").assets.directories.add("src/testShared/assets")
    }

    testOptions {
        unitTests {
            // Robolectric draws with the module's real resources and fonts (jvm-screenshots).
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                // Robolectric's sandbox is per JVM: four forks record a pack's galleries in parallel.
                it.maxParallelForks = 4
                // Native graphics for every JVM test: the canvas, fonts and pixels are Android's own.
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // GalleryScreenshots' filters while iterating (-PreviewPack=orchel and so on).
                for (key in listOf("reviewPack", "reviewGallery", "reviewVariant", "reviewWidth")) {
                    providers.gradleProperty(key).orNull?.let { value -> it.systemProperty("orchel.$key", value) }
                }
            }
        }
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
    api(project(":core"))
    api(project(":catalog-base"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)

    // JVM screenshots and layout tests on Robolectric (jvm-screenshots).
    testImplementation(project(":catalog-testing"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.androidx.test.ext.junit)

    // The render worker's app catalog (native-components, change 8): a compiled `:catalog` module's
    // classes jar, and any jar it needs, on the worker's classpath when -PorchelAppCatalogJars names
    // them (path-separated); its AppCatalog class is installed before the first render.
    // scripts/render-worker.sh passes them; without the property the worker draws the base alone.
    // scripts/a11y-audits.sh --project passes them too, for the audit's screens on a device (project-audits).
    providers.gradleProperty("orchelAppCatalogJars").orNull?.takeIf { it.isNotBlank() }?.let { jars ->
        testRuntimeOnly(files(jars.split(File.pathSeparator)))
        androidTestRuntimeOnly(files(jars.split(File.pathSeparator)))
    }

    // The checks the renderer's suites and a host's generated contract tests share.
    androidTestImplementation(project(":catalog-testing"))
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.manifest)
    // Accessibility Test Framework checks (contrast, touch targets, labels) on Compose nodes.
    androidTestImplementation(libs.compose.ui.test.junit4.accessibility)
}

// render-hosting: `renderWorkerDist`, the render worker as a folder that runs without Gradle. Not in the
// public mirror, so applied only where present.
file("render-worker.gradle.kts").takeIf { it.isFile }?.let { apply(from = it) }
