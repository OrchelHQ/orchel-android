package com.orchel.core.report

import com.orchel.core.bundle.BundleFinding
import com.orchel.core.platform.PLATFORM_NAME
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** What a phone may tell its Registry went wrong: the contract's closed list. Any other finding stays in the app's own diagnostics. */
enum class ReportCode {
    BUNDLE_SIGNATURE,
    BUNDLE_INCOMPATIBLE,
    BUNDLE_RULES,
    BUNDLE_UNAVAILABLE,
    BUNDLE_LIMIT,
    BUNDLE_START,

    /** This build lacks components a screen needs. */
    SCREEN_UPDATE_REQUIRED,

    /** The phone's own validator refused a screen's definition. */
    SCREEN_REFUSED,

    /** The environment's channel is not signed by a trusted key, not well-formed, or another's. */
    CHANNEL_REFUSED,
    ;

    internal companion object {
        /** The code a release's [finding] is reported as. */
        fun of(finding: BundleFinding): ReportCode = when (finding) {
            BundleFinding.BUNDLE_SIGNATURE -> BUNDLE_SIGNATURE
            BundleFinding.BUNDLE_INCOMPATIBLE -> BUNDLE_INCOMPATIBLE
            BundleFinding.BUNDLE_RULES -> BUNDLE_RULES
            BundleFinding.BUNDLE_LIMIT -> BUNDLE_LIMIT
            BundleFinding.BUNDLE_START -> BUNDLE_START
        }
    }
}

/**
 * What the phone tells the Registry when it refused a release or could not draw a screen
 * (device-reports; `device-report.schema.json`): which release, which screen and what went wrong, and
 * nothing of a person, an install or a phone.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
class DeviceReport internal constructor(
    @EncodeDefault val format: Int = 1,
    val profile: String,
    /** The release the phone did not take, for a `BUNDLE_` code; else the one it runs. */
    val version: Int,
    @EncodeDefault val platform: String = PLATFORM_NAME,
    val code: ReportCode,
    /** The screen, by its id in the release's index; with the two `SCREEN_` codes only. */
    val screen: String? = null,
    /** What the build lacks of the screen, with [ReportCode.SCREEN_UPDATE_REQUIRED] only. */
    val components: List<String>? = null,
)
