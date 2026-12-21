package com.orchel.core.flow

import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.SessionContract
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The server's answer about which routes are off, as the device keeps it beside its releases
 * (`availability.json`; screen-availability): the [environment] it was heard in, the active [version]
 * when it was heard, and the routes that are [off], sorted. A [version] left out is an answer heard for
 * no version: a load refused `ROUTE_OFF` on a device that held no answer names its route here, and
 * every other route keeps its form's default.
 */
@Serializable
data class KeptAvailability(
    val format: Int = Availability.FORMAT,
    val environment: String? = null,
    val version: Int? = null,
    val off: List<String> = emptyList(),
)

/**
 * Whether a screen is on (screen-availability; FR-F-03, FR-T-04). A route of the signed flow may carry
 * the form of its screen's rule: `onWhen`, a screen not yet released, or `offWhen`, a live screen that
 * can be stopped. The rule's condition stays with the server, which answers at session open with the
 * routes that are off; the device keeps that answer and never turns a route on by itself. No model is
 * on this path.
 */
object Availability {
    const val FORMAT = 1

    /** A screen not yet released: off until an answer for the active version leaves it out. */
    const val ON_WHEN = "onWhen"

    /** A live screen the server may turn off: on until an answer names it. */
    const val OFF_WHEN = "offWhen"

    /** The values a route's `availability` may hold. */
    val FORMS: Set<String> = setOf(ON_WHEN, OFF_WHEN)

    /**
     * The form under which [route] is off, or null when it is on. Only a route whose entry in the
     * signed [flow] carries a form can be off. An answer that names it turns it off; an answer heard
     * for the [active] version that leaves it out turns it on; an answer for another version, or no
     * answer, leaves the form's default: `onWhen` off, `offWhen` on.
     */
    fun offForm(flow: FlowDocument?, route: String, kept: KeptAvailability?, active: Int?): String? {
        val form = flow?.routes?.get(route)?.availability?.takeIf { it in FORMS } ?: return null
        if (kept != null && route in kept.off) return form
        if (kept != null && kept.version != null && kept.version == active) return null
        return form.takeIf { it == ON_WHEN }
    }

    /** Every route of [flow] that is off now, with its form. */
    fun offRoutes(flow: FlowDocument?, kept: KeptAvailability?, active: Int?): Map<String, String> =
        flow?.routes?.keys.orEmpty().mapNotNull { route -> offForm(flow, route, kept, active)?.let { route to it } }.toMap()

    /**
     * What is kept after a session opened under [contract] while [version] was the release the server
     * composed from: its `off` when it carries one; otherwise what was [kept], unless that was heard in
     * another environment, which is discarded.
     */
    fun heard(kept: KeptAvailability?, contract: SessionContract, version: Int?): KeptAvailability? {
        val off = contract.off ?: return kept?.takeIf { it.environment == contract.environment }
        return KeptAvailability(environment = contract.environment, version = version, off = off.distinct().sorted())
    }

    /**
     * What is kept after a load of [route] was refused `ROUTE_OFF` in [environment]: the answer with
     * that route added. With no answer held, one that names only this route and no version, so nothing
     * else is turned on by it.
     */
    fun refused(kept: KeptAvailability?, route: String, environment: String?): KeptAvailability {
        val held = kept ?: KeptAvailability(environment = environment)
        return held.copy(off = (held.off + route).distinct().sorted())
    }

    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false; encodeDefaults = true }

    fun encode(kept: KeptAvailability): String = json.encodeToString(KeptAvailability.serializer(), kept)

    /** The kept answer in [text], or null when it is not one this build reads. */
    fun decode(text: String): KeptAvailability? = try {
        json.decodeFromString(KeptAvailability.serializer(), text).takeIf { it.format == FORMAT }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
