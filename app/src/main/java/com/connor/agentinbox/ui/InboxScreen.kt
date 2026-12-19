package com.connor.agentinbox.ui

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.connor.agentinbox.data.COMMENT_CHIPS
import com.connor.agentinbox.data.DetailUiState
import com.connor.agentinbox.data.DraftComment
import com.connor.agentinbox.data.InboxItem
import com.connor.agentinbox.data.InboxSettings
import com.connor.agentinbox.data.appendChip
import com.connor.agentinbox.data.canSendReply
import com.connor.agentinbox.data.formatReplyPreview
import com.connor.agentinbox.data.quotePreview
import com.connor.agentinbox.data.InboxSections
import com.connor.agentinbox.data.ItemStatus
import com.connor.agentinbox.data.ListUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.connor.agentinbox.data.Markdown
import com.connor.agentinbox.data.MdBlock
import kotlinx.coroutines.flow.SharedFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(vm: InboxViewModel, list: ListUiState, detail: DetailUiState?, openItemId: String?, settings: InboxSettings) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.errors.collect { snack.showSnackbar(it) } }
    LaunchedEffect(vm) { vm.messages.collect { snack.showSnackbar(it) } }
    LaunchedEffect(openItemId) { if (openItemId != null) vm.open(openItemId) }
    var showSettings by remember { mutableStateOf(false) }
    // A bundle opened from outside opens the settings form once.
    val app = LocalContext.current as com.connor.agentinbox.InboxApp
    val pendingImport = app.pendingImportUri.value?.toString()
    LaunchedEffect(pendingImport) {
        if (pendingImport != null) showSettings = true
    }
    if (showSettings) {
        androidx.activity.compose.BackHandler { showSettings = false; vm.refresh() }
        SettingsScreen(
            current = settings,
            pendingImportUri = pendingImport,
            settingsStore = app.settingsStore,
            onImportConsumed = { app.pendingImportUri.value = null },
            onSave = { baseUrl, apiKey, dictationUrl, dictationToken -> vm.saveSettings(baseUrl, apiKey, dictationUrl, dictationToken) },
            onBack = { showSettings = false; vm.refresh() },
        )
        return
    }
    if (detail != null) {
        // System Back returns to the list, not out of the app: the
        // detail is Compose state, not a separate activity.
        androidx.activity.compose.BackHandler { vm.clearDetail() }
        DetailScreen(vm = vm, detail = detail, snack = snack, onBack = { vm.clearDetail() }, voiceEnabled = settings.dictationConfigured)
        return
    }
    var query by remember { mutableStateOf("") }
    Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = {
        TopAppBar(title = { Text("Agent Inbox") }, actions = {
            IconButton(onClick = { vm.refresh(query) }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
            IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp)) {
            OutlinedTextField(value = query, onValueChange = { query = it; vm.search(it) }, label = { Text("Search") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("search_field"))
            when (val s = list) {
                is ListUiState.Loading -> Text("Loading", Modifier.padding(16.dp))
                is ListUiState.NotConfigured -> Column(Modifier.padding(16.dp)) {
                    Text("No server configured yet. Set the inbox API base URL and its key in Settings, and the inbox list appears here.", Modifier.testTag("not_configured"))
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { showSettings = true }, modifier = Modifier.testTag("open_settings")) { Text("Open Settings") }
                }
                is ListUiState.Failed -> Column(Modifier.padding(16.dp)) { Text(s.message); Button(onClick = { vm.refresh(query) }) { Text("Retry") } }
                is ListUiState.Ready -> SectionsList(s.sections, onOpen = { vm.open(it) }, onArchive = { vm.archive(it) }, onArchiveAll = { vm.archiveAllActioned() })
            }
        }
    }
}

@Composable
private fun SectionsList(sections: InboxSections, onOpen: (String) -> Unit, onArchive: (String) -> Unit, onArchiveAll: () -> Unit) {
    // Fold state for every section, mirroring Dev Queue Manager:
    // Ready and Replied start expanded, Actioned and Archived start
    // collapsed. In rememberSaveable so it survives activity
    // recreation (fold/unfold, theme flip) and leaving/returning to
    // the screen in the same process.
    var readyOpen by rememberSaveable { mutableStateOf(true) }
    var repliedOpen by rememberSaveable { mutableStateOf(true) }
    var actionedOpen by rememberSaveable { mutableStateOf(false) }
    var archivedOpen by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionHeader("Ready", sections.ready.size, readyOpen) { readyOpen = !readyOpen } }
        if (readyOpen) {
            if (sections.ready.isEmpty()) item { Text("Nothing ready.", Modifier.padding(8.dp)) }
            items(sections.ready, key = { it.id }) { ItemRow(it, onOpen) }
        }
        item { SectionHeader("Replied", sections.replied.size, repliedOpen) { repliedOpen = !repliedOpen } }
        if (repliedOpen) {
            if (sections.replied.isEmpty()) item { Text("Nothing replied.", Modifier.padding(8.dp)) }
            items(sections.replied, key = { it.id }) { ItemRow(it, onOpen) }
        }
        item { SectionHeader("Actioned", sections.actioned.size, actionedOpen, trailing = { if (sections.actioned.isNotEmpty()) TextButton(onClick = onArchiveAll) { Text("Archive all") } }) { actionedOpen = !actionedOpen } }
        if (actionedOpen) items(sections.actioned, key = { it.id }) { item -> SwipeArchiveRow(item, onOpen, onArchive) }
        item { SectionHeader("Archived", sections.archived.size, archivedOpen) { archivedOpen = !archivedOpen } }
        if (archivedOpen) items(sections.archived, key = { it.id }) { ItemRow(it, onOpen) }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, open: Boolean, trailing: (@Composable () -> Unit)? = null, onToggle: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (open) Icons.Filled.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = if (open) "Collapse $title" else "Expand $title")
            Spacer(Modifier.padding(4.dp))
            Text("$title ($count)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (trailing != null) {
                Spacer(Modifier.weight(1f))
                trailing()
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ItemRow(item: InboxItem, onOpen: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpen(item.id) }) {
        Column(Modifier.padding(10.dp)) {
            Row { Text(item.kindLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold); Spacer(Modifier.padding(6.dp)); Text(item.timeLabel, style = MaterialTheme.typography.labelMedium) }
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.notePreview != null) Text("Agent: " + item.notePreview, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("note_preview"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeArchiveRow(item: InboxItem, onOpen: (String) -> Unit, onArchive: (String) -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v -> if (v == SwipeToDismissBoxValue.EndToStart || v == SwipeToDismissBoxValue.StartToEnd) { onArchive(item.id); true } else false })
    SwipeToDismissBox(state = state, backgroundContent = { Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.CenterEnd) { Text("Archive") } }) { ItemRow(item, onOpen) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(vm: InboxViewModel, detail: DetailUiState, snack: SnackbarHostState, onBack: () -> Unit, voiceEnabled: Boolean) {
    Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = { TopAppBar(title = { Text("Agent Inbox item") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (val d = detail) {
                is DetailUiState.Loading -> Text("Loading", Modifier.padding(16.dp))
                is DetailUiState.Failed -> Text(d.message, Modifier.padding(16.dp))
                is DetailUiState.Ready -> DetailContent(vm, d.item, snack, voiceEnabled)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DetailContent(vm: InboxViewModel, item: InboxItem, snack: SnackbarHostState, voiceEnabled: Boolean) {
    val context = LocalContext.current
    var replyText by remember(item.id) { mutableStateOf("") }
    var recording by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf<String?>(null) }
    val recorder = remember { VoiceRecorder(context) }
    // Anchored comments (Connor's approved mockup, 2026-12-02):
    // pending comments are local state until Send submits them with
    // the general reply as one reply carrying comments[].
    var pendingComments by remember(item.id) { mutableStateOf<List<DraftComment>>(emptyList()) }
    var editorQuote by remember(item.id) { mutableStateOf<String?>(null) }
    var editorIndex by remember(item.id) { mutableStateOf<Int?>(null) }
    var editorText by remember(item.id) { mutableStateOf("") }
    var editingBody by remember(item.id) { mutableStateOf(false) }
    var editBodyText by remember(item.id) { mutableStateOf("") }
    var showingOriginal by remember(item.id) { mutableStateOf(false) }
    // History starts folded on every open (Connor's pick, 2026-12-05).
    var historyExpanded by remember(item.id) { mutableStateOf(false) }
    val displayedBody = item.displayBody(showingOriginal)
    val pastRevisions = item.pastRevisions()
    val currentNote = item.note
    val bodyAnnotated = remember(item.id, displayedBody, pendingComments, showingOriginal) { buildBodyAnnotated(displayedBody, if (showingOriginal) emptyList() else pendingComments) }
    var bodyValue by remember(item.id) { mutableStateOf(TextFieldValue(bodyAnnotated)) }
    LaunchedEffect(bodyAnnotated) { bodyValue = bodyValue.copy(annotatedString = bodyAnnotated) }
    val selStart = minOf(bodyValue.selection.start, bodyValue.selection.end)
    val selEnd = maxOf(bodyValue.selection.start, bodyValue.selection.end)
    val selectedText = if (selEnd > selStart) bodyValue.annotatedString.text.substring(selStart, selEnd).trim() else ""
    // Selection toolbar for the body field: the stock Copy / Select
    // all actions plus Add comment, which opens the comment editor
    // sheet in place (Connor, 2026-12-02). The callback is refreshed
    // every recomposition so it always reads the live selection.
    // The list state is hoisted and explicit so opening or closing
    // the sheet never moves the scroll position.
    val detailListState = rememberLazyListState()
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val annotateToolbar = remember { AnnotateTextToolbar() }
    SideEffect {
        annotateToolbar.onAddComment = {
            if (selectedText.isNotBlank()) { editorQuote = selectedText; editorIndex = null; editorText = "" }
        }
    }
    // Haptics identical to Notes voice overlay: a LongPress
    // tick on record start, a tick when a recording stops and sends,
    // and a double tick (tick, 70ms, tick) when a long press arms
    // the cancel.
    val haptics = LocalHapticFeedback.current
    val uiScope = rememberCoroutineScope()
    fun tick() = haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    fun doubleTick() { uiScope.launch { tick(); delay(70); tick() } }
    fun startVoice() {
        val err = recorder.start()
        if (err != null) { voiceError = err; return }
        voiceError = null
        recording = true
        tick()
    }
    // Permission BEFORE recording (Notes tapIdle): a tap without the
    // grant only remembers the intent and launches the request;
    // recording starts in the grant callback, never in the same tap.
    var pendingRecord by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && pendingRecord) startVoice()
        if (!granted) voiceError = "Microphone permission denied, recording not started"
        pendingRecord = false
    }
    fun tapVoice() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) startVoice() else { pendingRecord = true; permLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
    Column(Modifier.fillMaxSize()) {
    LazyColumn(state = detailListState, modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
        item {
            Row { Text(item.kindLabel, fontWeight = FontWeight.Bold); Spacer(Modifier.padding(6.dp)); Text(item.timeLabel); if (item.edited) { Spacer(Modifier.padding(6.dp)); Text("edited", fontWeight = FontWeight.Bold, modifier = Modifier.testTag("edited_badge")) } }
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            if (item.edited) Text("Edited " + item.editedTimeLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("edited_time"))
            if (!item.link.isNullOrBlank()) Text("Link: " + item.link, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("item_link"))
            if (!item.attachment.isNullOrBlank()) Text("Attachment: " + item.attachment, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("item_attachment"))
            Spacer(Modifier.height(8.dp))
        }
        if (currentNote != null) {
            item {
                val latest = item.latestReply
                if (latest != null && (latest.text.isNotBlank() || latest.comments.isNotEmpty())) {
                    Text("Your latest reply", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    if (latest.text.isNotBlank()) Text(latest.text, style = MaterialTheme.typography.bodyMedium)
                    latest.comments.forEachIndexed { i, c -> Text((i + 1).toString() + ". On: \"" + c.quote + "\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic); Text("   Comment: " + c.text, style = MaterialTheme.typography.bodySmall) }
                    if (!latest.createdAt.isNullOrBlank()) Text(latest.createdAt, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(8.dp))
                }
                AgentNoteCard(currentNote)
                Spacer(Modifier.height(12.dp))
            }
        }
        item {
            // Selectable body: one read-only text field holding the
            // whole rendered body as an annotated string, so a
            // long-press selection (native handles) is observable
            // here and can become an anchored comment. Passages with
            // pending comments carry a highlight span.
            CompositionLocalProvider(LocalTextToolbar provides annotateToolbar) {
                BasicTextField(value = bodyValue, onValueChange = { bodyValue = it }, readOnly = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface), modifier = Modifier.fillMaxWidth().testTag("item_body"))
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; cm.setPrimaryClip(ClipData.newPlainText("Agent Inbox item", item.body)) }) { Text("Copy text") }
                if (item.canEditBody && !editingBody) OutlinedButton(onClick = { editBodyText = item.body; showingOriginal = false; editingBody = true }, modifier = Modifier.testTag("edit_text_button")) { Text("Edit text") }
                if (item.edited) OutlinedButton(onClick = { showingOriginal = !showingOriginal }, modifier = Modifier.testTag("toggle_original_button")) { Text(if (showingOriginal) "Show current" else "Show original") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.status == ItemStatus.ACTIONED) OutlinedButton(onClick = { vm.action(item.id, "unaction") }) { Text("Unaction") } else OutlinedButton(onClick = { vm.action(item.id, "actioned") }) { Text("Mark actioned") }
                if (item.status == ItemStatus.ACTIONED) OutlinedButton(onClick = { vm.archive(item.id) }) { Text("Archive") }
            }
            if (editingBody) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = editBodyText, onValueChange = { editBodyText = it }, label = { Text("Draft text") }, modifier = Modifier.fillMaxWidth().testTag("edit_body_field"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editingBody = false }, modifier = Modifier.testTag("cancel_edit_button")) { Text("Cancel") }
                    Button(onClick = { vm.editBody(item.id, editBodyText) { editingBody = false } }, modifier = Modifier.testTag("save_edit_button")) { Text("Save edit") }
                }
            }
            if (item.replies.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Text("Replies", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
        if (pastRevisions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                // Folded by default: one row naming the version
                // count; tapping expands the revisions inline
                // below it, tapping again folds them away.
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { historyExpanded = !historyExpanded }.testTag("history_header"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(historyHeaderLabel(pastRevisions.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Icon(if (historyExpanded) Icons.Filled.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = if (historyExpanded) "Collapse history" else "Expand history")
                }
            }
            if (historyExpanded) {
                items(pastRevisions) { rev ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        if (rev.note != null) { AgentNoteCard(rev.note); Spacer(Modifier.height(4.dp)) }
                        ExpandableText(rev.body, MaterialTheme.typography.bodyMedium)
                        if (!rev.revisedAt.isNullOrBlank()) Text(rev.revisedAt.take(16).replace("T", " "), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (pendingComments.isNotEmpty()) {
            item { Spacer(Modifier.height(12.dp)); Text("Comments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            itemsIndexed(pendingComments) { i, c ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("pending_comment_$i")) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Comment " + (i + 1), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        Text("\"" + c.quote + "\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
                        Text(c.text, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editorQuote = c.quote; editorIndex = i; editorText = c.text }) { Text("Edit") }
                            TextButton(onClick = { pendingComments = pendingComments.filterIndexed { j, _ -> j != i } }) { Text("Delete") }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Message to agent", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        Text(formatReplyPreview(item.title, pendingComments, replyText), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("reply_preview"))
                    }
                }
            }
        }
        items(item.replies) { r -> Column(Modifier.padding(vertical = 4.dp)) { if (r.text.isNotBlank()) Text(r.text); r.comments.forEachIndexed { i, c -> Text((i + 1).toString() + ". On: \"" + c.quote + "\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic); Text("   Comment: " + c.text, style = MaterialTheme.typography.bodySmall) }; if (!r.createdAt.isNullOrBlank()) Text(r.createdAt, style = MaterialTheme.typography.labelSmall) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    // Sticky reply bar (Connor's pick, 2026-12-05): the reply
    // input and its actions are pinned below the scrolling list,
    // always reachable without scrolling. The list takes the
    // remaining height via weight, so the bar never covers list
    // content; the Scaffold padding in DetailScreen already
    // insets this column above the navigation bar. imePadding
    // lifts the bar above the soft keyboard when the reply field
    // is focused: edge-to-edge does not resize the window, so
    // without it the keyboard covers the field and Send button.
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp, modifier = Modifier.imePadding().testTag("reply_bar")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("Optional general note", style = MaterialTheme.typography.labelSmall)
            Box(Modifier.fillMaxWidth()) {
                OutlinedTextField(value = replyText, onValueChange = { replyText = it }, label = { Text("Reply") }, modifier = Modifier.fillMaxWidth().testTag("reply_field"))
                // Agent voice button (Connor's settled behaviour,
                // 2026-12-01): RED while recording. Tap starts, tap
                // again stops and sends: the clip goes to the
                // configured dictation endpoint (POST /agent/dictation/
                // transcribe with the configured token returns the
                // transcript text), and the transcript is submitted
                // directly as the reply, moving the item to Replied.
                // It never lands in the reply text box. Long press
                // while recording CANCELS: the audio is discarded and
                // nothing is sent. The button appears only when the
                // dictation settings are filled in (Settings).
                if (voiceEnabled) Box(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(48.dp)
                        .clip(CircleShape)
                        .background(if (recording) Color(0xFFC62828) else MaterialTheme.colorScheme.surfaceVariant)
                        .combinedClickable(
                            onClick = {
                                if (!recording) tapVoice()
                                else {
                                    val f = recorder.stop(); recording = false
                                    if (f != null) { tick(); vm.transcribe(f) { text -> vm.reply(item.id, text, pendingComments); pendingComments = emptyList() } }
                                    else voiceError = "Recording was empty, nothing sent"
                                }
                            },
                            onLongClick = { if (recording) { doubleTick(); recorder.cancel(); recording = false } },
                        )
                        .semantics { contentDescription = if (recording) "Stop Agent voice" else "Agent voice" }
                        .testTag("agent_voice_button"),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, contentDescription = null, tint = if (recording) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (recording) Text("Recording, tap Agent voice to stop, long press to cancel")
            voiceError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("voice_error")) }
            Text("agent", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Button(onClick = { if (canSendReply(replyText, pendingComments)) { vm.reply(item.id, replyText, pendingComments); replyText = ""; pendingComments = emptyList() } }, enabled = canSendReply(replyText, pendingComments), modifier = Modifier.testTag("send_reply_button")) { Text("Send reply") }
        }
    }
    }
    SelectionToolbarMenu(annotateToolbar, overlayOrigin)
    val sheetQuote = editorQuote
    if (sheetQuote != null) {
        // The editor opens with the comment field focused and the
        // keyboard up, so Connor types immediately (brief, 2026-12-02).
        val editorFocus = remember { FocusRequester() }
        LaunchedEffect(sheetQuote) { delay(200); editorFocus.requestFocus() }
        ModalBottomSheet(onDismissRequest = { editorQuote = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(if (editorIndex != null) "Edit comment" else "Add comment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("\"" + quotePreview(sheetQuote) + "\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("comment_editor_quote"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    COMMENT_CHIPS.take(2).forEach { chip -> AssistChip(onClick = { editorText = appendChip(editorText, chip) }, label = { Text(chip) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    COMMENT_CHIPS.drop(2).forEach { chip -> AssistChip(onClick = { editorText = appendChip(editorText, chip) }, label = { Text(chip) }) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = editorText, onValueChange = { editorText = it }, label = { Text("Comment") }, modifier = Modifier.fillMaxWidth().focusRequester(editorFocus).testTag("comment_editor_field"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editorQuote = null }) { Text("Cancel") }
                    Button(onClick = { val c = DraftComment(sheetQuote, editorText.trim()); pendingComments = if (editorIndex != null) pendingComments.mapIndexed { j, old -> if (j == editorIndex) c else old } else pendingComments + c; editorQuote = null }, enabled = editorText.isNotBlank(), modifier = Modifier.testTag("comment_save_button")) { Text(if (editorIndex != null) "Save comment" else "Add") }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    }
}

/** Selection toolbar for the detail body: the stock Copy / Select
 *  all actions plus Add comment, which opens the comment editor
 *  sheet for the current selection without any scrolling (Connor,
 *  2026-12-02). The stock Android text toolbar cannot grow custom
 *  actions, so this implementation keeps the menu state and
 *  [SelectionToolbarMenu] renders it as an overlay card anchored
 *  to the selection rect (which arrives in root coordinates) and
 *  clamped into the overlay, so a selection near the right edge
 *  cannot push the card's last actions off screen. */
private class AnnotateTextToolbar : TextToolbar {
    class Menu(
        val rect: Rect,
        val onCopy: (() -> Unit)?,
        val onPaste: (() -> Unit)?,
        val onCut: (() -> Unit)?,
        val onSelectAll: (() -> Unit)?,
    )

    var menu by mutableStateOf<Menu?>(null)
        private set
    var onAddComment: () -> Unit = {}

    override var status: TextToolbarStatus by mutableStateOf(TextToolbarStatus.Hidden)
        private set

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        menu = Menu(rect, onCopyRequested, onPasteRequested, onCutRequested, onSelectAllRequested)
        status = TextToolbarStatus.Shown
    }

    override fun hide() {
        menu = null
        status = TextToolbarStatus.Hidden
    }
}

/** Where the selection toolbar card lands: the anchor (the
 *  selection's left edge, above or below the selection), clamped
 *  so the whole card stays inside the container. A card larger
 *  than the container pins to the container's origin edge. Pure
 *  math so the unit tests can pin the edge cases. */
internal fun toolbarMenuPlacement(
    anchorX: Int, anchorY: Int,
    menuWidth: Int, menuHeight: Int,
    containerWidth: Int, containerHeight: Int,
): IntOffset {
    val maxX = (containerWidth - menuWidth).coerceAtLeast(0)
    val maxY = (containerHeight - menuHeight).coerceAtLeast(0)
    return IntOffset(anchorX.coerceIn(0, maxX), anchorY.coerceIn(0, maxY))
}

@Composable
private fun SelectionToolbarMenu(toolbar: AnnotateTextToolbar, overlayOrigin: Offset) {
    val menu = toolbar.menu ?: return
    val density = LocalDensity.current
    val gapPx = with(density) { 6.dp.roundToPx() }
    val estHeightPx = with(density) { 52.dp.roundToPx() }
    val anchorX = (menu.rect.left - overlayOrigin.x).toInt()
    val above = (menu.rect.top - overlayOrigin.y).toInt() - estHeightPx - gapPx
    val anchorY = if (above >= 0) above else (menu.rect.bottom - overlayOrigin.y).toInt() + gapPx
    Card(
        modifier = Modifier.layout { measurable, constraints ->
            // The anchor is the selection's left edge, which sits
            // near the right edge of the screen for a selection
            // starting mid-line; placing the measured card there
            // unclamped pushed its last actions off screen
            // (Connor, 2026-12-05). Clamp the placement into the
            // overlay so the whole card stays reachable.
            val placeable = measurable.measure(constraints)
            val spot = toolbarMenuPlacement(anchorX, anchorY, placeable.width, placeable.height, constraints.maxWidth, constraints.maxHeight)
            layout(placeable.width, placeable.height) { placeable.placeRelative(spot.x, spot.y) }
        }.testTag("selection_toolbar"),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (menu.onCopy != null) TextButton(onClick = { menu.onCopy.invoke(); toolbar.hide() }, modifier = Modifier.testTag("selection_copy")) { Text("Copy") }
            if (menu.onCut != null) TextButton(onClick = { menu.onCut.invoke(); toolbar.hide() }, modifier = Modifier.testTag("selection_cut")) { Text("Cut") }
            if (menu.onPaste != null) TextButton(onClick = { menu.onPaste.invoke() }, modifier = Modifier.testTag("selection_paste")) { Text("Paste") }
            if (menu.onSelectAll != null) TextButton(onClick = { menu.onSelectAll.invoke() }, modifier = Modifier.testTag("selection_select_all")) { Text("Select all") }
            TextButton(onClick = { toolbar.onAddComment(); toolbar.hide() }, modifier = Modifier.testTag("selection_add_comment")) { Text("Add comment") }
        }
    }
}

/** The folded History row's label: "History · N versions". */
fun historyHeaderLabel(count: Int): String = "History · $count versions"

/** agent note for one revision: a visually distinct card
 *  labeled as her reply, the note rendered in full. Long notes
 *  collapse to a few lines behind a Show more toggle (the expand
 *  affordance appears only when the text actually overflows). */
@Composable
private fun AgentNoteCard(note: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth().testTag("agent_note")) {
        Column(Modifier.padding(10.dp)) {
            Text("Agent reply", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            ExpandableText(note, MaterialTheme.typography.bodyMedium)
        }
    }
}

private const val COLLAPSED_TEXT_LINES = 6

@Composable
private fun ExpandableText(text: String, style: androidx.compose.ui.text.TextStyle) {
    var expanded by remember(text) { mutableStateOf(false) }
    var overflow by remember(text) { mutableStateOf(false) }
    Text(text, style = style, maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_TEXT_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
    if (overflow) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show more") }
}

@Composable
private fun MarkdownBlock(block: MdBlock) {
    when (block) {
        is MdBlock.Heading -> Text(inline(block.text), style = when (block.level) { 1 -> MaterialTheme.typography.headlineSmall; 2 -> MaterialTheme.typography.titleLarge; else -> MaterialTheme.typography.titleMedium }, modifier = Modifier.padding(vertical = 6.dp))
        is MdBlock.Paragraph -> Text(inline(block.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
        is MdBlock.Bullet -> Text(inline("• " + block.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp))
        is MdBlock.Numbered -> Text(inline(block.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp))
        is MdBlock.Code -> Text(block.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        is MdBlock.Quote -> Text(inline(block.text), fontStyle = FontStyle.Italic, modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp))
        is MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
}

fun inline(text: String): AnnotatedString {
    // Minimal inline formatting: **bold** renders bold, `code` renders
    // monospace, markers are not shown.
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end < 0) { append(text.substring(i)); break }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end < 0) { append(text.substring(i)); break }
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                }
                else -> { append(text[i]); i++ }
            }
        }
    }
}

/** The detail body as one annotated string: markdown blocks joined
 *  by blank lines, inline **bold** / `code` spans kept, headings
 *  sized by span, and every pending comment's exact quote
 *  highlighted. Selection in the read-only field therefore yields
 *  rendered text that matches the quotes comments are anchored to. */
fun buildBodyAnnotated(body: String, comments: List<DraftComment>): AnnotatedString {
    val builder = AnnotatedString.Builder()
    Markdown.parse(body).forEachIndexed { idx, block ->
        if (idx > 0) builder.append("\n\n")
        when (block) {
            is MdBlock.Heading -> builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = when (block.level) { 1 -> 22.sp; 2 -> 20.sp; else -> 18.sp })) { append(inline(block.text)) }
            is MdBlock.Paragraph -> builder.append(inline(block.text))
            is MdBlock.Bullet -> { builder.append("• "); builder.append(inline(block.text)) }
            is MdBlock.Numbered -> builder.append(inline(block.text))
            is MdBlock.Code -> builder.withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(block.text) }
            is MdBlock.Quote -> builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(inline(block.text)) }
            is MdBlock.Rule -> builder.append("---")
        }
    }
    val plain = builder.toAnnotatedString().text
    for (c in comments) {
        if (c.quote.isBlank()) continue
        val start = plain.indexOf(c.quote)
        if (start >= 0) builder.addStyle(SpanStyle(background = Color(0x55FFC107), fontWeight = FontWeight.Bold), start, start + c.quote.length)
    }
    return builder.toAnnotatedString()
}
