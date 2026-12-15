package com.connor.agentinbox.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.connor.agentinbox.InboxApp
import com.connor.agentinbox.data.DetailUiState
import com.connor.agentinbox.data.DraftComment
import com.connor.agentinbox.data.ListUiState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class InboxViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = InboxApp.get(app).repo
    val list: StateFlow<ListUiState> = repo.list
    val detail: StateFlow<DetailUiState?> = repo.detail
    val settings = repo.settings.settings
    val errors: SharedFlow<String> = repo.errors
    val messages: SharedFlow<String> = repo.messages
    fun refresh(q: String = "") = repo.refresh(q)
    fun search(q: String) = repo.refresh(q)
    fun saveSettings(baseUrl: String, apiKey: String, dictationUrl: String, dictationToken: String) =
        repo.settings.save(settings.value, baseUrl, apiKey, dictationUrl, dictationToken)
    fun open(id: String) = repo.openItem(id)
    fun clearDetail() = repo.clearDetail()
    fun reply(id: String, text: String, comments: List<DraftComment> = emptyList()) = repo.reply(id, text, comments)
    fun editBody(id: String, body: String, onSuccess: () -> Unit = {}) = repo.editBody(id, body, onSuccess)
    fun action(id: String, action: String) = repo.action(id, action)
    fun archive(id: String) = repo.archive(id)
    fun archiveAllActioned() = repo.archiveAllActioned()
    fun transcribe(file: File, onText: (String) -> Unit) = repo.transcribe(file, onText)
}
