package com.orchel.core.update

/**
 * An environment's minimum app version (store-release): a person sets it in the Studio when an older
 * build can no longer work, and the signed channel carries it as a store version code per platform
 * ([com.orchel.core.channel.ChannelMinimum]). Absent, nothing is asked of the app. It names no app; the
 * store page is the installed package's own.
 */
object MinimumAppVersion {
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
