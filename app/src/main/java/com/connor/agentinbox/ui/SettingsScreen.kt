package com.connor.agentinbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.connor.agentinbox.data.InboxSettings
import kotlinx.coroutines.launch

/** Server settings, all user-entered: the inbox API base URL and key,
 *  and the dictation endpoint and token for voice replies. Saved to
 *  [com.connor.agentinbox.data.SettingsStore] (secrets Keystore-
 *  encrypted at rest); the values persist across app updates. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    current: InboxSettings,
    onSave: (baseUrl: String, apiKey: String, dictationUrl: String, dictationToken: String) -> Unit,
    onBack: () -> Unit,
    pendingImportUri: String? = null,
    settingsStore: com.connor.agentinbox.data.SettingsStore? = null,
    onImportConsumed: () -> Unit = {},
) {
    var baseUrl by remember { mutableStateOf(current.baseUrl) }
    var apiKey by remember { mutableStateOf(current.apiKey) }
    var dictationUrl by remember { mutableStateOf(current.dictationUrl) }
    var dictationToken by remember { mutableStateOf(current.dictationToken) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            settingsStore?.let { store ->
                ImportSection(
                    store = store,
                    pendingUri = pendingImportUri,
                    onApplied = {
                        onImportConsumed()
                        onSave(
                            store.settings.value.baseUrl,
                            store.settings.value.apiKey,
                            store.settings.value.dictationUrl,
                            store.settings.value.dictationToken,
                        )
                    },
                )
            }

            Text("Inbox server", style = MaterialTheme.typography.titleMedium)
            Text(
                "The Agent Inbox API base URL and its key. The list stays " +
                    "hidden until both are set; the key is stored encrypted.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("API base URL") },
                modifier = Modifier.fillMaxWidth().testTag("settings_base_url"),
                singleLine = true,
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API key") },
                modifier = Modifier.fillMaxWidth().testTag("settings_api_key"),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Text("Voice replies", style = MaterialTheme.typography.titleMedium)
            Text(
                "Dictation endpoint and token. The voice button in the reply " +
                    "box stays hidden until both are set; the token is stored encrypted.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = dictationUrl,
                onValueChange = { dictationUrl = it },
                label = { Text("Dictation URL") },
                modifier = Modifier.fillMaxWidth().testTag("settings_dictation_url"),
                singleLine = true,
            )
            OutlinedTextField(
                value = dictationToken,
                onValueChange = { dictationToken = it },
                label = { Text("Dictation token") },
                modifier = Modifier.fillMaxWidth().testTag("settings_dictation_token"),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    onSave(baseUrl, apiKey, dictationUrl, dictationToken)
                    scope.launch { snack.showSnackbar("Settings saved") }
                },
                modifier = Modifier.fillMaxWidth().testTag("settings_save"),
            ) { Text("Save") }
        }
    }
}
