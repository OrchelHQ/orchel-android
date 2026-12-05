package com.orchel.catalog

import androidx.a2ui.model.catalog.A2uiFunction
import androidx.a2ui.model.catalog.A2uiFunctionDefinition
import androidx.a2ui.model.catalog.A2uiFunctionReturnType
import androidx.a2ui.model.protocol.A2uiDataPath
import androidx.a2ui.model.protocol.A2uiExecutionContext
import androidx.a2ui.model.schema.A2uiAnySchema
import androidx.a2ui.model.schema.A2uiObjectSchema
import androidx.a2ui.model.schema.A2uiSchema
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.expr.plainToJson
import com.orchel.core.expr.toPlain
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The base catalog's functions (expressions-and-local-actions), registered with the AndroidX engine
 * under the names `catalogs/base-v1/catalog.json` declares. Every expression function hands its
 * call, as written, to core's [Expressions], with the surface's data model and the item of the list
 * template it is drawn in (null outside one), so the device has one evaluator. The renderer seals a
 * call's arguments ([Expressions.seal]) so the engine can't resolve them first. The validator has
 * checked every call before the engine sees it.
 *
 * Each definition's `returnType` is the catalog's ([BaseProfile.functionReturnTypes]): a 1.0 call
 * carries none, and the renderer's v0.9 adapter writes the same type into each call it hands the
 * engine (a2ui-1-0).
 *
 * The local actions are registered so the catalog declares them, but never run here: the renderer
 * consumes every `functionCall` action before the engine would execute it, and the shell writes it
 * through the state engine.
 */
internal object BaseFunctions {
    /** The engine's type for the catalog's `returnType` of [name]. */
    private fun returnType(name: String): A2uiFunctionReturnType {
        val declared = checkNotNull(BaseProfile.functionReturnTypes[name]) { "the base catalog declares no function $name" }
        return A2uiFunctionReturnType.entries.single { it.value == declared }
    }

    val all: List<A2uiFunction> =
        Expressions.names.sorted().map { expression(it) } + typed() + LocalActions.names.sorted().map(::localAction)

    /**
     * A function the catalog types `any` (`if`), once more under each typed name
     * ([Expressions.typedName]): the engine takes a call in a typed position only from a function
     * registered with that return type. The renderer's adapter names the typed one where it can tell
     * what the call answers; each runs as the function itself.
     */
    private fun typed(): List<A2uiFunction> =
        Expressions.names.sorted().filter { BaseProfile.functionReturnTypes[it] == ANY }.flatMap { name ->
            Expressions.answerTypes.map { type ->
                expression(name, Expressions.typedName(name, type), A2uiFunctionReturnType.entries.single { it.value == type })
            }
        }

    private const val ANY = "any"

    /**
     * The engine's schema for a call, from its argument names alone: the validator has checked the
     * values. An argument schema without properties would make the engine refuse `args` outright
     * (AndroidX A2UI `1.0.0-alpha02`, verified 3 November 2026).
     */
    private fun arguments(names: Set<String>): A2uiSchema =
        A2uiObjectSchema(names.associateWith { A2uiAnySchema.INSTANCE }, emptySet(), false, null, null, emptyList())

    private fun definition(name: String, returns: A2uiFunctionReturnType, argumentNames: Set<String>) = object : A2uiFunctionDefinition {
        override val name: String = name
        override val description: String = "Orchel base catalog function $name"
        override val argumentSchema: A2uiSchema = arguments(argumentNames)
        override val returnType: A2uiFunctionReturnType = returns
        override val acceptsUnresolvedArguments: Boolean = true
    }

    /** The expression [name], registered as [registered] answering [returns]. */
    private fun expression(name: String, registered: String = name, returns: A2uiFunctionReturnType = returnType(name)) = object : A2uiFunction {
        override val definition: A2uiFunctionDefinition = definition(registered, returns, setOf(Expressions.SEALED_ARGS))

        override fun execute(args: Map<String, Any>, executionContext: A2uiExecutionContext): Any? {
            val written = (args[Expressions.SEALED_ARGS] as? String)?.let(Json::parseToJsonElement) ?: return null
            val call = JsonObject(mapOf(A2ui.CALL to JsonPrimitive(name), "args" to written))
            val data = plainToJson(executionContext.resolveValue(ROOT))
            val item = executionContext.dataPath.takeUnless { it.normalizedPath == ROOT.normalizedPath }?.let { plainToJson(executionContext.resolveValue(it)) }
            return Expressions.evaluate(call, data, item).toPlain()
        }
    }

    private fun localAction(name: String) = object : A2uiFunction {
        override val definition: A2uiFunctionDefinition = definition(name, returnType(name), checkNotNull(LocalActions.arguments(name)))

        override fun execute(args: Map<String, Any>, executionContext: A2uiExecutionContext): Any? = null
    }

    private val ROOT = A2uiDataPath("/")
}
