package com.orchel.catalog.extension

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginName
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlin.reflect.KClass
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * One device action of the app's own (native-reach): what a screen's `app.<name>` event runs. The
 * catalog compiler generates it from the action's contract as `<Name>ActionBinding`, which reads the
 * checked context into the handler's typed input, calls the handler a person or Orchel Agent wrote, and
 * writes its typed answer. The SDK checks the context before [read] and the answer after [write]; one
 * that throws, or answers what the contract does not declare, is `failed` on the screen.
 */
interface OwnAction<Input, Answer> {
    /** The event that raises it, `app.<name>`. */
    val event: String

    fun read(context: ActionContext): Input

    /** Calls the handler, on the main thread, with the activity on screen. Without one the action is `unavailable` and this is never called. */
    suspend fun handle(input: Input, host: ActionHost): Answer

    fun write(answer: Answer): ActionAnswer
}

/** The checked values a screen gave an own action, by name: a path's value under the key without its `Path`, and never where the answer goes. */
class ActionContext(private val values: JsonObject) {
    private fun scalar(key: String): JsonPrimitive? = (values[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun numeral(key: String): JsonPrimitive? = scalar(key)?.takeIf { !it.isString && it.booleanOrNull == null }

    /** The text at [key], or null when there is none. */
    fun text(key: String): String? = scalar(key)?.takeIf { it.isString }?.content

    /** The whole number at [key], or null when there is none. */
    fun integer(key: String): Long? = numeral(key)?.let { whole(it) }

    /** The number at [key], or null when there is none. */
    fun number(key: String): Double? = numeral(key)?.doubleOrNull
}

/** How an own action ended, as the screen reads it at `<into>/status`. */
enum class ActionStatus { OK, DENIED, CANCELLED, UNAVAILABLE, FAILED }

/** What an own action writes under `into`: its [status] and, when it is [ActionStatus.OK], every value its contract declares (a string, a whole number or a number), by name. */
class ActionAnswer(val status: ActionStatus, val values: Map<String, Any?> = emptyMap()) {
    /** Never the values (they are the person's). */
    override fun toString(): String = "ActionAnswer(${status.name.lowercase()})"
}

/**
 * What an own action may use of the app, and all of it (native-reach): the activity on screen, to hand
 * to a system API that asks for one, a system service, the permission prompt, and one system screen
 * started for its result. It holds no way to the screen's data, its state or Orchel's files.
 */
interface ActionHost {
    /** The activity on screen. Pass it to the API that needs one, and read it again after a wait: the system may have replaced it (a rotation). */
    val activity: ComponentActivity

    /** The system service of [type] (`SensorManager::class`), or null on a phone without it. */
    fun <T : Any> service(type: KClass<T>): T?

    /** Asks for whichever of [permissions] are not granted yet, and answers whether all are now. One the app's manifest does not declare is never granted. */
    suspend fun allow(vararg permissions: String): Boolean

    /** Starts one system screen, and answers its result, also when the activity was replaced under it. Throws when the activity is gone for good, which left alone is `failed`. */
    suspend fun <I, O> launch(contract: ActivityResultContract<I, O>, input: I): O
}

/**
 * [action] as the core runs a device event's plugin (native-reach), with the [host] of the activity on
 * screen when it is raised, null for none: then the answer is `unavailable` and nothing of the app's runs.
 */
class OwnActionPlugin<Input, Answer>(private val action: OwnAction<Input, Answer>, private val host: () -> ActionHost?) : DevicePlugin {
    override suspend fun run(request: PluginRequest): PluginResult {
        val screen = host() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return try {
            resultOf(action.write(action.handle(action.read(ActionContext(request.context)), screen)))
        } catch (_: CancellationException) {
            // The shell went, or a handler's own timeout was left to escape: that is its failure.
            currentCoroutineContext().ensureActive()
            PluginResult(PluginStatus.FAILED)
        }
    }

    companion object {
        /** [answer] as the core judges it against the contract: a value of a type no contract has is `failed`. */
        fun resultOf(answer: ActionAnswer): PluginResult {
            val values = LinkedHashMap<String, JsonPrimitive>()
            for ((child, value) in answer.values) {
                values[child] = scalarOf(value ?: continue) ?: return PluginResult(PluginStatus.FAILED)
            }
            return PluginResult(PluginStatus.valueOf(answer.status.name), values)
        }
    }
}

/** The handlers of the installed catalog's own actions, each as the core runs a plugin, by its event's name. The shell's. */
fun OrchelCatalog.actionPlugins(host: () -> ActionHost?): Map<PluginName, DevicePlugin> =
    actions.associate { PluginName(it.event) to OwnActionPlugin(it, host) }

/** [number] as a whole one: `3` and `3.0`, never `3.5`. */
internal fun whole(number: JsonPrimitive): Long? = number.longOrNull ?: number.doubleOrNull?.takeIf { it % 1.0 == 0.0 }?.toLong()

/** A handler's value as JSON, or null for a type no contract declares. */
internal fun scalarOf(value: Any): JsonPrimitive? = when (value) {
    is String -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    else -> null
}
