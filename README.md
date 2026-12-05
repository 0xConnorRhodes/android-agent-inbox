# Agent Inbox

agent's review inbox for finished non-code work product: drafted
messages, documents, and research results that Connor reviews, replies
to, and marks actioned. Tracking only: no in-app action executes the
work; Connor acts in agent chat.

## API

Client of the Agent Inbox API at inbox.example.com
(`GET/POST /agent/agent-inbox/*`, built in
served by the API backend the user configures).

Wire shape (item_view): `{id: "item-<hex>", title, kind:
Draft|Document|Research, body (markdown), link, attachment, source,
status: ready|replied|actioned|archived, created_at, updated_at,
replies: [{text, timestamp}]}`. List returns `{"items": [...]}`
newest first, with `?status=` and `?q=` (search over titles and
bodies, archived included). Detail returns the item directly.
`POST items/<id>/reply {text?, comments?}` sets status replied: a
reply is valid with non-empty text OR at least one anchored comment
`{quote, text}` (2026-12-02). The detail screen's body is selectable;
selecting a passage offers Add comment, which opens a bottom-sheet
editor (quote, quick chips Rewrite this / Remove this / Shorten
this / Change tone, free text). Pending comments show as numbered
cards with their passages highlighted, a preview shows the exact
message the agent receives (`Comments on draft: "<title>"`, numbered
`On: "<quote>"` / `Comment: <text>` lines, optional `General:`),
and one Send submits the comments plus the optional general reply
as a single reply. A voice reply includes any pending comments.
Replies may come back carrying `comments: [{quote, text}]`, which
the detail history renders in the same numbered format.
`.../actioned`, `.../unaction` (back to replied when the item has
replies, else ready), and `.../archive` return the item;
`POST archive-actioned` archives every actioned item and returns
`{"archived": n}`.

Auth follows the sibling apps: a configured API key on every
request. The real API accepts any one of `x-api-key` (master
service/apiKey, this app's AGENT_INBOX_KEY), `x-agent-inbox-token`,
or `x-extra-auth-header` (service/extraToken, also baked); the app sends all
three headers.

## Voice replies

The detail reply box has a Agent voice button (bottom right of the
reply field, the Notes app pattern). The button goes red while
recording. Tap to record, tap again to stop and send. A long press
while recording cancels: the audio is discarded and nothing is
sent. Recording is OGG/Opus via MediaRecorder. On stop the clip is
transcribed through the shared Groq pipeline behind the Assistant
Proxy the dictation route flow (the dictation module transcribes through
modules/groq_transcribe in-process; that module HTTP endpoint,
`POST /agent/dictation/transcribe` with `x-dictation-token`, the configured
service/dictationToken, is the route that returns the transcript text,
which the dictation route itself delivers onward instead of returning).
The transcript is submitted directly as the item reply, moving the
item to Replied. It never lands in the reply text box.

Permission and failure handling follow the Notes app
voice overlay, the reference implementation. The grant is
checked before recording: without it a tap only launches the
permission request and recording starts from the grant callback;
a denial shows an error and starts nothing. A failed recorder
start surfaces the raw error and never enters the recording
state, and there is no placeholder file: stop uploads only a
non-empty clip, an empty one is deleted and reported instead.
Haptics match Notes: a LongPress tick on record start, a tick
when a recording stops and sends, and a double tick (tick, 70ms,
tick) when a long press arms the cancel.

## Notifications

Filing (created) and revision (updated) notifications are sent
server-side by the API's send_item_notification. The app registers
as a UnifiedPush receiver the common way (AgentInboxPushService,
PushRegistrar on launch) and ships its endpoint to the API's
/push/register route on registration and on every app open; the
API POSTs the item payload to every registered endpoint, and if
none of them deliver it falls back to the shared ntfy topic (whose
click URL is the item's agentinbox:// deep link), so exactly one
channel delivers per event. A delivered message posts a
notification (handleInboxPush, the one message path) whose tap
opens the app on that item. The API persists the latest attempt's
outcome on the item (notification_event / notification_at /
notification_error), so a failed delivery stays visible on a GET
of the item instead of only riding the filing response. The
debug-only PushTestReceiver (src/debug) drives handleInboxPush
with the server's exact payload; the push-notifications e2e
scenario uses it to prove a backgrounded push posts the
notification and a tap opens the item detail.

## E2E builds

`scripts/bin/android-e2e agent_inbox` passes `-Papp.e2e=true`, which
points both backends at the scenario test double on the emulator
host (scripts/android-e2e/agent_inbox/backend.py: the inbox routes
on `/agent/agent-inbox/` and the stubbed transcription route on
`/agent/dictation/transcribe`, both on 10.0.2.2:8791). The double
requires the real configured keys, so a passing scenario proves what the
app sends. Cleartext is pinned to 10.0.2.2 only
(network_security_config.xml).

## Building

Building from a checkout: `the release tooling
agent_inbox` for a release, or the nix shell for a debug build.
