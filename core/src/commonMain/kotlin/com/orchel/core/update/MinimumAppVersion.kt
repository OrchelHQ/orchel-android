package com.orchel.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * An environment's minimum app version (store-release): a person sets it in the Studio when an older
 * build can no longer work, and the Registry serves it in the environment's serving document
 * (`GET /v1/environments/{environment}/bundles/{profile}/serving`, `minimumAppVersion.<platform>`, a
 * store version code). It is additive: an older document has no such field, and nothing is asked of
 * the app. It names no app; the store page is the installed package's own.
 */
object MinimumAppVersion {
    /** The serving document is read leniently: only this one optional field matters here. */
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The minimum version code for [platform] in a serving document's [bytes], or null when there is
     * none, the document is older than the field, or anything about it is malformed. A malformed
     * minimum never locks anyone out.
     */
    fun parse(bytes: ByteArray, platform: String): Long? {
        val root = try {
            json.parseToJsonElement(bytes.decodeToString()) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        val minimum = root["minimumAppVersion"] as? JsonObject ?: return null
        val value = (minimum[platform] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
        return value.takeIf { it > 0 }
    }

    /**
     * What the app does on open, given the [installed] version code, the environment's [minimum] and
     * whether the store [offersUpdate] it can start in the app at once (Play's immediate in-app
     * update). At or above the minimum, or with none, nothing happens.
     */
    fun decide(installed: Long, minimum: Long?, offersUpdate: Boolean): UpdateDecision = when {
        minimum == null || installed >= minimum -> UpdateDecision.None
        offersUpdate -> UpdateDecision.UpdateNow
        else -> UpdateDecision.Blocked
    }
}

/** What [MinimumAppVersion.decide] answers. */
enum class UpdateDecision {
    /** The installed version may be used. */
    None,

    /** Below the minimum, and the store can update it in the app now: start its immediate flow. */
    UpdateNow,

    /** Below the minimum, and no update can be started here: block the app with a link to its store page. */
    Blocked,
}

/** Where the shell reads the minimum app version from: the Registry the app's bundles come from. */
interface MinimumVersionSource {
    /** [platform]'s minimum version code in [environment] for [profile], or null when there is none or it couldn't be read. */
    suspend fun minimumAppVersion(profile: String, environment: String, platform: String): Long?
}
