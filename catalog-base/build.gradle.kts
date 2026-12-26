plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // Published as ai.orchel:<module> (sdk-publish; the root build file configures it).
    alias(libs.plugins.maven.publish)
}

description = "The Orchel SDK's base component catalog on Material 3, with its theme presets and font set."

/*
 * one-layout-engine: the canvas's layout engine (open-pencil's Taffy fork, Rust) built from source by
 * layout-engine/build.sh: liborchel_layout.so for each ABI into this library, and the one for this
 * machine, which every JVM test of the build loads (the root build file passes its path). Needs rustup
 * and the NDK of layout-engine/PIN (ANDROID_NDK_HOME, else the SDK's ndk/<version>). With
 * -Porchel.layoutEngineBuilt the script is not run and layout-engine/build/out is taken as it is.
 */
val layoutEngineDir: Directory = rootProject.layout.projectDirectory.dir("layout-engine")
val layoutEngineOut: Directory = layoutEngineDir.dir("build/out")
val layoutEngineBuilt: Boolean = providers.gradleProperty("orchel.layoutEngineBuilt").isPresent
val buildLayoutEngine = tasks.register<Exec>("buildLayoutEngine") {
    description = "Builds the canvas's layout engine (layout-engine/build.sh android)."
    inputs.files(fileTree(layoutEngineDir) { exclude("build/**", "target/**") }).withPropertyName("sources")
    inputs.property("abis", providers.environmentVariable("ORCHEL_LAYOUT_ABIS").orElse("all"))
    outputs.dir(layoutEngineOut.dir("jniLibs"))
    outputs.dir(layoutEngineOut.dir("host"))
    enabled = !layoutEngineBuilt
    workingDir(layoutEngineDir)
    commandLine("./build.sh", "android")
}
tasks.configureEach { if (name.startsWith("merge") && name.endsWith("JniLibFolders")) dependsOn(buildLayoutEngine) }

android {
    namespace = "com.orchel.catalog"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
        // one-layout-engine: LayoutEngine's native method and the measure callback the JNI glue calls by name.
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        // one-layout-engine: the canvas's layout engine per ABI (layout-engine/build.sh, the task below).
        getByName("main").jniLibs.directories.add(layoutEngineOut.dir("jniLibs").asFile.path)
        // PackParityTest reads the synced catalog (scripts/sync-contracts.sh) from core's test resources.
        getByName("test").resources.directories.add("../core/src/commonTest/resources")
        // The core's test releases in parts (bundle-parts-device) and their Registry fake.
        getByName("test").kotlin.directories.add("../core/src/testShared/kotlin")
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
    // native-reach: an own action's host hands its handler the activity on screen.
    api(libs.androidx.activity)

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
