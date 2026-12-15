package com.connor.agentinbox.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Debug-only e2e hook: writes the server settings from broadcast
 *  extras, so a scenario can configure the app against the local API
 *  double the same way the Settings UI would, without driving the
 *  form. Mirrors SettingsStore.save exactly (the same keys, the same
 *  Keystore encryption at rest). Not present in any release variant:
 *  the receiver lives in src/debug. */
class SettingsTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val store = SettingsStore(context)
        val current = store.settings.value
        store.save(
            current,
            baseUrl = intent.getStringExtra("base_url") ?: current.baseUrl,
            apiKey = intent.getStringExtra("api_key") ?: current.apiKey,
            dictationUrl = intent.getStringExtra("dictation_url") ?: current.dictationUrl,
            dictationToken = intent.getStringExtra("dictation_token") ?: current.dictationToken,
        )
    }

    companion object { const val ACTION = "com.connor.agentinbox.SETTINGS_TEST" }
}
