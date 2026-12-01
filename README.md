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
`POST items/<id>/reply {text}` sets status replied;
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
reply field, the Notes app pattern): tap to record, tap again to
stop. Recording is OGG/Opus via MediaRecorder, transcribed through
the shared Groq dictation pipeline, `POST
/agent/dictation/transcribe` with `x-dictation-token` (sops
service/dictationToken, the shared dictation pattern). The transcript lands
in the reply box for review before sending.

## Notifications

Filing notifications are published server-side to the ntfy topic
(the API's send_filing_notification). The app registers as a
UnifiedPush receiver the common way (AgentInboxPushService,
PushRegistrar on launch): a delivered message posts a notification
whose tap opens the app, on the item when the payload carries an
item id. The real API has no device registration route, so
registration is local, with the distributor only.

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
