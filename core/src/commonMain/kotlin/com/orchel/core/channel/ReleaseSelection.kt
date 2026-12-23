package com.orchel.core.channel

import com.orchel.core.bundle.ReleaseFit
import com.orchel.core.platform.sha256
import com.orchel.core.protocol.BundleRequires
import com.orchel.core.protocol.ClientAdvertisement

/**
 * Which release this phone runs, decided on the phone (device-composes; FR-S-09, FR-F-01): the
 * rollout's version when it is running, the install is in it and the build fits it; else the newest
 * version of the lineage the build fits. The Python half is `orchel_contracts.rollout`, over the same
 * cases (`ReleaseChannelConformanceTest`). No model and no server is on this path.
 */
object ReleaseSelection {
    /** A percentage has two decimal places: a bucket is one of these many. */
    const val BUCKETS = 10_000

    /**
     * The install's bucket in rollout [rolloutId]: a hash of the rollout with the install's own [seed],
     * so an install stays in a rollout across restarts, sign-ins and a raised percentage, and falls
     * elsewhere in the next one. The seed never leaves the phone.
     */
    fun bucket(rolloutId: String, seed: String): Int {
        val digest = sha256("$rolloutId\u0000$seed".encodeToByteArray())
        val first = digest.copyOf(8).fold(0UL) { value, byte -> (value shl 8) or (byte.toULong() and 0xFFu) }
        return (first % BUCKETS.toULong()).toInt()
    }

    /** Whether the install is among the [percent] of rollout [rolloutId]. */
    fun member(rolloutId: String, seed: String, percent: Int): Boolean = bucket(rolloutId, seed) < percent * (BUCKETS / 100)

    /** Whether a build that [advertised] what it supports takes a release with these requirements ([ReleaseFit.fits]). */
    fun fits(requires: BundleRequires, packPlatforms: List<String>, advertised: ClientAdvertisement): Boolean =
        ReleaseFit.fits(ReleaseFit.Requirements.of(requires), packPlatforms, advertised)

    /** The version this install runs, or null when the build fits none the channel names. */
    fun select(channel: ReleaseChannel, advertised: ClientAdvertisement, seed: String): Int? {
        val rollout = channel.rollout
        if (rollout != null && !rollout.paused && member(rollout.id, seed, rollout.percent) && fits(rollout.requires, rollout.packPlatforms, advertised)) {
            return rollout.version
        }
        return channel.lineage.firstOrNull { fits(it.requires, it.packPlatforms, advertised) }?.version
    }
}
