package com.orchel.core.diagnostics

/** Extra pipeline checkpoints are consumed only when the development shell installs a sink. */
enum class DevelopmentStage {
    VALIDATION_ACCEPTED, BINDINGS_ANSWERED, BINDINGS_SKIPPED, HYDRATION_ACCEPTED,
    RENDER_DRAWN, ACTION_INVOKED, ACTION_REJECTED, REFRESH_STARTED,
    BUNDLE_OFFER_ACTIVATED, BUNDLE_OFFER_REFUSED, BUNDLE_OFFER_UNAVAILABLE,
    BUNDLE_ALREADY_ACTIVE, BUNDLE_NO_OFFER,
}

interface DevelopmentCheckpoints : DiagnosticsSink {
    fun checkpoint(stage: DevelopmentStage, code: String? = null, loadId: String? = null, action: String? = null)
}
