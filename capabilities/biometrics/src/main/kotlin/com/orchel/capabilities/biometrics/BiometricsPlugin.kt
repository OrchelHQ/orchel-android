package com.orchel.capabilities.biometrics

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * The device's owner check (device-capabilities, plugin `biometrics`), asked by a confirmation sheet
 * whose declaration sets `confirmation.authenticate`, or by a screen (`device.authenticate`,
 * base-reach): the system's biometric prompt, with the device's
 * PIN, pattern or password as the fallback (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL` from Android 11,
 * `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` before, where the strong pairing is not allowed). The sheet's
 * title, or the event's `reason`, is the prompt's title. [activity] is the one on screen, which must be a `FragmentActivity`
 * (androidx.biometric's requirement). Its only permission is `USE_BIOMETRIC`.
 */
class BiometricsPlugin internal constructor(private val system: Current<OwnerCheck>) : DevicePlugin {
    constructor(activity: () -> FragmentActivity?) : this(system = { activity()?.let(::SystemOwnerCheck) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != PluginRequest.AUTHENTICATE && request.event != DeviceEvents.AUTHENTICATE) return PluginResult(PluginStatus.UNAVAILABLE)
        val reason = (request.context["reason"] as? JsonPrimitive)?.content.orEmpty()
        val check = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        availability(check.canAuthenticate())?.let { return PluginResult(it) }
        return PluginResult(outcome(check.prompt(reason)))
    }

    internal companion object {
        /** What [BiometricManager.canAuthenticate] says before any prompt: null when the prompt may be shown. */
        fun availability(answer: Int): PluginStatus? = when (answer) {
            BiometricManager.BIOMETRIC_SUCCESS, BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> null
            // No screen lock, no hardware, or none the policy allows: the sheet cannot be confirmed here.
            else -> PluginStatus.UNAVAILABLE
        }

        /** How a prompt ended. A failed attempt inside the prompt does not end it; the person may try again there. */
        fun outcome(prompted: Prompted): PluginStatus = when (prompted) {
            Prompted.Passed -> PluginStatus.OK
            is Prompted.Error -> when (prompted.code) {
                BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_TIMEOUT -> PluginStatus.CANCELLED
                BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL, BiometricPrompt.ERROR_HW_NOT_PRESENT,
                BiometricPrompt.ERROR_HW_UNAVAILABLE, BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> PluginStatus.UNAVAILABLE
                else -> PluginStatus.FAILED
            }
        }
    }
}

/** How the system prompt ended. */
internal sealed interface Prompted {
    data object Passed : Prompted
    data class Error(val code: Int) : Prompted
}

/** The OS boundary: whether the check can run, and the prompt itself. */
internal interface OwnerCheck {
    fun canAuthenticate(): Int
    suspend fun prompt(reason: String): Prompted
}

private class SystemOwnerCheck(private val activity: FragmentActivity) : OwnerCheck {
    private val authenticators =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    override fun canAuthenticate(): Int = BiometricManager.from(activity).canAuthenticate(authenticators)

    override suspend fun prompt(reason: String): Prompted = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { waiting ->
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (waiting.isActive) waiting.resume(Prompted.Passed)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (waiting.isActive) waiting.resume(Prompted.Error(errorCode))
                    }
                },
            )
            waiting.invokeOnCancellation { prompt.cancelAuthentication() }
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(reason.ifBlank { " " })
                    .setAllowedAuthenticators(authenticators)
                    .build(),
            )
        }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
