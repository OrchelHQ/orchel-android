package com.orchel.core.development

import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.transport.EgressLedger
import com.orchel.core.transport.OkHttpExchange
import com.orchel.core.transport.okHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl

/** **Development only.** [DevelopmentPeople] over OkHttp, for the runtime at [origin] on this computer, which it may reach and nothing else. */
@DevelopmentOnly
fun developmentPeople(origin: String, diagnostics: DiagnosticsSink = NoopDiagnostics): DevelopmentPeople =
    DevelopmentPeople(origin, OkHttpExchange(okHttpClient(setOf(origin.toHttpUrl()), EgressLedger(), diagnostics)))
