package com.connor.agentinbox

import com.connor.agentinbox.data.InboxItem
import com.connor.agentinbox.data.InboxSections
import com.connor.agentinbox.data.ItemStatus
import com.connor.agentinbox.data.Markdown
import com.connor.agentinbox.data.MdBlock
import com.connor.agentinbox.data.DraftComment
import com.connor.agentinbox.data.appendChip
import com.connor.agentinbox.data.archiveAllActioned
import com.connor.agentinbox.data.canSendReply
import com.connor.agentinbox.data.formatCommentsMessage
import com.connor.agentinbox.data.formatReplyPreview
import com.connor.agentinbox.data.quotePreview
import com.connor.agentinbox.data.replyPayload
import com.connor.agentinbox.data.editPayload
import androidx.compose.ui.unit.IntOffset
import com.connor.agentinbox.ui.toolbarMenuPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AgentInboxTest {
    // Real API shape (modules/agent_inbox.py item_view): id is
    // item-<hex>, kind is capitalized, replies are {text, timestamp},
    // link/attachment/source may be null.
    private val sample = """{"items":[
      {"id":"item-1","kind":"Draft","title":"Draft for Dana","body":"# Hi\n\nBody **bold** text.","link":null,"attachment":null,"source":null,"status":"ready","created_at":"2026-12-01T10:00:00Z","updated_at":"2026-12-01T10:00:00Z","replies":[]},
      {"id":"item-2","kind":"Document","title":"Spec","body":"Doc body","link":"https://example.com/spec","attachment":null,"source":null,"status":"replied","created_at":"2026-12-01T09:00:00Z","updated_at":"2026-12-01T09:30:00Z","replies":[{"text":"Looks good","timestamp":"2026-12-01T09:30:00Z"}]},
      {"id":"item-3","kind":"Research","title":"Old research","body":"Archived body text","link":null,"attachment":null,"source":null,"status":"archived","created_at":"2026-11-30T09:00:00Z","updated_at":"2026-11-30T09:00:00Z","replies":[]},
      {"id":"item-4","kind":"Draft","title":"Done draft","body":"x","link":null,"attachment":"report.pdf","source":null,"status":"actioned","created_at":"2026-12-01T08:00:00Z","updated_at":"2026-12-01T08:00:00Z","replies":[]}]}"""
    @Test fun parsesListAndGroups() { val items = InboxItem.parseList(sample); assertEquals(4, items.size); val s = InboxSections.group(items); assertEquals(1, s.ready.size); assertEquals("Draft", s.ready[0].kindLabel); assertEquals(ItemStatus.ARCHIVED, s.archived[0].status); assertEquals(1, items[1].replies.size); assertEquals("2026-12-01T09:30:00Z", items[1].replies[0].createdAt); assertEquals("https://example.com/spec", items[1].link); assertEquals("report.pdf", items[3].attachment) }
    @Test fun parsesDetailWithReplies() { val item = InboxItem.parseDetail("""{"id":"item-9","kind":"Research","title":"R","body":"B","link":null,"attachment":null,"source":null,"status":"ready","created_at":"2026-12-01T00:00:00Z","updated_at":"2026-12-01T00:00:00Z","replies":[{"text":"note","timestamp":"2026-12-01T01:00:00Z"}]}"""); assertEquals("item-9", item.id); assertEquals(1, item.replies.size); assertEquals("2026-12-01T01:00:00Z", item.replies[0].createdAt) }
    @Test fun markdownBlocks() { val blocks = Markdown.parse("# Title\n\nHello world.\n\n- one\n- two\n\n```\ncode\n```"); assertTrue(blocks[0] is MdBlock.Heading); assertTrue(blocks.any { it is MdBlock.Bullet }); assertTrue(blocks.any { it is MdBlock.Code }) }
    @Test fun pushPayloadParsesItemAndEvent() { val (id, title, heading) = com.connor.agentinbox.push.parsePushPayload("{\"item_id\":\"item-abc\",\"title\":\"Draft to Sam\",\"event\":\"updated\"}"); assertEquals("item-abc", id); assertEquals("Draft to Sam", title); assertEquals("Agent Inbox: updated", heading); val created = com.connor.agentinbox.push.parsePushPayload("{\"item_id\":\"item-1\",\"message\":\"New draft\",\"event\":\"created\"}"); assertEquals("item-1", created.first); assertEquals("Agent Inbox", created.third); val plain = com.connor.agentinbox.push.parsePushPayload("Plain title"); assertEquals(null, plain.first); assertEquals("Plain title", plain.second) }
    @Test fun postedNotificationTapOpensItem() { val ctx = org.robolectric.RuntimeEnvironment.getApplication(); com.connor.agentinbox.push.postNotification(ctx, "item-77", "Draft to Sam", "Agent Inbox: updated"); val nm = ctx.getSystemService(android.app.NotificationManager::class.java); val shadow = org.robolectric.Shadows.shadowOf(nm); assertEquals(1, shadow.allNotifications.size); val n = shadow.getNotification("item-77".hashCode()); assertTrue(n != null); assertEquals("Agent Inbox: updated", n!!.extras.getCharSequence("android.title")?.toString()); assertEquals("Draft to Sam", n.extras.getCharSequence("android.text")?.toString()); val saved = org.robolectric.Shadows.shadowOf(n.contentIntent).getSavedIntent(); assertEquals("item-77", saved.getStringExtra(MainActivity.EXTRA_ITEM_ID)); assertEquals(MainActivity::class.java.name, saved.component?.className) }
    @Test fun parsesReplyComments() { val item = InboxItem.parseDetail("""{"id":"item-10","kind":"Draft","title":"D","body":"B","status":"replied","created_at":"2026-12-02T00:00:00Z","replies":[{"text":"","timestamp":"2026-12-02T01:00:00Z","comments":[{"quote":"the middle passage","text":"Rewrite this."},{"quote":"last line","text":"Remove this."}]}]}"""); assertEquals(1, item.replies.size); assertEquals(2, item.replies[0].comments.size); assertEquals("the middle passage", item.replies[0].comments[0].quote); assertEquals("Remove this.", item.replies[0].comments[1].text); val plain = InboxItem.parseDetail("""{"id":"item-11","kind":"Draft","title":"D","body":"B","status":"replied","replies":[{"text":"hi","timestamp":"2026-12-02T01:00:00Z"}]}"""); assertTrue(plain.replies[0].comments.isEmpty()) }
    @Test fun commentsMessageFormatIsExact() { val comments = listOf(DraftComment("passage one", "Rewrite this."), DraftComment("passage two", "Remove this.")); val expected = "Comments on draft: \"My title\"\n\n1. On: \"passage one\"\n   Comment: Rewrite this.\n\n2. On: \"passage two\"\n   Comment: Remove this.\n\nGeneral: Overall note.\n\nPlease revise the draft and file the new version in Agent Inbox."; assertEquals(expected, formatCommentsMessage("My title", comments, "Overall note.")); val noGeneral = formatCommentsMessage("My title", comments, ""); assertTrue(!noGeneral.contains("General:")); assertEquals("plain text", formatReplyPreview("My title", emptyList(), "  plain text  ")); assertEquals(expected, formatReplyPreview("My title", comments, "Overall note.")) }
    @Test fun chipAppendsPhraseOnce() { assertEquals("Rewrite this.", appendChip("", "Rewrite this")); assertEquals("Fix the ending. Rewrite this.", appendChip("Fix the ending", "Rewrite this")); assertEquals("Fix the ending. Rewrite this.", appendChip("Fix the ending. Rewrite this.", "Rewrite this")); assertEquals("Shorten this.", appendChip("", "Shorten this.")) }
    @Test fun sendValidationFollowsContract() { assertTrue(!canSendReply("", emptyList())); assertTrue(!canSendReply("  ", listOf(DraftComment("", "x")))); assertTrue(canSendReply("hello", emptyList())); assertTrue(canSendReply("", listOf(DraftComment("q", "t")))) }
    @Test fun replyPayloadShape() { val commentsOnly = replyPayload("", listOf(DraftComment("q1", "t1"))); assertTrue(!commentsOnly.has("text")); assertEquals(1, commentsOnly.getJSONArray("comments").length()); assertEquals("q1", commentsOnly.getJSONArray("comments").getJSONObject(0).getString("quote")); val both = replyPayload(" general ", listOf(DraftComment("q", "t"))); assertEquals("general", both.getString("text")); assertEquals(1, both.getJSONArray("comments").length()); val plain = replyPayload("hi", emptyList()); assertEquals("hi", plain.getString("text")); assertTrue(!plain.has("comments")) }
    @Test fun quotePreviewTruncatesLongQuotes() { val short = "short passage"; assertEquals(short, quotePreview(short)); val exact = "x".repeat(240); assertEquals(exact, quotePreview(exact)); val preview = quotePreview("x".repeat(300)); assertEquals(241, preview.length); assertTrue(preview.endsWith("…")); assertEquals("x".repeat(240), preview.dropLast(1)) }
    @Test fun archiveAllCollectsIds() { val done = archiveAllActioned(listOf("a", "b"), { }, { }); assertEquals(listOf("a", "b"), done) }
    @Test fun parsesEditFields() { val edited = InboxItem.parseDetail("""{"id":"item-20","kind":"Draft","title":"D","body":"Current text","original_body":"Filed text","edited":true,"edited_at":"2026-12-04T10:00:00Z","status":"ready","replies":[]}"""); assertEquals("Filed text", edited.originalBody); assertTrue(edited.edited); assertEquals("2026-12-04T10:00:00Z", edited.editedAt); assertEquals("2026-12-04 10:00", edited.editedTimeLabel); val legacy = InboxItem.parseDetail("""{"id":"item-21","kind":"Draft","title":"D","body":"Only text","status":"ready","replies":[]}"""); assertTrue(!legacy.edited); assertEquals(null, legacy.editedAt); assertEquals("Only text", legacy.originalBody) }
    @Test fun editVisibilityByStatus() { val template = """{"id":"i","kind":"Draft","title":"D","body":"B","status":"STATUS","replies":[]}"""; val cases = listOf("ready" to true, "replied" to true, "actioned" to true, "archived" to false); for ((status, expected) in cases) { val item = InboxItem.parseDetail(template.replace("STATUS", status)); assertEquals(expected, item.canEditBody) } }
    @Test fun displayBodySwitchesToOriginalOnlyWhenEdited() { val edited = InboxItem.parseDetail("""{"id":"i","kind":"Draft","title":"D","body":"New","original_body":"Old","edited":true,"edited_at":"2026-12-04T10:00:00Z","status":"ready","replies":[]}"""); assertEquals("Old", edited.displayBody(true)); assertEquals("New", edited.displayBody(false)); val plain = InboxItem.parseDetail("""{"id":"i","kind":"Draft","title":"D","body":"Same","status":"ready","replies":[]}"""); assertEquals("Same", plain.displayBody(true)); assertEquals("Same", plain.displayBody(false)) }
    @Test fun editPayloadShape() { val payload = editPayload("replacement body"); assertEquals("replacement body", payload.getString("body")); assertEquals(1, payload.length()) }
    // Agent reply note (2026-12-05 contract): item_view carries
    // `note` and `revised_at` for the current revision, plus
    // `revision_history`: [{body, note, revised_at}] in filing
    // order for past revisions. (edit_history is Connor's own body
    // edits and never carries notes.) Older items may lack all
    // three keys and must parse as today.
    private val notedDetail = """{"id":"item-30","kind":"Draft","title":"D","body":"New version","note":"Shortened the draft and cut the second item.","revised_at":"2026-12-05T08:00:00Z","status":"ready","created_at":"2026-12-05T08:00:00Z","replies":[{"text":"Please shorten it","timestamp":"2026-12-05T07:00:00Z"}],"revision_history":[{"body":"First version","note":"Filed the first pass.","revised_at":"2026-12-04T09:00:00Z"},{"body":"Middle version","note":null,"revised_at":"2026-12-04T12:00:00Z"}]}"""
    @Test fun parsesNoteAndHistory() { val item = InboxItem.parseDetail(notedDetail); assertEquals("Shortened the draft and cut the second item.", item.note); assertEquals("Shortened the draft and cut the second item.", item.notePreview); assertEquals("2026-12-05T08:00:00Z", item.revisedAt); assertEquals(2, item.history.size); assertEquals("First version", item.history[0].body); assertEquals("Filed the first pass.", item.history[0].note); assertEquals("2026-12-04T09:00:00Z", item.history[0].revisedAt); assertEquals(null, item.history[1].note); assertEquals("Please shorten it", item.latestReply?.text) }
    @Test fun pastRevisionsAreNewestFirst() { val item = InboxItem.parseDetail(notedDetail); val past = item.pastRevisions(); assertEquals(2, past.size); assertEquals("Middle version", past[0].body); assertEquals(null, past[0].note); assertEquals("First version", past[1].body); assertEquals("Filed the first pass.", past[1].note) }
    @Test fun itemWithoutNoteParsesAsToday() { val plain = InboxItem.parseDetail("""{"id":"item-31","kind":"Draft","title":"D","body":"Only text","status":"ready","replies":[]}"""); assertEquals(null, plain.note); assertEquals(null, plain.notePreview); assertEquals(null, plain.revisedAt); assertTrue(plain.history.isEmpty()); assertTrue(plain.pastRevisions().isEmpty()); assertEquals(null, plain.latestReply); val explicitNull = InboxItem.parseDetail("""{"id":"item-32","kind":"Draft","title":"D","body":"B","note":null,"revised_at":null,"revision_history":null,"status":"ready","replies":[]}"""); assertEquals(null, explicitNull.note); assertEquals(null, explicitNull.revisedAt); assertTrue(explicitNull.history.isEmpty()) }
    @Test fun notePreviewFlattensNewlines() { val item = InboxItem.parseDetail("""{"id":"item-33","kind":"Draft","title":"D","body":"B","note":"Line one\nLine two","status":"ready","replies":[]}"""); assertEquals("Line one Line two", item.notePreview) }
    // Selection toolbar placement (2026-12-05): the card anchors at
    // the selection's left edge and must clamp into the overlay, or
    // a selection starting mid-line pushes Add comment off screen.
    @Test fun toolbarPlacementKeepsAnchorWhenItFits() { assertEquals(IntOffset(100, 200), toolbarMenuPlacement(100, 200, 400, 60, 1080, 2400)) }
    @Test fun toolbarPlacementClampsToRightEdge() { assertEquals(IntOffset(680, 200), toolbarMenuPlacement(950, 200, 400, 60, 1080, 2400)) }
    @Test fun toolbarPlacementClampsNegativeAndBottom() { assertEquals(IntOffset(0, 2340), toolbarMenuPlacement(-5, 2390, 400, 60, 1080, 2400)) }
    @Test fun toolbarPlacementPinsOversizedCardToOrigin() { assertEquals(IntOffset(0, 0), toolbarMenuPlacement(300, 300, 2000, 3000, 1080, 2400)) }
    // Folded history (2026-12-05): the collapsed History row is
    // labeled from the past-revision count the detail screen folds.
    @Test fun historyHeaderLabelCountsPastRevisions() { val item = InboxItem.parseDetail(notedDetail); assertEquals(2, item.pastRevisions().size); assertEquals("History · 2 versions", com.connor.agentinbox.ui.historyHeaderLabel(item.pastRevisions().size)); assertEquals("History · 6 versions", com.connor.agentinbox.ui.historyHeaderLabel(6)) }
}
