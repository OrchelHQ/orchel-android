package com.orchel.catalog

import android.content.Context
import java.io.File

/**
 * Marks what only the SDK's preview host and render worker may call (preview-fonts). An app's fonts
 * come with its store build, from the project's `fonts/` through the host plugin, and production never
 * loads a font at run time (project-fonts, decision 1); a device draws its overlays in windows of their
 * own (`OverlaysInSurface`).
 */
@RequiresOptIn(
    message = "Only the SDK's preview host and render worker call this: an app's own fonts come with its store build (project-fonts), and a device's overlays keep their own windows.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class OrchelPreviewOnly

/**
 * The project's fonts as the Studio's emulator preview sends them (preview-fonts): the preview service
 * writes the project's `fonts/fonts.json` and the files it names into the preview host's own files,
 * as `<folder>/fonts.json` and `<folder>/fonts/<file>`, before it starts the host.
 */
object OrchelPreviewFonts {
    /**
     * Makes the project's fonts also come from [folder], after the binary's own assets. Call it before
     * anything draws.
     *
     * @return false, and nothing changes, unless the binary is debuggable (a store build never is) and
     * [folder] is inside [context]'s own files folder.
     */
    @OrchelPreviewOnly
    fun readFrom(context: Context, folder: File): Boolean = ProjectFonts.readFrom(context, folder)
}
