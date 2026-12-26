package com.orchel.core.channel

import com.orchel.core.bundle.KeyRevocation
import com.orchel.core.protocol.BundleRequires
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * What one environment of a profile serves (`release-channel.schema.json`; device-composes): its
 * rollout, its releases newest first, its flags and the oldest store build it still serves. The phone
 * decides everything else from it by itself. It is public, signed as a release index is, and says
 * nothing about a person.
 */
@Serializable
data class ReleaseChannel(
    val format: String,
    val profile: String,
    val environment: String,
    /** Higher on every change; a phone that holds a channel ignores one with a lower sequence. */
    val sequence: Long,
    val rollout: ChannelRollout?,
    /** The versions the environment activated, newest first. */
    val lineage: List<ChannelRelease>,
    /** Versions never activated again. */
    val abandoned: List<Int>,
    /** A flag not here is off. */
    val flags: Map<String, Boolean>,
    val minimumAppVersion: ChannelMinimum? = null,
    /** The project's keys not to be trusted any more, each by a later key's signature (release-trust). */
    val revocations: List<KeyRevocation>,
) {
    companion object {
        const val FORMAT = "orchel.channel/2"

        /** The environments a channel may be of (`release-channel.schema.json`). */
        val ENVIRONMENTS: Set<String> = setOf("development", "staging", "production")

        private const val MOST_SEQUENCE = 9_007_199_254_740_991L
        private const val MOST_VERSION_CODE = 2_100_000_000L
        private val json = Json { ignoreUnknownKeys = false }

        /** The channel in [bytes], whose signature already held, or null when it is not a well-formed one. */
        fun parse(bytes: ByteArray): ReleaseChannel? = try {
            json.decodeFromString(serializer(), bytes.decodeToString()).takeIf { it.wellFormed }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private val wellFormed: Boolean
        get() = format == FORMAT && sequence in 1..MOST_SEQUENCE &&
            (rollout == null || (rollout.id.length in 1..64 && rollout.percent in 1..99 && rollout.version > 0)) &&
            lineage.all { it.version > 0 } && abandoned.all { it > 0 } &&
            (minimumAppVersion == null || minimumAppVersion.codes.let { codes -> codes.isNotEmpty() && codes.all { it in 1..MOST_VERSION_CODE } })
}

/** A version offered to [percent] of installs, held to the build by its own requirements. */
@Serializable
data class ChannelRollout(
    val id: String,
    val version: Int,
    val baseline: Int?,
    val percent: Int,
    val paused: Boolean,
    val at: String,
    val requires: BundleRequires,
    val packPlatforms: List<String>,
)

/** One version of the lineage, with what a build must have advertised to take it. */
@Serializable
data class ChannelRelease(val version: Int, val requires: BundleRequires, val packPlatforms: List<String>)

/** The oldest store build the environment serves, a version code per platform (store-release). */
@Serializable
data class ChannelMinimum(val android: Long? = null, val ios: Long? = null) {
    internal val codes: List<Long> get() = listOfNotNull(android, ios)

    fun of(platform: String): Long? = when (platform) {
        "android" -> android
        "ios" -> ios
        else -> null
    }
}
