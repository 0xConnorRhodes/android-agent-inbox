package com.connor.agentinbox.data

import org.json.JSONArray
import org.json.JSONObject

enum class ItemStatus(val key: String) {
    READY("ready"), REPLIED("replied"), ACTIONED("actioned"), ARCHIVED("archived");
    companion object {
        fun from(raw: String?): ItemStatus = when (raw?.lowercase()?.trim()) {
            "replied" -> REPLIED
            "actioned", "done", "reviewed" -> ACTIONED
            "archived", "archive" -> ARCHIVED
            else -> READY
        }
    }
}

data class Reply(val id: String, val text: String, val createdAt: String?, val author: String?, val comments: List<DraftComment> = emptyList())

/** One past revision of the item from the server's
 *  revision_history: the body as it stood after that revision,
 *  agent note for it when she supplied one, and when the
 *  revision landed. Notes are newer than history itself, so a
 *  missing note stays null. */
data class Revision(val body: String, val note: String?, val revisedAt: String?)

data class InboxItem(
    val id: String, val kind: String, val title: String, val body: String,
    val snippet: String, val status: ItemStatus, val createdAt: String?,
    val replies: List<Reply> = emptyList(),
    // Real API shape (modules/agent_inbox.py item_view): optional
    // deliverable references, either may be null.
    val link: String? = null,
    val attachment: String? = null,
    val source: String? = null,
    // Edit state (item_view): original_body is always on the wire
    // (the filed text; the server falls back to body when no edit
    // ever happened), edited/edited_at mark Connor's own edits.
    val originalBody: String = body,
    val edited: Boolean = false,
    val editedAt: String? = null,
    // agent note for the current revision (item_view `note`):
    // her concise message about what she did, shown above the body
    // on the detail screen and previewed in the list. Null on items
    // filed or revised before notes existed.
    val note: String? = null,
    // When the current revision landed (item_view `revised_at`).
    val revisedAt: String? = null,
    // Past revisions from item_view revision_history, in filing
    // order (oldest first); empty on items never revised. This is
    // distinct from edit_history, which holds Connor's own body
    // edits and resets on every agent revision.
    val history: List<Revision> = emptyList(),
) {
    val kindLabel: String get() = when (kind.lowercase().trim()) {
        "draft" -> "Draft"; "document", "doc" -> "Document"; "research" -> "Research"
        else -> kind.replaceFirstChar { it.uppercase() }.ifBlank { "Draft" }
    }
    val timeLabel: String get() = createdAt?.take(16)?.replace("T", " ") ?: ""
    val editedTimeLabel: String get() = editedAt?.take(16)?.replace("T", " ") ?: ""
    /** The web app's rule: Edit text is offered for every status
     *  except archived (the API refuses archived edits too). */
    val canEditBody: Boolean get() = status != ItemStatus.ARCHIVED
    /** The body the detail screen renders: the preserved original
     *  while Show original is toggled on (edited items only), else
     *  the current body. */
    fun displayBody(showingOriginal: Boolean): String =
        if (showingOriginal && edited) originalBody else body
    /** The latest reply Connor sent, the one the current revision
     *  answers; null when he has not replied yet. */
    val latestReply: Reply? get() = replies.lastOrNull()
    /** Past revisions for the History section, newest first.
     *  revision_history holds past revisions only, so nothing here
     *  repeats the current body. */
    fun pastRevisions(): List<Revision> = history.asReversed()
    /** One-line list preview of the current note, or null. */
    val notePreview: String? get() = note?.replace("\n", " ")?.takeIf { it.isNotBlank() }
    companion object {
        fun parse(o: JSONObject): InboxItem {
            val body = o.optString("body", o.optString("text", ""))
            val snippetRaw = o.optString("snippet", "")
            return InboxItem(
                id = o.optString("id", o.optString("_id", "")),
                kind = o.optString("kind", "draft"),
                title = o.optString("title", "(untitled)"),
                body = body,
                snippet = snippetRaw.ifBlank { body.replace("\n", " ").take(120) },
                status = ItemStatus.from(o.optString("status", "")),
                createdAt = listOf("created_at", "filed_at", "createdAt", "time", "updated_at").map { o.optString(it, "") }.firstOrNull { it.isNotEmpty() && it != "null" },
                replies = parseReplies(o.optJSONArray("replies")),
                originalBody = o.optString("original_body", "").takeIf { it.isNotEmpty() && it != "null" } ?: body,
                edited = o.optBoolean("edited", false),
                editedAt = o.optString("edited_at", "").takeIf { it.isNotEmpty() && it != "null" },
                note = o.optString("note", "").takeIf { it.isNotEmpty() && it != "null" },
                revisedAt = o.optString("revised_at", "").takeIf { it.isNotEmpty() && it != "null" },
                history = parseHistory(o.optJSONArray("revision_history")),
                link = o.optString("link", "").takeIf { it.isNotEmpty() && it != "null" },
                attachment = o.optString("attachment", "").takeIf { it.isNotEmpty() && it != "null" },
                source = o.optString("source", "").takeIf { it.isNotEmpty() && it != "null" },
            )
        }
        fun parseReplies(arr: JSONArray?): List<Reply> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val r = arr.optJSONObject(i) ?: return@mapNotNull null
                // Real API replies are {text, timestamp}; a reply
                // sent with anchored comments also carries
                // comments: [{quote, text}] (2026-12-02 contract).
                Reply(r.optString("id", "r$i"), r.optString("text", r.optString("body", "")), listOf("timestamp", "created_at", "createdAt", "time").map { r.optString(it, "") }.firstOrNull { it.isNotEmpty() && it != "null" }, r.optString("author", "").takeIf { it.isNotEmpty() && it != "null" }, parseComments(r.optJSONArray("comments")))
            }
        }
        fun parseComments(arr: JSONArray?): List<DraftComment> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { j ->
                val co = arr.optJSONObject(j) ?: return@mapNotNull null
                val q = co.optString("quote", "")
                val t = co.optString("text", "")
                if (q.isBlank() && t.isBlank()) null else DraftComment(q, t)
            }
        }
        fun parseHistory(arr: JSONArray?): List<Revision> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val e = arr.optJSONObject(i) ?: return@mapNotNull null
                Revision(
                    e.optString("body", ""),
                    e.optString("note", "").takeIf { it.isNotEmpty() && it != "null" },
                    e.optString("revised_at", "").takeIf { it.isNotEmpty() && it != "null" },
                )
            }
        }
        fun parseList(json: String): List<InboxItem> {
            val trimmed = json.trim()
            val arr: JSONArray = if (trimmed.startsWith("[")) JSONArray(trimmed) else { val o = JSONObject(trimmed); o.optJSONArray("items") ?: o.optJSONArray("results") ?: JSONArray() }
            return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parse(it) } }
        }
        fun parseDetail(json: String): InboxItem {
            val o = JSONObject(json.trim())
            val inner = o.optJSONObject("item") ?: o
            val item = parse(inner)
            val replies = parseReplies(o.optJSONArray("replies"))
            return if (replies.isNotEmpty() && item.replies.isEmpty()) item.copy(replies = replies) else item
        }
    }
}

data class InboxSections(val ready: List<InboxItem>, val replied: List<InboxItem>, val actioned: List<InboxItem>, val archived: List<InboxItem>) {
    companion object {
        fun group(items: List<InboxItem>): InboxSections = InboxSections(items.filter { it.status == ItemStatus.READY }, items.filter { it.status == ItemStatus.REPLIED }, items.filter { it.status == ItemStatus.ACTIONED }, items.filter { it.status == ItemStatus.ARCHIVED })
    }
}

fun archiveAllActioned(ids: List<String>, archive: (String) -> Unit, onError: (String) -> Unit): List<String> {
    val done = mutableListOf<String>()
    for (id in ids) { try { archive(id); done.add(id) } catch (e: Exception) { onError(e.message ?: e.toString()) } }
    return done
}
