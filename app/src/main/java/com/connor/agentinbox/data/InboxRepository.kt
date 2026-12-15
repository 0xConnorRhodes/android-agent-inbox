package com.connor.agentinbox.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

sealed interface ListUiState {
    data object Loading : ListUiState
    data object NotConfigured : ListUiState
    data class Ready(val sections: InboxSections) : ListUiState
    data class Failed(val message: String) : ListUiState
}

sealed interface DetailUiState {
    data object Loading : DetailUiState
    data class Ready(val item: InboxItem) : DetailUiState
    data class Failed(val message: String) : DetailUiState
}

class InboxRepository(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsStore(context)
    private val mutex = Mutex()
    private val cacheFile = File(File(context.filesDir, "cache").apply { mkdirs() }, "items.json")
    private val _list = MutableStateFlow<ListUiState>(ListUiState.Loading)
    val list: StateFlow<ListUiState> = _list.asStateFlow()
    private val _detail = MutableStateFlow<DetailUiState?>(null)
    val detail: StateFlow<DetailUiState?> = _detail.asStateFlow()
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()
    @Volatile private var currentQuery: String = ""
    @Volatile private var allItems: List<InboxItem> = emptyList()

    init {
        scope.launch {
            try {
                val cached = InboxItem.parseList(cacheFile.readText())
                if (cached.isNotEmpty() && _list.value is ListUiState.Loading) { allItems = cached; _list.value = ListUiState.Ready(InboxSections.group(cached)) }
            } catch (_: Exception) { }
        }
    }

    /** The api built from the current on-device settings; throws
     *  [NotConfiguredException] while the user has not filled in the
     *  server settings yet. */
    private fun api(): InboxApi = settings.settings.value.let { s ->
        if (!s.configured) throw NotConfiguredException()
        InboxApi(key = s.apiKey, baseUrl = s.baseUrl, dictationToken = s.dictationToken, dictationUrl = s.dictationUrl)
    }

    class NotConfiguredException : Exception("not configured")

    fun refresh(q: String = currentQuery) {
        currentQuery = q
        if (!settings.settings.value.configured) { _list.value = ListUiState.NotConfigured; return }
        scope.launch {
            mutex.withLock {
                try {
                    val items = api().list(q = q.ifBlank { null })
                    allItems = items
                    if (q.isBlank()) { try { cacheFile.writeText(org.json.JSONArray().apply { }.toString()) } catch (_: Exception) { }; persistRaw(items) }
                    _list.value = ListUiState.Ready(InboxSections.group(items))
                } catch (e: Exception) {
                    val raw = e.message ?: e.toString()
                    _errors.tryEmit(raw)
                    if (_list.value !is ListUiState.Ready) _list.value = ListUiState.Failed(raw)
                }
            }
        }
    }

    private fun persistRaw(items: List<InboxItem>) {
        // Cache is a rendering aid only; store a minimal JSON list rebuilt from items.
        try {
            val arr = org.json.JSONArray()
            for (it in items) { arr.put(org.json.JSONObject().put("id", it.id).put("kind", it.kind).put("title", it.title).put("body", it.body).put("snippet", it.snippet).put("status", it.status.key).put("created_at", it.createdAt ?: "")) }
            cacheFile.writeText(arr.toString())
        } catch (_: Exception) { }
    }

    fun openItem(id: String) {
        _detail.value = DetailUiState.Loading
        scope.launch {
            try { _detail.value = DetailUiState.Ready(api().get(id)) } catch (e: Exception) { val raw = e.message ?: e.toString(); _detail.value = DetailUiState.Failed(raw); _errors.tryEmit(raw) }
        }
    }
    fun clearDetail() { _detail.value = null }

    fun reply(id: String, text: String, comments: List<DraftComment> = emptyList()) {
        scope.launch {
            try { api().reply(id, text, comments); _messages.tryEmit("Reply sent"); openItem(id); refresh() } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }
    fun editBody(id: String, body: String, onSuccess: () -> Unit = {}) {
        scope.launch {
            try { api().edit(id, body); _messages.tryEmit("Text edited"); onSuccess(); openItem(id); refresh() } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }
    fun action(id: String, action: String) {
        scope.launch {
            try { api().action(id, action); openItem(id); refresh() } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }
    fun archive(id: String) {
        scope.launch {
            try { api().action(id, "archive"); refresh() } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }
    fun archiveAllActioned() {
        scope.launch {
            try { api().archiveAllActioned(); _messages.tryEmit("Archived all actioned"); refresh() } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }
    fun registerPush(deviceId: String, endpoint: String) {
        // Skipped silently while unconfigured: the endpoint stays saved
        // in prefs and ships on a later app open once settings exist.
        if (!settings.settings.value.configured) return
        scope.launch { try { api().registerPush(deviceId, endpoint) } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) } }
    }
    fun unregisterPush(deviceId: String) {
        if (!settings.settings.value.configured) return
        scope.launch { try { api().unregisterPush(deviceId) } catch (_: Exception) { } }
    }
    fun transcribe(file: File, onText: (String) -> Unit) {
        if (!settings.settings.value.dictationConfigured) { _errors.tryEmit("Voice reply needs the dictation settings"); return }
        scope.launch {
            try { val text = api().transcribe(file); if (text.isBlank()) _errors.tryEmit("Transcription returned empty text") else onText(text) } catch (e: Exception) { _errors.tryEmit(e.message ?: e.toString()) }
        }
    }

}
