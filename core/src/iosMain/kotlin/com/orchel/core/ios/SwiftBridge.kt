@file:OptIn(ExperimentalForeignApi::class)

package com.orchel.core.ios

import com.orchel.core.action.DeclaredActions
import com.orchel.core.bundle.BundleTrust
import com.orchel.core.bundle.BundleVerdict
import com.orchel.core.bundle.BundleVerifier
import com.orchel.core.bundle.ReleaseFit
import com.orchel.core.bundle.VerifiedBundle
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaSource
import com.orchel.core.pack.PackValidator
import com.orchel.core.pack.PackVerdict
import com.orchel.core.pack.RecipeResolver
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.pack.ResolvedRecipe
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.EnvelopeValidator
import com.orchel.core.profile.Finding
import com.orchel.core.protocol.A2ui
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.state.ScopeSet
import com.orchel.core.transport.SignedBundle
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import platform.Foundation.NSData
import platform.posix.memcpy

/**
 * What the iOS SDK's Swift facade (`OrchelCore` in orchel-ios-sdk, ios-package) needs from the core,
 * in terms the Objective-C header carries well: bytes and JSON text in, codes and JSON text out.
 * kotlinx.serialization's `JsonElement` has no constructors or parser in the header, so the facade
 * cannot build one; everything else it reads from the core's own types. iOS only: nothing here is
 * compiled for the JVM, so Android's behaviour is untouched.
 */
object SwiftBridge {
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

    /** An envelope's bytes, decoded as the JVM transport decodes them; null for a body that does not parse. */
    fun decodeEnvelope(body: NSData): CompositionEnvelope? = try {
        json.decodeFromString(CompositionEnvelope.serializer(), body.toByteArray().decodeToString())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * An envelope's raw bytes judged as a unit: over the byte budget is `BUDGET_BYTES` and nothing is
     * parsed, a body that does not decode is `ENVELOPE_SCHEMA`, and the rest is [admit].
     */
    fun admitBody(body: NSData, bundle: VerifiedBundle?): Admission {
        if (body.length.toLong() > BaseProfile.Budgets.SURFACE_RESPONSE_BYTES) return Admission.refused(Finding.BUDGET_BYTES)
        val envelope = decodeEnvelope(body) ?: return Admission.refused(Finding.ENVELOPE_SCHEMA)
        return admit(envelope, bundle)
    }

    /**
     * [envelope] through the profile validator under [bundle]'s scopes, actions and flow (none
     * without a bundle). Accepted, its messages come back as JSON text with every expression call's
     * arguments sealed ([Expressions.seal]) in `updateComponents`, as the Android renderer feeds its
     * engine, so the renderer's engine never resolves a call's arguments itself. Never for a data model.
     * A node carrying a fallback is first resolved for this build ([ReleaseFit.resolve], native-components),
     * so what is judged is what is drawn.
     */
    fun admit(envelope: CompositionEnvelope, bundle: VerifiedBundle?): Admission {
        val drawable: (String) -> Boolean = { name -> bundle?.drawable(name) ?: (name in BaseProfile.componentDigests) }
        val resolved = envelope.copy(messages = ReleaseFit.resolveMessages(envelope.messages, drawable))
        val verdict = EnvelopeValidator.validate(
            envelope = resolved,
            session = null,
            scopes = bundle?.scopes ?: ScopeSet.NONE,
            flow = bundle?.flow,
            actions = bundle?.actions ?: DeclaredActions.NONE,
        )
        if (!verdict.accepted) return Admission(verdict.findings.map { it.name }, envelope.surfaceId, null)
        val messages = JsonArray(resolved.messages.map { if ("updateComponents" in it) Expressions.seal(it) else it })
        return Admission(emptyList(), envelope.surfaceId, json.encodeToString(JsonElement.serializer(), messages))
    }

    /**
     * The bundle [profile]@[version] as served ([bytes], with its DER [signature] and the [keyId]
     * that signed it), verified as the device verifies one under the development key alone: a render
     * job's bundle, which the preview service signs with it. Never an app's trust (see [ShellBridge]).
     */
    fun verifyBundle(profile: String, version: Int, bytes: NSData, signature: NSData, keyId: String): BundleCheck {
        val signed = SignedBundle(BundleRef(profile, version), bytes.toByteArray(), signature.toByteArray(), keyId)
        return when (val verdict = BundleVerifier.verify(signed, BaseProfile.advertisement(), BundleTrust.development())) {
            is BundleVerdict.Accepted -> BundleCheck(verdict.bundle, null)
            is BundleVerdict.Refused -> BundleCheck(null, verdict.finding.name, verdict.detail?.rule?.name, verdict.detail?.path)
        }
    }

    /** The catalog's expression functions, by name, with the type each answers (`string`, `boolean`, `number`, `any`, …). */
    val functions: Map<String, String>
        get() = Expressions.names.associateWith { checkNotNull(Expressions.returnType(it)) }

    /**
     * The local actions (`set`, `toggle`, `append`, `remove`; FR-T-05) by name, with the argument names
     * each takes: an action's `functionCall`, registered with the renderer's engine so a definition
     * naming one is accepted, never evaluated there (the action goes to Orchel's sink).
     */
    val localActions: Map<String, List<String>>
        get() = LocalActions.names.sorted().associateWith { checkNotNull(LocalActions.arguments(it)).sorted() }

    /** The one argument a sealed call hands the engine. */
    val sealedArgument: String get() = Expressions.SEALED_ARGS

    /**
     * Whether the action [event] may answer [result] (`{"status": …, "values": {…}}`), as a run of it is
     * judged ([DeviceEvents.mayAnswer]): what the contract test of one of the app's own actions asks (native-reach).
     */
    fun mayAnswer(event: String, result: String): Boolean = DeviceEvents.mayAnswer(event, SwiftPlugins.result(result))

    /** Why the call [function] with its arguments as written ([sealedArguments], JSON text) is refused by the static check, or null when a screen may make it. */
    fun check(function: String, sealedArguments: String): String? {
        val args = try {
            json.parseToJsonElement(sealedArguments)
        } catch (_: SerializationException) {
            return Expressions.FUNCTION_ARGS
        }
        return Expressions.check(JsonObject(mapOf(A2ui.CALL to JsonPrimitive(function), "args" to args)))
    }

    /**
     * The value of the call [function] with its arguments as written ([sealedArguments], the sealed
     * text), over [data] (the surface's data model) and [item] (the list item it is drawn in, or
     * null), all JSON text. Total, like the evaluator: anything malformed answers `null`.
     */
    fun evaluate(function: String, sealedArguments: String, data: String, item: String?): String {
        val answer = try {
            val args = json.parseToJsonElement(sealedArguments) as? JsonObject ?: return NULL
            val call = JsonObject(mapOf(A2ui.CALL to JsonPrimitive(function), "args" to args))
            if (function !in Expressions.names || Expressions.check(call) != null) return NULL
            Expressions.evaluate(call, json.parseToJsonElement(data), item?.let(json::parseToJsonElement))
        } catch (_: SerializationException) {
            JsonNull
        } catch (_: IllegalArgumentException) {
            JsonNull
        }
        return json.encodeToString(JsonElement.serializer(), answer)
    }

    /**
     * A resolved pack's JSON text parsed and validated as the device validates one (ios-catalog):
     * [compiled] for a pack compiled into the SDK ([PackValidator.parseCompiled], an app's own
     * components' default recipes added), otherwise as a bundle's pack is judged ([PackValidator.parse]).
     */
    fun parsePack(json: String, compiled: Boolean): PackCheck =
        when (val verdict = if (compiled) PackValidator.parseCompiled(json) else PackValidator.parse(json)) {
            is PackVerdict.Accepted -> PackCheck(verdict.pack, null, null)
            is PackVerdict.Refused -> PackCheck(null, verdict.refusal.finding.name, verdict.refusal.detail)
        }

    /**
     * [component]'s recipe in [pack] with its [variant] (null for none) and active [states] applied, by
     * the core's one resolver ([RecipeResolver]), as Android's drawers read it. Its parts are read
     * with [ResolvedRecipe.part]: each property naming a token, or `none`.
     */
    fun resolveRecipe(pack: ResolvedPack, component: String, variant: String?, states: Set<String>): ResolvedRecipe =
        RecipeResolver(pack).resolve(component, variant, states)

    /** [recipe]'s part [name] read over its [details] in turn (`container` ⊕ `containerSmall` ⊕ …), later wins. */
    fun part(recipe: ResolvedRecipe, name: String, details: List<String>): Map<String, String> =
        if (details.isEmpty()) recipe.part(name) else recipe.part(name, details)

    /** The style pack [bundle] carries for this device, validated; null when it carries none. */
    fun bundlePack(bundle: VerifiedBundle): ResolvedPack? = bundle.pack

    /**
     * The bundle's template [name] wrapped as the server sends it ([BundleVerifier.envelopeFor]), as
     * the envelope's JSON text; null when the bundle has no such template. What a gallery or a
     * locally served template presents through the gate.
     */
    fun templateEnvelope(bundle: VerifiedBundle, name: String): String? {
        val template = bundle.template(name) ?: return null
        return json.encodeToString(CompositionEnvelope.serializer(), BundleVerifier.envelopeFor(template))
    }

    /**
     * Why the media URL [url] may not load on this device (an approved `MediaProblem` code), or null
     * when it may: an `orchel-asset://` name, or an https URL on an exact origin of the manifest's
     * media origins ([MediaPolicy], the validator's and the loader's one rule). The iOS loader checks
     * every request and every redirect with it.
     */
    fun mediaProblem(url: String): String? = MediaPolicy().problem(url)?.name

    /**
     * Why the link [url] may not be opened (an approved `MediaProblem` code), or null when it may: an
     * https URL on an exact origin of the manifest's link origins ([MediaSource.LINK]), opened by a
     * person in the system browser and never fetched. Android's `rememberLinkModel` applies the same rule.
     */
    fun linkProblem(url: String): String? = MediaPolicy().problem(url, setOf(MediaSource.LINK))?.name

    /**
     * What the local action [call] (its `functionCall` as JSON text, `{"@call": name, "args": {…}}`)
     * leaves at its path ([LocalActions.apply]), given the value there now ([current], JSON text,
     * `null` when absent) and the surface's data model ([model], JSON text); null when the call is
     * refused by [LocalActions.check] or cannot apply (a toggle of a non-boolean). The path is the
     * call's own (`args.path`). Nothing is requested; the host writes the answer.
     */
    fun applyLocalAction(call: String, current: String, model: String): String? {
        val parsed = parse(call) as? JsonObject ?: return null
        if (LocalActions.check(parsed) != null) return null
        val value = LocalActions.apply(parsed, parse(current), parse(model) ?: JsonNull) ?: return null
        return json.encodeToString(JsonElement.serializer(), value)
    }

    private fun parse(text: String): JsonElement? = try {
        json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        null
    }

    private const val NULL = "null"

    private fun NSData.toByteArray(): ByteArray {
        val size = length.toInt()
        val out = ByteArray(size)
        if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
        return out
    }
}

/** A definition's verdict: accepted with [messages] (JSON text) to render, or refused with [findings] (approved codes). */
class Admission(val findings: List<String>, val surfaceId: String?, val messages: String?) {
    val accepted: Boolean get() = findings.isEmpty()

    internal companion object {
        fun refused(finding: Finding) = Admission(listOf(finding.name), null, null)
    }
}

/** A bundle that verified ([bundle]), or the approved code it was refused with ([finding]). */
/**
 * A bundle the core accepted ([bundle]), or the approved [finding] it was refused with and, for a
 * signature or rules refusal, the [rule] that broke and the JSON pointer [path] to where
 * (catalog-reach; `bundle-refusal.schema.json`), which the render worker's answer carries.
 */
class BundleCheck(val bundle: VerifiedBundle?, val finding: String?, val rule: String? = null, val path: String? = null)

/** A pack the core accepted ([pack]), or the approved [finding] it was refused with and its [detail] (a token or part name, never a person's value). */
class PackCheck(val pack: ResolvedPack?, val finding: String?, val detail: String?)
