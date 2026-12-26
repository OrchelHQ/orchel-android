package com.orchel.host

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property

/**
 * `orchelHost { }`: where the host finds its app's files. The defaults follow an app project's layout,
 * with the Android host in `android/` of the app's repository, so a host sets nothing.
 */
abstract class OrchelHostExtension {
    /** The app's repository: by default the parent of the host's Gradle root (`android/..`). */
    abstract val appDirectory: DirectoryProperty

    /** The app's profile: by default the `profile` field of the app's `project.json`. */
    abstract val profile: Property<String>

    /**
     * The release the app carries, in the baseline's layout (`index.json`, `index.sig`,
     * `parts/<sha256>`): by default `bundles/<profile>/baseline` in the app's repository.
     */
    abstract val baseline: DirectoryProperty

    /**
     * Whether a debug build carries [baseline] (assets `orchel/baseline/`): by default when it holds an
     * `index.json`. Set to true, a debug build without one fails; set to false, a debug build carries
     * none. A release build (a build type that is not debuggable) always carries it and fails without it.
     */
    abstract val shipsBaseline: Property<Boolean>

    /**
     * The project's release signing keys, as committed (the asset `signing/keys.json`): by default
     * `signing/keys.json` in the app's repository. A release build (a build type that is not debuggable)
     * fails without the file, or when it lists the development key; a debug build carries it when it exists.
     */
    abstract val signingPins: RegularFileProperty

    /**
     * The project's own fonts (project-fonts, `orchel.project-fonts/1`), with the files it lists beside
     * it: by default `fonts/fonts.json` in the app's repository. When the file exists every build checks
     * each font's hash and ships the fonts, their licence texts and the manifest as the assets
     * `orchel/fonts/` and `orchel/fonts.json`; without it nothing changes.
     */
    abstract val fonts: RegularFileProperty
}
