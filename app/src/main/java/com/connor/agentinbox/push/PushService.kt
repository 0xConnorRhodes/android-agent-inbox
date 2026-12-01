package com.connor.agentinbox.push

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.connor.agentinbox.InboxApp
import com.connor.agentinbox.MainActivity
import com.connor.agentinbox.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/** UnifiedPush receiver, the common pattern: the ntfy distributor
 *  delivers a filing notification while the app is backgrounded. The
 *  payload is JSON {item_id, title} when the server sends JSON, or plain
 *  text otherwise. Tapping the notification opens the app on that item
 *  (MainActivity EXTRA_ITEM_ID / agentinbox://item/<id> deep link). */
class AgentInboxPushService : PushService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        // The real API has no device registration route: filing
        // notifications are published server-side to the ntfy topic.
        // Registration here is local, with the distributor only.
        applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("endpoint", endpoint.url).apply()
    }
    override fun onMessage(message: PushMessage, instance: String) {
        val raw = runCatching { String(message.content) }.getOrDefault("")
        var itemId: String? = null; var title = "New Agent Inbox item"
        // Real filing payload (agent_inbox_api.send_filing_notification):
        // ntfy delivers the item title as the message body (plain text).
        // A JSON body with item_id/message is also accepted if a future
        // server sends one directly to this endpoint.
        try { val o = JSONObject(raw); itemId = o.optString("item_id", o.optString("id", "")).takeIf { it.isNotEmpty() }; title = o.optString("message", o.optString("title", title)).ifBlank { title } } catch (_: Exception) { if (raw.isNotBlank()) title = raw.take(80) }
        postNotification(applicationContext, itemId, title)
        scope.launch { try { (application as? InboxApp)?.repo?.refresh() } catch (_: Exception) { } }
    }
    override fun onRegistrationFailed(reason: FailedReason, instance: String) { Log.w(TAG, "registration failed: $reason") }
    override fun onUnregistered(instance: String) { applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("endpoint").apply() }
    companion object { private const val TAG = "AgentInboxPush"; const val PREFS = "agent_inbox_push" }
}

fun postNotification(context: Context, itemId: String?, title: String) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(NotificationChannel("agent_inbox_new", "Agent Inbox", NotificationManager.IMPORTANCE_DEFAULT))
    val intent = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP; if (itemId != null) putExtra(MainActivity.EXTRA_ITEM_ID, itemId) }
    val pending = PendingIntent.getActivity(context, itemId?.hashCode() ?: 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notification = NotificationCompat.Builder(context, "agent_inbox_new").setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle("Agent Inbox").setContentText(title).setAutoCancel(true).setContentIntent(pending).build()
    try { manager.notify(itemId?.hashCode() ?: 4201, notification) } catch (_: SecurityException) { }
}

object PushRegistrar {
    fun register(activity: Activity) {
        if (UnifiedPush.getDistributors(activity).isEmpty()) return
        UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { success -> if (success) UnifiedPush.register(activity, messageForDistributor = "Agent Inbox") }
    }
}
