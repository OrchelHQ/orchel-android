package com.orchel.core.account

import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.transport.EgressLedger
import com.orchel.core.transport.OkHttpExchange
import com.orchel.core.transport.OriginGuard
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/**
 * The fixed-origin client of `<origin>/v1/auth/` (backend-sign-in): the core's one set of account
 * request rules ([HttpAccountClient], shared with iOS) over OkHttp. No redirect, a deadline, a body
 * read up to [RESPONSE_BYTES] and refused as a unit above it, and no other destination. A request is
 * never sent twice by itself: a code and a nonce are used once. [egress] holds destinations and paths,
 * which carry no value.
 */
class AccountClient private constructor(private val routes: HttpAccountClient) : AccountRoutes by routes {
    constructor(
        origin: AccountOrigin,
        diagnostics: DiagnosticsSink = NoopDiagnostics,
        deadlineMs: Long = DEADLINE_MS,
    ) : this(common(origin, diagnostics, deadlineMs))

    val egress: EgressLedger get() = routes.egress

    companion object {
        /** A session answer is a few short strings; over this it is refused as a unit. */
        const val RESPONSE_BYTES = HttpAccountClient.RESPONSE_BYTES

        /** Long enough for a sleeping database to wake and a message to be sent. */
        const val DEADLINE_MS = HttpAccountClient.DEADLINE_MS

        private fun common(origin: AccountOrigin, diagnostics: DiagnosticsSink, deadlineMs: Long): HttpAccountClient {
            val egress = EgressLedger()
            val client = OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                // Nothing is kept alive, so no call meets a connection the server has already closed.
                .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
                .addInterceptor(OriginGuard(origin.url, egress, diagnostics))
                .eventListener(egress)
                .build()
            return HttpAccountClient(origin, OkHttpExchange(client), diagnostics, deadlineMs, egress)
        }
    }
}
