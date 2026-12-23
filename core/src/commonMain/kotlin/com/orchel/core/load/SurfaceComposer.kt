package com.orchel.core.load

import com.orchel.core.account.Person
import com.orchel.core.bundle.BundleManager
import com.orchel.core.bundle.BundleVerifier
import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.fillSecureRandom
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.NavigationHandle

/** The screen to compose: [surface], for [person], opened by [handle] when its route takes one. */
class CompositionRequest(val person: Person, val surface: String, val handle: NavigationHandle? = null)

sealed interface Composition {
    /** A definition, judged by nobody yet: the loader validates it before it is drawn or asks for data. */
    class Composed(val envelope: CompositionEnvelope) : Composition

    /** There is no definition for the surface; [code] is value-free. */
    data class Unavailable(val code: String) : Composition
}

/**
 * Where a screen's definition comes from (device-composes). The app's own releases are composed on the
 * phone by [ReleaseComposer]; a source that answers over a network composes through the same call, and
 * everything after it (the validator, the data call, the hydrator) is the same for both.
 */
fun interface SurfaceComposer {
    suspend fun compose(request: CompositionRequest): Composition
}

/**
 * Composes from the release the phone holds: the template the release's rules choose for the surface
 * now, wrapped as a definition of the person's sign-in with the next number of it. It makes no call.
 */
class ReleaseComposer(private val bundles: BundleManager) : SurfaceComposer {
    override suspend fun compose(request: CompositionRequest): Composition {
        val template = bundles.templateOf(request.surface) ?: return Composition.Unavailable(TEMPLATE_UNAVAILABLE)
        return Composition.Composed(BundleVerifier.envelopeOf(template, localLoadId(), request.person.ref, request.person.nextSequence()))
    }

    /** Names a definition no server has loaded; the backend's own id takes its place when it answers. */
    private fun localLoadId(): String =
        "ld_" + Base64Standard.encode(ByteArray(15).also(::fillSecureRandom)).replace('+', '-').replace('/', '_')

    companion object {
        /** The release holds no template for the surface that this build can draw. */
        const val TEMPLATE_UNAVAILABLE = "TEMPLATE_UNAVAILABLE"
    }
}
