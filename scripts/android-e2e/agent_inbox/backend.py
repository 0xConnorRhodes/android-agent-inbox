#!/usr/bin/env python3
"""Local test double of the Agent Inbox API for e2e scenarios.

Implements the exact routes and wire shapes of the real API
(the API server/modules/agent_inbox_api.py +
modules/agent_inbox.py item_view) against in-memory state, plus the
Groq dictation route the voice reply uses, stubbed, and /__ control
endpoints the scenarios seed and inspect through.

Shapes: item = {id: "item-<hex>", title, kind: Draft|Document|Research,
body, link, attachment, source, status: ready|replied|actioned|archived,
created_at, updated_at, replies: [{text, timestamp, comments?:
[{quote, text}]}]}. A reply POST accepts {text?, comments?} and is
valid with non-empty text OR at least one comment with non-empty
quote and text (the 2026-12-02 comments contract). List returns
{"items": [...]}, newest first. archive-actioned returns
{"archived": n}. State rules mirror the real store: the edit route mirrors the
real store edit_body and view() carries the same edit fields as
the real item_view. view() also carries the revision note
fields, mirroring item_view: the item's current `note` and
`revised_at`, plus `revision_history` entries ({body, note,
revised_at}) for past revisions (seeded docs may set them;
absent stays null/empty). Reply sets replied, unaction returns an actioned item to replied when it has
replies else ready, archive only matters from actioned in the app
flow (the store accepts it from any non-archived status).

Auth mirrors the real contract: /agent/agent-inbox/* requires
x-api-key == the seeded synthetic key (the app is configured with
the same value on device, so a passing run proves the app sends the
configured key); the dictation route
requires x-dictation-token == the seeded synthetic token and
returns a fixed transcript. Binds 127.0.0.1:8791; the emulator reaches
it as 10.0.2.2:8791 (the base URL AI_CONFIG writes into the app's
settings).
"""
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

PORT = 8791
MOUNT = "/agent/agent-inbox"
EXPECTED_KEY = None
EXPECTED_DICTATION = None
ITEMS = {}

STUB_TRANSCRIPT = "Stubbed voice reply transcript"


def now():
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


def view(doc):
    return {
        "id": doc["id"], "title": doc["title"], "kind": doc["kind"],
        "body": doc["body"],
        "note": doc.get("note"),
        "revised_at": doc.get("revised_at"),
        "revision_history": [dict(e) for e in doc.get("revision_history") or []],
        "original_body": (doc.get("original_body")
                          if doc.get("original_body") is not None
                          else doc["body"]),
        "edited": bool(doc.get("edited_at")),
        "edited_at": doc.get("edited_at"),
        "edit_history": [dict(e) for e in doc.get("edit_history") or []],
        "link": doc.get("link"),
        "attachment": doc.get("attachment"), "source": doc.get("source"),
        "status": doc["status"], "created_at": doc["created_at"],
        "updated_at": doc["updated_at"],
        "notification_event": doc.get("notification_event"),
        "notification_at": doc.get("notification_at"),
        "notification_error": doc.get("notification_error"),
        "replies": [dict(r) for r in doc.get("replies", [])],
    }


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("backend: " + (fmt % args) + "\n")

    def _send(self, code, payload):
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _authorized(self):
        if EXPECTED_KEY is None:
            self._send(500, {"detail": "backend not seeded; POST /__seed first"})
            return False
        if self.headers.get("x-api-key") != EXPECTED_KEY:
            self._send(401, {"detail": "Invalid agent inbox token"})
            return False
        return True

    def _body(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n <= 0:
            return {}
        raw = self.rfile.read(n)
        try:
            return json.loads(raw.decode())
        except ValueError:
            return {}

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        if path == "/__health":
            self._send(200, {"ok": True})
        elif path == "/__state":
            self._send(200, {"items": [view(d) for d in ITEMS.values()]})
        elif path == MOUNT + "/items":
            if not self._authorized():
                return
            qs = parse_qs(parsed.query)
            status = (qs.get("status") or [None])[0]
            q = (qs.get("q") or [None])[0]
            docs = list(ITEMS.values())
            if status:
                docs = [d for d in docs if d["status"] == status]
            if q:
                needle = q.strip().lower()
                docs = [d for d in docs if needle in d["title"].lower()
                        or needle in d["body"].lower()]
            docs.sort(key=lambda d: (d["created_at"], d["updated_at"], d["id"]),
                      reverse=True)
            self._send(200, {"items": [view(d) for d in docs]})
        elif path.startswith(MOUNT + "/items/"):
            if not self._authorized():
                return
            doc = ITEMS.get(path[len(MOUNT + "/items/"):])
            if doc is None:
                self._send(404, {"detail": "item not found"})
            else:
                self._send(200, view(doc))
        else:
            self._send(404, {"detail": "no such route"})

    def do_POST(self):
        global EXPECTED_KEY, EXPECTED_DICTATION
        path = urlparse(self.path).path
        if path == "/__seed":
            body = self._body()
            EXPECTED_KEY = body.get("key")
            EXPECTED_DICTATION = body.get("dictation_token")
            ITEMS.clear()
            for doc in body.get("items", []):
                ITEMS[doc["id"]] = dict(doc)
            self._send(200, {"ok": True, "count": len(ITEMS)})
            return
        if path == "/agent/dictation/transcribe":
            self._body()  # drain the multipart clip
            if not EXPECTED_DICTATION or \
                    self.headers.get("x-dictation-token") != EXPECTED_DICTATION:
                self._send(401, {"detail": "Invalid dictation token"})
                return
            self._send(200, {"text": STUB_TRANSCRIPT})
            return
        body = self._body()
        if path == MOUNT + "/archive-actioned":
            if not self._authorized():
                return
            n = 0
            for doc in ITEMS.values():
                if doc["status"] == "actioned":
                    doc["status"] = "archived"
                    doc["updated_at"] = now()
                    n += 1
            self._send(200, {"archived": n})
            return
        if path.startswith(MOUNT + "/items/"):
            if not self._authorized():
                return
            rest = path[len(MOUNT + "/items/"):]
            item_id, _, action = rest.rpartition("/")
            doc = ITEMS.get(item_id)
            if doc is None:
                self._send(404, {"detail": "item not found"})
                return
            if action == "reply":
                text = (body.get("text") or "").strip()
                comments = []
                for c in body.get("comments") or []:
                    if not isinstance(c, dict):
                        self._send(400, {"detail": "comment must be an object"})
                        return
                    q = (c.get("quote") or "").strip()
                    t = (c.get("text") or "").strip()
                    if not q or not t:
                        self._send(400, {"detail": "comment needs quote and text"})
                        return
                    comments.append({"quote": q, "text": t})
                if not text and not comments:
                    self._send(400, {"detail": "reply text is required"})
                    return
                if doc["status"] == "archived":
                    self._send(400, {"detail": "cannot reply to an archived item"})
                    return
                reply = {"text": text, "timestamp": now()}
                if comments:
                    reply["comments"] = comments
                doc.setdefault("replies", []).append(reply)
                doc["status"] = "replied"
            elif action == "edit":
                # Mirrors modules/agent_inbox.py edit_body: the body
                # is required, archived items refuse, the filed text
                # survives in original_body, a real change appends
                # to edit_history and stamps edited_at, a no-op
                # records nothing.
                if body.get("body") is None:
                    self._send(400, {"detail": "body is required"})
                    return
                if doc["status"] == "archived":
                    self._send(400, {"detail": "cannot edit an archived item"})
                    return
                if doc.get("original_body") is None:
                    doc["original_body"] = doc["body"]
                if body["body"] != doc["body"]:
                    stamp = now()
                    doc.setdefault("edit_history", []).append(
                        {"body": body["body"], "edited_at": stamp})
                    doc["body"] = body["body"]
                    doc["edited_at"] = stamp
            elif action == "actioned":
                if doc["status"] == "archived":
                    self._send(400, {"detail": "cannot action an archived item"})
                    return
                doc["status"] = "actioned"
            elif action == "unaction":
                if doc["status"] != "actioned":
                    self._send(400, {"detail": "only an actioned item can be unactioned"})
                    return
                doc["status"] = "replied" if doc.get("replies") else "ready"
            elif action == "archive":
                if doc["status"] == "archived":
                    self._send(400, {"detail": "item is already archived"})
                    return
                doc["status"] = "archived"
            else:
                self._send(404, {"detail": "no such route"})
                return
            doc["updated_at"] = now()
            self._send(200, view(doc))
            return
        self._send(404, {"detail": "no such route"})


if __name__ == "__main__":
    srv = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    srv.daemon_threads = True
    print(f"agent-inbox e2e backend on 127.0.0.1:{PORT}", flush=True)
    srv.serve_forever()
