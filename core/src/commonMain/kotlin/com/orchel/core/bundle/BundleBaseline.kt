package com.orchel.core.bundle

import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.isDirectoryNow
import com.orchel.core.platform.readFileBytes
import com.orchel.core.profile.BaseProfile

/**
 * The release the installed app carries (bundle-parts-device, twenty-eighth decision D2): the folder
 * `orchel/baseline/` of the Android assets or the iOS app bundle, holding `index.json`, `index.sig`
 * (the signature as base64 text) and `parts/<sha256>` for the parts this platform needs and any child
 * index. Read in place, never copied: nobody can remove it while the app is installed, and its parts
 * count as held. It is verified like any release, at every start, under the keys the app trusts.
 */
fun interface BundleBaseline {
    /**
     * The bytes of [name] (`index.json`, `index.sig` or `parts/<sha256>`) under the baseline folder,
     * read to at most [most] bytes plus one, or null when the app carries no such file.
     */
    fun read(name: String, most: Int): ByteArray?

    companion object {
        const val INDEX = "index.json"
        const val SIGNATURE = "index.sig"
        const val PARTS = "parts"

        /** The baseline in [folder] (the folder that holds `index.json`): the iOS app bundle's, and tests'. */
        fun folder(folder: PlatformFile): BundleBaseline = BundleBaseline { name, most ->
            val file = name.split('/').fold(folder) { at, segment -> at.child(segment) }
            if (!file.fileExists() || file.isDirectoryNow()) null else file.readFileBytes().let { if (it.size > most + 1) it.copyOf(most + 1) else it }
        }

        /** A part file's name under the baseline folder. */
        fun part(sha256: String): String = "$PARTS/$sha256"

        /** The most a baseline's signature file may be: base64 of one DER signature, with room to spare. */
        internal const val SIGNATURE_BYTES = 1_024
        internal val INDEX_BYTES = BaseProfile.Budgets.BUNDLE_BYTES
    }
}
