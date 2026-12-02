package com.connor.agentinbox

import com.connor.agentinbox.data.InboxItem
import com.connor.agentinbox.data.InboxSections
import com.connor.agentinbox.data.ItemStatus
import com.connor.agentinbox.data.Markdown
import com.connor.agentinbox.data.MdBlock
import com.connor.agentinbox.data.archiveAllActioned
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
    @Test fun parsesListAndGroups() { val items = InboxItem.parseList(sample); assertEquals(4, items.size); val s = InboxSections.group(items); assertEquals(1, s.readyCount); assertEquals("Draft", s.ready[0].kindLabel); assertEquals(ItemStatus.ARCHIVED, s.archived[0].status); assertEquals(1, items[1].replies.size); assertEquals("2026-12-01T09:30:00Z", items[1].replies[0].createdAt); assertEquals("https://example.com/spec", items[1].link); assertEquals("report.pdf", items[3].attachment) }
    @Test fun parsesDetailWithReplies() { val item = InboxItem.parseDetail("""{"id":"item-9","kind":"Research","title":"R","body":"B","link":null,"attachment":null,"source":null,"status":"ready","created_at":"2026-12-01T00:00:00Z","updated_at":"2026-12-01T00:00:00Z","replies":[{"text":"note","timestamp":"2026-12-01T01:00:00Z"}]}"""); assertEquals("item-9", item.id); assertEquals(1, item.replies.size); assertEquals("2026-12-01T01:00:00Z", item.replies[0].createdAt) }
    @Test fun markdownBlocks() { val blocks = Markdown.parse("# Title\n\nHello world.\n\n- one\n- two\n\n```\ncode\n```"); assertTrue(blocks[0] is MdBlock.Heading); assertTrue(blocks.any { it is MdBlock.Bullet }); assertTrue(blocks.any { it is MdBlock.Code }) }
    @Test fun pushPayloadParsesItemAndEvent() { val (id, title, heading) = com.connor.agentinbox.push.parsePushPayload("{\"item_id\":\"item-abc\",\"title\":\"Draft to Sam\",\"event\":\"updated\"}"); assertEquals("item-abc", id); assertEquals("Draft to Sam", title); assertEquals("Agent Inbox: updated", heading); val created = com.connor.agentinbox.push.parsePushPayload("{\"item_id\":\"item-1\",\"message\":\"New draft\",\"event\":\"created\"}"); assertEquals("item-1", created.first); assertEquals("Agent Inbox", created.third); val plain = com.connor.agentinbox.push.parsePushPayload("Plain title"); assertEquals(null, plain.first); assertEquals("Plain title", plain.second) }
    @Test fun archiveAllCollectsIds() { val done = archiveAllActioned(listOf("a", "b"), { }, { }); assertEquals(listOf("a", "b"), done) }
}
