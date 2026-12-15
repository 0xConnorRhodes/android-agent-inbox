# Agent Inbox (Android)

Review inbox client for finished agent work: drafted messages,
documents, and research results an agent files to an inbox server,
which a person then reads, replies to, edits, and marks actioned.
Tracking only: the app never executes the work itself.

The inbox list groups items by status (Ready / Replied / Actioned /
Archived, the last two collapsed). The detail view renders a draft's
markdown, keeps a reply history with the agent's per-revision notes,
and supports three review actions: a typed or voice reply, anchored
comments on selected passages (with a preview of the exact message
the agent receives), and in-place text edits. Replies and comments
move the item to Replied; actioning and archiving are one tap each,
and every actioned item can be archived in one go. Items deep link
via `agentinbox://item/<id>`, and filing or revision notifications
arrive through UnifiedPush with a tap-through to that item.

## Server

The app is a client of an "Agent Inbox" HTTP API. The server is not
part of this repo: you point the app at your own instance.

Wire shape (one item):

```
{id: "item-<hex>", title, kind: Draft|Document|Research, body (markdown),
 link, attachment, source, status: ready|replied|actioned|archived,
 created_at, updated_at, note, revised_at,
 revision_history: [{body, note, revised_at}],
 replies: [{text, timestamp, comments?: [{quote, text}]}]}
```

- `GET items?status=&q=` returns `{"items": [...]}` newest first
  (`q` searches titles and bodies, archived included); `GET items/<id>`
  returns the item directly.
- `POST items/<id>/reply {text?, comments?}` sets status replied: a
  reply is valid with non-empty text OR at least one anchored comment
  `{quote, text}`.
- `POST items/<id>/edit {body}` replaces the draft text in place; the
  original body stays on the item (`original_body`, `edited`,
  `edited_at`).
- `.../actioned`, `.../unaction` (back to replied when the item has
  replies, else ready), and `.../archive` return the item;
  `POST archive-actioned` archives every actioned item and returns
  `{"archived": n}`.
- `POST push/register {device_id, endpoint}` / `POST push/unregister`
  store a UnifiedPush endpoint; the server POSTs a filing or revision
  payload to it when an item changes (`{item_id, title or message,
  event}`; a plain-text body is also accepted, and the tap-through
  target is the `agentinbox://item/<id>` deep link).
- `POST /agent/dictation/transcribe` (multipart `file`, header
  `x-dictation-token`) returns `{"text": ...}` for a voice clip;
  the transcript is submitted directly as the item's reply.

Auth: the server accepts a key it can check however it likes; the app
sends the one configured key under both `x-api-key` and
`x-agent-inbox-token`.

## Settings (nothing is baked in)

No server address, key, or token ships in the build. Everything is
entered in the app's Settings screen and stored on device; secrets
are Keystore-encrypted at rest, and the values survive app updates:

- **API base URL + API key**: required. The inbox list stays hidden
  until both are set.
- **Dictation URL + dictation token**: optional. The voice reply
  button in the reply box appears only when both are set. Recording
  is OGG/Opus via MediaRecorder: tap to record, tap again to stop and
  send, long press while recording to cancel.

Notifications use UnifiedPush (any distributor you have installed;
registering an endpoint ships it to your server via push/register).
If none of the registered endpoints deliver, the server falls back to
whatever channel it has, so exactly one channel delivers per event.

## Voice replies

The detail reply box has a voice button (bottom right, red while
recording). A grant check runs before recording: without the
RECORD_AUDIO permission a tap only launches the request, and
recording starts from the grant callback; a denial shows an error and
starts nothing. A failed recorder start surfaces the raw error and
never enters the recording state, and there is no placeholder file:
stop uploads only a non-empty clip, an empty one is deleted and
reported. Haptics: a long-press tick on record start, a tick when a
recording stops and sends, a double tick when a long press arms the
cancel.

## Building

```
nix-shell --run './gradlew :app:assembleDebug'
nix-shell --run './gradlew :app:testDebugUnitTest'
```

The shell pins JDK 17 and an Android SDK (platform 35, build-tools
35.0.0). `applicationId com.connor.agentinbox`; releases are
debug-signed APKs bumped by the release tooling (version lives in
gitignored `version.properties`).

## E2E

`scripts/android-e2e/agent_inbox/` holds scenario scripts over the
shared `lib.sh` helper library and `backend.py`, an in-memory double
of the inbox API (routes and wire shapes above) plus the stubbed
dictation route. The double requires the seeded synthetic key, and
the scenario setup writes the same value into the app's Settings
(via the debug-only `SettingsTestReceiver`), so a passing scenario
proves the app sends the key the user configured. The base URL is
the emulator host loopback `http://10.0.2.2:8791`; cleartext is
pinned to 10.0.2.2 only (`network_security_config.xml`). Nothing in
the harness touches a real inbox.

## Licence

MIT. See LICENSE.
