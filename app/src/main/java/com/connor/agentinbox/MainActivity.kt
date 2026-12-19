package com.connor.agentinbox

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.connor.agentinbox.push.PushRegistrar
import com.connor.agentinbox.ui.InboxScreen
import com.connor.agentinbox.ui.InboxViewModel
import com.connor.agentinbox.ui.theme.AgentInboxTheme

class MainActivity : ComponentActivity() {
    private var openItemId by mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openItemId = extractItemId(intent)
        // A settings bundle opened from the synced settings folder (a
        // VIEW intent for a JSON file): park it for the settings
        // screen, which the inbox opens for the one approval tap.
        if (intent?.action == android.content.Intent.ACTION_VIEW &&
            intent.type == "application/json"
        ) {
            intent.data?.let { (application as InboxApp).pendingImportUri.value = it }
        }
        PushRegistrar.register(this)
        PushRegistrar.shipSavedEndpoint(this)
        setContent {
            val dark = isSystemInDarkTheme()
            AgentInboxTheme(darkTheme = dark) {
                val view = LocalView.current
                if (!view.isInEditMode) SideEffect { val w = view.findActivity()?.window ?: return@SideEffect; val c = WindowCompat.getInsetsController(w, view); c.isAppearanceLightStatusBars = !dark; c.isAppearanceLightNavigationBars = !dark }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: InboxViewModel = viewModel()
                    InboxScreen(vm = vm, list = vm.list.collectAsStateWithLifecycle().value, detail = vm.detail.collectAsStateWithLifecycle().value, openItemId = openItemId, settings = vm.settings.collectAsStateWithLifecycle().value)
                }
            }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); openItemId = extractItemId(intent) }
    private fun extractItemId(intent: Intent?): String? {
        if (intent == null) return null
        intent.getStringExtra(EXTRA_ITEM_ID)?.let { return it }
        val data = intent.data ?: return null
        return data.lastPathSegment?.takeIf { data.toString().contains("item") }
    }
    private fun android.view.View.findActivity(): Activity? { var ctx = context; while (ctx is ContextWrapper) { if (ctx is Activity) return ctx; ctx = ctx.baseContext }; return null }
    companion object { const val EXTRA_ITEM_ID = "item_id" }
}
