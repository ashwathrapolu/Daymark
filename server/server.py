#!/usr/bin/env python3
"""Daymark local-first task sync relay. Python 3.9+, standard library only.

Run this server on the Mac. Both clients cache changes and sync to it over LAN.
Traffic is HTTP (not encrypted): use only on a trusted private network.
"""
from __future__ import annotations

import argparse
import json
import os
import secrets
import socket
import sqlite3
import threading
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

DATA_DIR = Path.home() / ".daymark"
CONFIG_PATH = DATA_DIR / "server.json"
DB_PATH = DATA_DIR / "tasks.sqlite3"
KINDS = {"task", "project", "area"}
ALLOWED_FIELDS = {
    "title", "notes", "whenBucket", "startDate", "deadline", "projectId", "areaId",
    "tags", "checklist", "completed", "completedAt", "deleted", "createdAt",
    "sortOrder", "heading", "repeatRule",
}
MAX_BODY = 2 * 1024 * 1024


def now_iso():
    return datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


def get_config(port):
    DATA_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
    try:
        os.chmod(DATA_DIR, 0o700)
    except OSError:
        pass
    if CONFIG_PATH.exists():
        config = json.loads(CONFIG_PATH.read_text())
    else:
        config = {"token": secrets.token_urlsafe(24), "port": port}
    if "token" not in config:
        config["token"] = secrets.token_urlsafe(24)
    config["port"] = port
    CONFIG_PATH.write_text(json.dumps(config, indent=2) + "\n")
    try:
        os.chmod(CONFIG_PATH, 0o600)
    except OSError:
        pass
    return config


class Database:
    def __init__(self, db_path):
        self.db_path = str(db_path)
        self.lock = threading.RLock()
        with self._connect() as db:
            db.execute("CREATE TABLE IF NOT EXISTS items (id TEXT PRIMARY KEY, kind TEXT NOT NULL, payload TEXT NOT NULL, revision INTEGER NOT NULL)")
            db.execute("CREATE TABLE IF NOT EXISTS operations (op_id TEXT PRIMARY KEY, revision INTEGER NOT NULL)")
            db.execute("CREATE TABLE IF NOT EXISTS metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execute("INSERT OR IGNORE INTO metadata (key, value) VALUES ('revision', '0')")

    def _connect(self):
        db = sqlite3.connect(self.db_path, timeout=20)
        db.row_factory = sqlite3.Row
        return db

    def state(self):
        with self.lock, self._connect() as db:
            rev = int(db.execute("SELECT value FROM metadata WHERE key='revision'").fetchone()[0])
            rows = db.execute("SELECT payload FROM items ORDER BY revision ASC").fetchall()
        return {"schemaVersion": 1, "revision": rev, "items": [json.loads(r[0]) for r in rows]}

    def apply(self, operations):
        if not isinstance(operations, list) or len(operations) > 500:
            raise ValueError("ops must be a list of at most 500 operations")
        # Validate everything before opening a write transaction.
        for op in operations:
            if not isinstance(op, dict) or not all(isinstance(op.get(k), str) and 0 < len(op[k]) <= 150 for k in ("op_id", "id", "kind")):
                raise ValueError("each operation requires op_id, id and kind strings")
            if op["kind"] not in KINDS:
                raise ValueError("kind must be task, project or area")
            fields = op.get("fields")
            if not isinstance(fields, dict) or not fields or any(k not in ALLOWED_FIELDS for k in fields):
                raise ValueError("invalid or empty fields patch")
            if "title" in fields and (not isinstance(fields["title"], str) or len(fields["title"]) > 300):
                raise ValueError("title must be a string of at most 300 characters")
            if "checklist" in fields and (not isinstance(fields["checklist"], list) or len(fields["checklist"]) > 300):
                raise ValueError("checklist must be an array of at most 300 entries")
            if "tags" in fields and (not isinstance(fields["tags"], list) or len(fields["tags"]) > 100):
                raise ValueError("tags must be an array of at most 100 entries")
            if any(k in fields and fields[k] is not None and not isinstance(fields[k], str) for k in ("notes", "whenBucket", "startDate", "deadline", "projectId", "areaId", "completedAt", "createdAt", "heading", "repeatRule")):
                raise ValueError("invalid string field")
            if any(k in fields and not isinstance(fields[k], bool) for k in ("completed", "deleted")):
                raise ValueError("invalid boolean field")
        applied = 0
        with self.lock, self._connect() as db:
            db.execute("BEGIN IMMEDIATE")
            rev = int(db.execute("SELECT value FROM metadata WHERE key='revision'").fetchone()[0])
            for op in operations:
                if db.execute("SELECT 1 FROM operations WHERE op_id=?", (op["op_id"],)).fetchone():
                    continue  # idempotent retry
                row = db.execute("SELECT kind, payload FROM items WHERE id=?", (op["id"],)).fetchone()
                if row and row["kind"] != op["kind"]:
                    raise ValueError("cannot change entity kind")
                item = json.loads(row["payload"]) if row else {"id": op["id"], "kind": op["kind"], "createdAt": now_iso()}
                item.update(op["fields"])
                item["id"] = op["id"]
                item["kind"] = op["kind"]
                rev += 1
                item["revision"] = rev
                item["updatedAt"] = now_iso()
                db.execute("INSERT INTO items (id, kind, payload, revision) VALUES (?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET payload=excluded.payload,revision=excluded.revision", (op["id"], op["kind"], json.dumps(item, ensure_ascii=False, separators=(",", ":")), rev))
                db.execute("INSERT INTO operations(op_id, revision) VALUES (?, ?)", (op["op_id"], rev))
                applied += 1
            db.execute("UPDATE metadata SET value=? WHERE key='revision'", (str(rev),))
        return {"ok": True, "revision": rev, "applied": applied}


def lan_ip():
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.connect(("192.0.2.1", 80))
            return sock.getsockname()[0]
    except OSError:
        return "YOUR-MAC-IP"


def make_handler(db, token):
    class Handler(BaseHTTPRequestHandler):
        server_version = "DaymarkSync/0.1"

        def reply(self, status, payload):
            raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def authorize(self):
            supplied = self.headers.get("Authorization", "")
            if not secrets.compare_digest(supplied, "Bearer " + token):
                self.reply(401, {"error": "Invalid sync token"})
                return False
            return True

        def do_GET(self):
            if not self.authorize():
                return
            path = urlsplit(self.path).path
            if path == "/api/state":
                self.reply(200, db.state())
            elif path == "/api/health":
                self.reply(200, {"ok": True, "service": "daymark-sync"})
            else:
                self.reply(404, {"error": "Not found"})

        def do_POST(self):
            if not self.authorize():
                return
            if urlsplit(self.path).path != "/api/ops":
                return self.reply(404, {"error": "Not found"})
            try:
                size = int(self.headers.get("Content-Length", "0"))
                if size < 1 or size > MAX_BODY:
                    return self.reply(413, {"error": "Invalid request size"})
                payload = json.loads(self.rfile.read(size))
                outcome = db.apply(payload.get("ops"))
            except (ValueError, KeyError, TypeError, json.JSONDecodeError) as error:
                return self.reply(400, {"error": str(error)})
            self.reply(200, outcome)

        def log_message(self, format, *args):
            print("%s %s" % (self.address_string(), format % args), flush=True)

    return Handler


def main():
    parser = argparse.ArgumentParser(description="Daymark LAN sync relay")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--host", default="0.0.0.0", help="Use 127.0.0.1 to restrict to this computer")
    parser.add_argument("--db", default=str(DB_PATH))
    args = parser.parse_args()
    config = get_config(args.port)
    db = Database(args.db)
    server = ThreadingHTTPServer((args.host, args.port), make_handler(db, config["token"]))
    print("\nDaymark sync relay is ready")
    print("Mac address:     http://127.0.0.1:%s" % args.port)
    print("Android address: http://%s:%s" % (lan_ip(), args.port))
    print("Sync token:      " + config["token"])
    print("Stored at:       " + str(DB_PATH))
    print("\nKeep this window open. Use only on a trusted private Wi-Fi network.\n", flush=True)
    try:
        server.serve_forever(poll_interval=0.5)
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
