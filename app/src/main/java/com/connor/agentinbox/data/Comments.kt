package com.connor.agentinbox.data

import org.json.JSONArray
import org.json.JSONObject

/** A comment Connor leaves on one selected passage of a draft.
 *  Pending comments live only in the detail screen's state; sent
 *  comments ride on the reply that carries them (Reply.comments)
 *  and in the reply payload as {quote, text}. */
data class DraftComment(val quote: String, val text: String)

/** Quick chips in the comment editor (Connor's approved mockup,
 *  2026-12-02). A chip appends its phrase to the comment text. */
val COMMENT_CHIPS = listOf("Rewrite this", "Remove this", "Shorten this", "Change tone")

fun appendChip(current: String, chip: String): String {
    val phrase = chip.trim().trimEnd('.')
    val t = current.trim()
    if (t.contains(phrase)) return current
    return when {
        t.isEmpty() -> "$phrase."
        t.endsWith(".") || t.endsWith("!") || t.endsWith("?") -> "$t $phrase."
        else -> "$t. $phrase."
    }
}

/** Characters of a quoted passage the comment editor sheet shows.
 *  The stored comment always carries the full quote; the sheet
 *  truncates its display so a long selection cannot push the
 *  chips, field, and actions out of the sheet (the sheet is sized
 *  to its content and never scrolls). */
const val QUOTE_PREVIEW_CHARS = 240

fun quotePreview(quote: String): String =
    if (quote.length <= QUOTE_PREVIEW_CHARS) quote
    else quote.take(QUOTE_PREVIEW_CHARS).trimEnd() + "…"

/** The reply contract: a send is valid with a non-empty general
 *  text OR at least one comment with non-empty quote and text. */
fun canSendReply(text: String, comments: List<DraftComment>): Boolean =
    text.isNotBlank() || comments.any { it.quote.isNotBlank() && it.text.isNotBlank() }

/** The exact message the agent receives for a commented reply (the
 *  format in Connor's approved mockup; the server watcher formats
 *  the wake the same way). */
fun formatCommentsMessage(title: String, comments: List<DraftComment>, generalText: String): String {
    val sb = StringBuilder()
    sb.append("Comments on draft: \"").append(title).append("\"\n")
    comments.forEachIndexed { i, c ->
        sb.append("\n").append(i + 1).append(". On: \"").append(c.quote).append("\"\n")
        sb.append("   Comment: ").append(c.text).append("\n")
    }
    if (generalText.isNotBlank()) sb.append("\nGeneral: ").append(generalText.trim()).append("\n")
    sb.append("\nPlease revise the draft and file the new version in Agent Inbox.")
    return sb.toString()
}

/** What the detail screen's preview panel shows: the commented
 *  format when comments are pending, else the general text itself
 *  (a plain reply's message is its text, as before). */
fun formatReplyPreview(title: String, comments: List<DraftComment>, generalText: String): String =
    if (comments.isEmpty()) generalText.trim() else formatCommentsMessage(title, comments, generalText)

/** The POST /items/<id>/edit payload: {body}. The server keeps the
 *  filed text in original_body and appends the new body to
 *  edit_history; an unchanged body records nothing. */
fun editPayload(body: String): JSONObject = JSONObject().put("body", body)

/** The POST /items/<id>/reply payload: {text?, comments?}. Text is
 *  omitted when blank so a comments-only reply stays valid. */
fun replyPayload(text: String, comments: List<DraftComment>): JSONObject {
    val o = JSONObject()
    if (text.isNotBlank()) o.put("text", text.trim())
    if (comments.isNotEmpty()) {
        val arr = JSONArray()
        for (c in comments) arr.put(JSONObject().put("quote", c.quote).put("text", c.text))
        o.put("comments", arr)
    }
    return o
}
