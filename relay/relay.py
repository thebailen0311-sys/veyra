#!/usr/bin/env python3
"""Lets Veyra players on the same Minecraft server see each other's icon and emotes.

Run:  python relay.py [port]        (standard library only, nothing is written to disk)
Put it behind a web server with https, then write its address into config/veyra-relay.txt of every client.
Anyone can claim any player id here, so use it for looks only.
"""
import json, re, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ID = re.compile(r"[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
SERVER = re.compile(r"[0-9a-f]{64}")
FRESH, MOST = 8, 20000
seen, lock = {}, threading.Lock()  # (server, id) -> (time, emote)


class Relay(BaseHTTPRequestHandler):
    timeout = 5

    def do_POST(self):
        try:
            size = int(self.headers.get("Content-Length", 0))
            if not 0 < size < 1024:
                return self.send_error(413)
            d = json.loads(self.rfile.read(size))
            server, player, emote = d["server"], d["id"], int(d["emote"])
            if not SERVER.fullmatch(server) or not ID.fullmatch(player) or not -1 <= emote < 64:
                raise ValueError
        except (ValueError, KeyError, TypeError):
            return self.send_error(400)
        now = time.monotonic()
        with lock:
            for k in [k for k, v in seen.items() if now - v[0] > FRESH]:
                del seen[k]
            if len(seen) < MOST or (server, player) in seen:
                seen[server, player] = (now, emote)
            others = [{"id": p, "emote": v[1]} for (s, p), v in seen.items() if s == server and p != player][:500]
        body = json.dumps({"players": others}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8787
    print("Veyra relay on 127.0.0.1:%d" % port)
    ThreadingHTTPServer(("127.0.0.1", port), Relay).serve_forever()
