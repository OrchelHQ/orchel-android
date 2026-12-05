package com.orchel.capabilities.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.PluginSupport
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Local notifications (device-capabilities, plugin `notifications`): `device.notify` schedules one by
 * its `id`, `afterSeconds` from now, replacing a pending one of the same id; `device.notify-cancel`
 * removes it. At most [MAX_PENDING] are pending, tracked by id here. The alarm is inexact
 * (`AlarmManager.setAndAllowWhileIdle`, so no exact-alarm permission), and the notification opens the
 * app. From Android 13 the OS is asked for `POST_NOTIFICATIONS` when one is scheduled. Title and body
 * are the bundle's literals. [channelName] is the host's name for the notification channel.
 */
class NotificationsPlugin internal constructor(private val system: Current<NotificationSystem>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?, channelName: String = "Notifications") :
        this(system = { activity()?.let { SystemNotifications(it, channelName) } })

    override suspend fun run(request: PluginRequest): PluginResult {
        val notifications = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        val id = request.text("id") ?: return PluginResult(PluginStatus.FAILED)
        return when (request.event) {
            DeviceEvents.NOTIFY -> {
                val title = request.text("title") ?: return PluginResult(PluginStatus.FAILED)
                val body = request.text("body") ?: return PluginResult(PluginStatus.FAILED)
                val after = (request.context["afterSeconds"] as? JsonPrimitive)?.longOrNull ?: return PluginResult(PluginStatus.FAILED)
                if (!notifications.allowed() && !notifications.ask()) return PluginResult(PluginStatus.DENIED)
                if (!roomFor(id, notifications.pending())) return PluginResult(PluginStatus.FAILED)
                notifications.schedule(id, title, body, after)
                PluginResult(PluginStatus.OK)
            }
            DeviceEvents.NOTIFY_CANCEL -> {
                notifications.cancel(id)
                PluginResult(PluginStatus.OK)
            }
            else -> PluginResult(PluginStatus.UNAVAILABLE)
        }
    }

    private fun PluginRequest.text(key: String): String? = (context[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    internal companion object {
        const val MAX_PENDING = 64

        /** Whether [id] may be scheduled with [pending] ids pending: the same id replaces itself; a new one needs room. */
        fun roomFor(id: String, pending: Set<String>): Boolean = id in pending || pending.size < MAX_PENDING
    }
}

/** The OS boundary. */
internal interface NotificationSystem {
    /** Whether the app may post notifications now. */
    fun allowed(): Boolean
    /** Asks the OS where it asks (Android 13 and later); whether they are allowed after. */
    suspend fun ask(): Boolean
    /** The ids pending now. */
    fun pending(): Set<String>
    fun schedule(id: String, title: String, body: String, afterSeconds: Long)
    fun cancel(id: String)
}

private class SystemNotifications(private val activity: ComponentActivity, private val channelName: String) : NotificationSystem {
    private val context: Context = activity.applicationContext

    override fun allowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || PluginSupport.granted(context, listOf(Manifest.permission.POST_NOTIFICATIONS)))

    override suspend fun ask(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PluginSupport.ask(activity, listOf(Manifest.permission.POST_NOTIFICATIONS))
        return allowed()
    }

    override fun pending(): Set<String> = NotifyReceiver.pending(context)

    override fun schedule(id: String, title: String, body: String, afterSeconds: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(NotificationChannel(NotifyReceiver.CHANNEL, channelName, NotificationManager.IMPORTANCE_DEFAULT))
        }
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = SystemClock.elapsedRealtime() + afterSeconds * 1000
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, NotifyReceiver.intent(context, id, title, body))
        NotifyReceiver.track(context, id, true)
    }

    override fun cancel(id: String) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarms.cancel(NotifyReceiver.intent(context, id, null, null))
        NotificationManagerCompat.from(context).cancel(NotifyReceiver.TAG, id.hashCode())
        NotifyReceiver.track(context, id, false)
    }
}

/** Posts a scheduled notification when its alarm fires; tapping it opens the app. */
class NotifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        track(context, id, false)
        val title = intent.getStringExtra(TITLE) ?: return
        val body = intent.getStringExtra(BODY) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !PluginSupport.granted(context, listOf(Manifest.permission.POST_NOTIFICATIONS))) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val open = launch?.let { PendingIntent.getActivity(context, id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(TAG, id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Notifications were turned off after it was scheduled.
        }
    }

    internal companion object {
        const val CHANNEL = "orchel.notifications"
        const val TAG = "orchel.notify"
        private const val TITLE = "title"
        private const val BODY = "body"
        private const val STORE = "orchel.notifications"
        private const val PENDING = "pending"

        /** The alarm's intent for [id]; one per id, so a second schedule replaces the first. */
        fun intent(context: Context, id: String, title: String?, body: String?): PendingIntent {
            val intent = Intent(context, NotifyReceiver::class.java).setData(Uri.fromParts("orchel-notify", id, null))
            title?.let { intent.putExtra(TITLE, it) }
            body?.let { intent.putExtra(BODY, it) }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        fun pending(context: Context): Set<String> =
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getStringSet(PENDING, emptySet()).orEmpty().toSet()

        fun track(context: Context, id: String, pending: Boolean) {
            val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val now = pending(context).let { if (pending) it + id else it - id }
            prefs.edit().putStringSet(PENDING, now).apply()
        }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
