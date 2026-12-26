package com.orchel.core.account

import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.state.DataClass
import com.orchel.core.state.ScopeState
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonNull

/** A built-in account event, read. A value the person typed is named by its path in the surface's scope, never carried. */
sealed interface AccountRequest {
    data class RequestCode(val emailPath: String) : AccountRequest
    data class SignInWithCode(val emailPath: String, val codePath: String) : AccountRequest
    data object SignInWithGoogle : AccountRequest
    data object SignInWithApple : AccountRequest
    data object SignInAsGuest : AccountRequest
    data object SignOut : AccountRequest
    data object SignOutEverywhere : AccountRequest

    /** Asked for; the native sheet decides. */
    data object Delete : AccountRequest
}

/**
 * The five built-in account events (backend-sign-in), handled on the device as a navigate is. An
 * event's context is literals only: the method, and for what the person typed the absolute path their
 * field writes, so no typed value is ever in an event. The base profile lists them (`com.orchel/base@8`) and the
 * validators check this shape.
 */
object AccountEvents {
    const val REQUEST_CODE = "account.request-code"
    const val SIGN_IN = "account.sign-in"
    const val SIGN_OUT = "account.sign-out"
    const val SIGN_OUT_EVERYWHERE = "account.sign-out-everywhere"
    const val DELETE = "account.delete"

    val names: Set<String> = setOf(REQUEST_CODE, SIGN_IN, SIGN_OUT, SIGN_OUT_EVERYWHERE, DELETE)

    /** What [name] with [context] asks for, or null for another event or any other shape. */
    fun read(name: String, context: Map<String, Any?>): AccountRequest? {
        fun path(key: String): String? = (context[key] as? String)?.takeIf(BaseProfile.absolutePathPattern::matches)
        fun bare(request: AccountRequest): AccountRequest? = request.takeIf { context.isEmpty() }
        return when (name) {
            REQUEST_CODE -> path("email")?.takeIf { context.keys == setOf("email") }?.let(AccountRequest::RequestCode)
            SIGN_IN -> when (context["method"]) {
                "email" -> {
                    val email = path("email")
                    val code = path("code")
                    if (context.keys == setOf("method", "email", "code") && email != null && code != null) AccountRequest.SignInWithCode(email, code) else null
                }
                "google" -> AccountRequest.SignInWithGoogle.takeIf { context.keys == setOf("method") }
                "apple" -> AccountRequest.SignInWithApple.takeIf { context.keys == setOf("method") }
                "guest" -> AccountRequest.SignInAsGuest.takeIf { context.keys == setOf("method") }
                else -> null
            }
            SIGN_OUT -> bare(AccountRequest.SignOut)
            SIGN_OUT_EVERYWHERE -> bare(AccountRequest.SignOutEverywhere)
            DELETE -> bare(AccountRequest.Delete)
            else -> null
        }
    }

    /**
     * The text the person typed at [path] of [scope], or null: nothing typed, its every input out of
     * the composition ([hidden]), or a path the scope does not declare as a string the person writes.
     */
    fun typed(scope: ScopeState, path: String, hidden: Set<String>): String? {
        if (path in hidden) return null
        val node = StatePaths.nodeAt(scope.schema.schema, path) ?: return null
        if (StatePaths.writerOf(node) != Writer.USER || StatePaths.classOf(node) == DataClass.DEVICE_ONLY) return null
        return (scope.read(path) as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content?.takeIf { it.isNotBlank() }
    }

    /** The paths the account events of [components] name: what is typed there is never saved. */
    fun paths(components: List<JsonObject>): Set<String> = buildSet {
        for (component in components) for (action in CatalogRefs.actions(component)) {
            val event = (action as? JsonObject)?.get("event") as? JsonObject ?: continue
            val name = (event["name"] as? JsonPrimitive)?.content ?: continue
            val context = (event["context"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content }
            when (val request = read(name, context)) {
                is AccountRequest.RequestCode -> add(request.emailPath)
                is AccountRequest.SignInWithCode -> { add(request.emailPath); add(request.codePath) }
                else -> Unit
            }
        }
    }
}
