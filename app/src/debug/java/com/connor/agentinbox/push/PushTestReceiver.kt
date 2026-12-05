package com.connor.agentinbox.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONObject

/**
 * Debug-only e2e seam: a real UnifiedPush delivery cannot be
 * simulated from adb (the distributor binds to the app process),
 * so this receiver takes the item fields as broadcast extras,
 * assembles the exact JSON payload the API sends, and runs it
 * through the same handler AgentInboxPushService uses. Debug
 * builds only; the release APK does not contain it.
 */
class PushTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getStringExtra("item_id") ?: ""
        val payload = JSONObject()
            .put("item_id", itemId)
            .put("title", intent.getStringExtra("title") ?: "")
            .put("kind", intent.getStringExtra("kind") ?: "Draft")
            .put("event", intent.getStringExtra("event") ?: "created")
            .put("message", intent.getStringExtra("title") ?: "")
            .put("click", "agentinbox://item/$itemId")
            .toString()
        handleInboxPush(context, payload)
    }
}
