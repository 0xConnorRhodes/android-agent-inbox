# agent_inbox (Android, Kotlin)

Review inbox client for finished agent work: drafts, documents, and
research an agent files to an inbox server, reviewed on the phone
(reply, anchored comments, in-place edits, action/archive) with
UnifiedPush notifications and `agentinbox://item/<id>` deep links.
`applicationId com.connor.agentinbox` (on-device identity; it must
never change, or installs stop being updates).

## Layout

```
app/src/main/java/com/connor/agentinbox/
  data/                # InboxApi (the inbox + dictation HTTP client),
                       # InboxItem/parse, Comments (anchored comments +
                       # the exact message format), Markdown renderer,
                       # InboxRepository (state flows + disk cache),
                       # SettingsStore (on-device server settings;
                       # secrets Keystore-encrypted via KeystoreCipher)
  push/                # AgentInboxPushService (UnifiedPush receiver,
                       # the one notification path), PushRegistrar
  ui/                  # Compose screens: inbox list (status sections,
                       # fold state), detail (markdown, history, reply
                       # bar with voice), SettingsScreen
app/src/debug/         # debug-only e2e hooks: PushTestReceiver (drives
                       # the notification path with the server's exact
                       # payload) and SettingsTestReceiver (writes the
                       # server settings for a scenario)
app/src/test/          # JVM unit tests (Robolectric where framework
                       # bits are needed)
scripts/android-e2e/   # e2e scenarios + lib.sh (the shared helper
                       # library) + backend.py (in-memory API double);
                       # fixtures are fully local and synthetic
scripts/bin/run-checks # the push gate: a thin pointer to the central
                       # check suite
```

## Invariants worth keeping

- `applicationId com.connor.agentinbox` and the signing key are the
  install identity: changing either turns every update into a fresh
  install and wipes on-device data.
- The build bakes no server settings. The API base URL + key and the
  dictation endpoint + token are user-entered in Settings (secrets
  Keystore-encrypted); anything that needs a server must follow that
  pattern, not add a BuildConfig field.
- The inbox list stays hidden until the API settings are filled in,
  and the voice button until the dictation settings are; keep those
  gates when touching Settings or the list.
- The e2e harness never touches a real inbox: backend.py is an
  in-memory double on 127.0.0.1:8791 (the emulator reaches it as
  10.0.2.2), seeded with synthetic keys the scenario writes into the
  app's settings via SettingsTestReceiver. Cleartext to 10.0.2.2
  only (network_security_config.xml). A scenario that reaches any
  real server is a bug.
- One notification path: handleInboxPush. A distributor delivery and
  the debug PushTestReceiver both feed it; don't add a second path
  that posts notifications directly.

## Working on it

```
nix-shell --run './gradlew :app:assembleDebug'
nix-shell --run './gradlew :app:testDebugUnitTest'   # the JVM suite
scripts/bin/run-checks                               # the push gate (full check on demand)
```

Version lives in gitignored version.properties (read at configure
time); releases bump it through the estate's release tooling, which
also commits the changelog.org entry.

Changelog: changelog.org, newest first, one entry per shipped change.
