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

    /** The folder of the profile's signed bundles: by default `bundles/<profile>` in the app's repository. */
    abstract val bundles: DirectoryProperty

    /**
     * Whether the app ships the newest signed bundle as its seed (assets `orchel/seed.bundle` and
     * `orchel/seed.sig`): by default when [bundles] holds one. Set to true, a build without one fails; set
     * to false, the app has no seed.
     */
    abstract val seedBundle: Property<Boolean>

    /** The project's release signing keys, as committed (assets `signing/keys.json` when the file exists): by default `signing/keys.json` in the app's repository. */
    abstract val signingPins: RegularFileProperty

    /**
     * The project's own fonts (project-fonts, `orchel.project-fonts/1`), with the files it lists beside
     * it: by default `fonts/fonts.json` in the app's repository. When the file exists every build checks
     * each font's hash and ships the fonts, their licence texts and the manifest as the assets
     * `orchel/fonts/` and `orchel/fonts.json`; without it nothing changes.
     */
    abstract val fonts: RegularFileProperty
}
