package com.orchel.capabilities.review

import android.app.Activity
import com.google.android.gms.tasks.Task
import com.google.android.play.core.review.ReviewException
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.play.core.review.model.ReviewErrorCode
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * The store's rating prompt (base-reach, plugin `review`, `device.review`): Play's in-app review. Play
 * decides whether to show it and says neither that nor what the person did, so `ok` means it was asked.
 * A phone without the Play Store is `unavailable`. [activity] is the one on screen.
 */
class ReviewPlugin internal constructor(private val system: Current<ReviewStore>) : DevicePlugin {
    constructor(activity: () -> Activity?) : this(system = { activity()?.let(::PlayReview) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.REVIEW) return PluginResult(PluginStatus.UNAVAILABLE)
        val store = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return PluginResult(
            when (store.ask()) {
                Asked.DONE -> PluginStatus.OK
                Asked.NO_STORE -> PluginStatus.UNAVAILABLE
                Asked.ERROR -> PluginStatus.FAILED
            },
        )
    }
}

/** How asking the store ended; [DONE] whether or not it showed anything. */
internal enum class Asked { DONE, NO_STORE, ERROR }

/** The OS boundary: asks the store once. */
internal fun interface ReviewStore {
    suspend fun ask(): Asked
}

private class PlayReview(private val activity: Activity) : ReviewStore {
    override suspend fun ask(): Asked = withContext(Dispatchers.Main) {
        try {
            val manager = ReviewManagerFactory.create(activity)
            manager.launchReviewFlow(activity, manager.requestReviewFlow().answer()).answer()
            Asked.DONE
        } catch (e: ReviewException) {
            if (e.errorCode == ReviewErrorCode.PLAY_STORE_NOT_FOUND) Asked.NO_STORE else Asked.ERROR
        }
    }

    private suspend fun <T> Task<T>.answer(): T = suspendCancellableCoroutine { waiting ->
        addOnSuccessListener { if (waiting.isActive) waiting.resume(it) }
        addOnFailureListener { if (waiting.isActive) waiting.resumeWithException(it) }
        addOnCanceledListener { waiting.cancel() }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
