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
 *  delivers a filing or revision notification while the app is
 *  backgrounded. The endpoint this service receives is shipped to the
 *  API (/push/register) on registration and on every app open, and the
 *  server POSTs JSON {item_id, title, kind, event} to it when an item
 *  is filed (event=created) or revised (event=updated). A plain-text
 *  body is also accepted. Tapping the notification opens the app on
 *  that item (MainActivity EXTRA_ITEM_ID / agentinbox://item/<id>
 *  deep link). The one message path is [handleInboxPush]; the
 *  debug-only PushTestReceiver drives it with the server's exact
 *  payload so e2e can prove the push-to-notification-to-tap chain. */
class AgentInboxPushService : PushService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        // Persist first, then ship the endpoint to the API so filing
        // and revision notifications are POSTed to this device.
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString("endpoint", endpoint.url).apply()
        val deviceId = deviceId(applicationContext)
        scope.launch { try { (application as? InboxApp)?.repo?.registerPush(deviceId, endpoint.url) } catch (_: Exception) { } }
    }
    override fun onMessage(message: PushMessage, instance: String) {
        val raw = runCatching { String(message.content) }.getOrDefault("")
        handleInboxPush(applicationContext, raw)
        scope.launch { try { (application as? InboxApp)?.repo?.refresh() } catch (_: Exception) { } }
    }
    override fun onRegistrationFailed(reason: FailedReason, instance: String) { Log.w(TAG, "registration failed: $reason") }
    override fun onUnregistered(instance: String) { val deviceId = deviceId(applicationContext); applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("endpoint").apply(); scope.launch { try { (application as? InboxApp)?.repo?.unregisterPush(deviceId) } catch (_: Exception) { } } }
    companion object { private const val TAG = "AgentInboxPush"; const val PREFS = "agent_inbox_push" }
}

/** The one message path: parse one delivered payload and post its
 *  notification. Real deliveries arrive through
 *  [AgentInboxPushService.onMessage]; the debug-only e2e receiver
 *  drives this same function with the server's exact payload (a
 *  real distributor delivery cannot be simulated from adb). */
fun handleInboxPush(context: Context, raw: String) {
    // Real payload (agent_inbox_api.send_item_notification, POSTed
    // directly to this endpoint): JSON {item_id, title, kind,
    // event, message, click}. A plain-text body is also accepted.
    val parsed = parsePushPayload(raw)
    postNotification(context, parsed.first, parsed.second, parsed.third)
}

/** Parse one server push payload into (itemId, title, heading).
 *  JSON {item_id, title/message, event}; plain text is the title. */
fun parsePushPayload(raw: String): Triple<String?, String, String> {
    var itemId: String? = null; var title = "New Agent Inbox item"; var heading = "Agent Inbox"
    try { val o = JSONObject(raw); itemId = o.optString("item_id", o.optString("id", "")).takeIf { it.isNotEmpty() }; title = o.optString("message", o.optString("title", title)).ifBlank { title }; if (o.optString("event", "") == "updated") heading = "Agent Inbox: updated" } catch (_: Exception) { if (raw.isNotBlank()) title = raw.take(80) }
    return Triple(itemId, title, heading)
}

fun deviceId(context: Context): String {
    val prefs = context.getSharedPreferences(AgentInboxPushService.PREFS, Context.MODE_PRIVATE)
    prefs.getString("device_id", null)?.let { return it }
    val id = java.util.UUID.randomUUID().toString()
    prefs.edit().putString("device_id", id).apply()
    return id
}

fun postNotification(context: Context, itemId: String?, title: String, heading: String = "Agent Inbox") {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(NotificationChannel("agent_inbox_new", "Agent Inbox", NotificationManager.IMPORTANCE_HIGH))
    val intent = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP; if (itemId != null) putExtra(MainActivity.EXTRA_ITEM_ID, itemId) }
    val pending = PendingIntent.getActivity(context, itemId?.hashCode() ?: 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notification = NotificationCompat.Builder(context, "agent_inbox_new").setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(heading).setContentText(title).setAutoCancel(true).setContentIntent(pending).build()
    try { manager.notify(itemId?.hashCode() ?: 4201, notification) } catch (_: SecurityException) { }
}

object PushRegistrar {
    fun register(activity: Activity) {
        if (UnifiedPush.getDistributors(activity).isEmpty()) return
        UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { success -> if (success) UnifiedPush.register(activity, messageForDistributor = "Agent Inbox") }
    }
    /** Re-ship the saved endpoint on every app open (the common
     *  pattern): covers registration that happened before the API
     *  route existed, endpoint rotation, and a missed first ship.
     *  The server upserts by device id, so retries are idempotent. */
    fun shipSavedEndpoint(activity: Activity) {
        val prefs = activity.getSharedPreferences(AgentInboxPushService.PREFS, Context.MODE_PRIVATE)
        val endpoint = prefs.getString("endpoint", null) ?: return
        (activity.application as? InboxApp)?.repo?.registerPush(deviceId(activity), endpoint)
    }
}
