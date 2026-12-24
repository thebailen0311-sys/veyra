// The same relay on your own machine, for tests: node relay/src/local.js [port]. Keeps everything in memory.
import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { pathToFileURL } from "node:url";
import { Core, MOST_SOUND } from "./core.js";
import { joined } from "./mojang.js";

export function serve(port = 8787, ask = joined) {
  const store = new Map(), all = new Set();
  let line = Promise.resolve();
  const turn = job => { const p = line.then(job); line = p.catch(e => console.error(e)); return p; };
  const core = new Core({ get: async k => structuredClone(store.get(k)), put: async (k, v) => { store.set(k, structuredClone(v)); }, del: async k => { store.delete(k); }, sockets: () => [...all], joined: ask });
  const http = createServer(async (q, r) => {
    const auth = q.headers["x-glasune"], name = q.url.slice(7);
    if (q.url.startsWith("/sound/") && q.method === "PUT") {
      const parts = []; let n = 0;
      for await (const c of q) { n += c.length; if (n > MOST_SOUND) { r.writeHead(413).end(); return q.destroy(); } parts.push(c); }
      return r.writeHead(await turn(() => core.bring(auth, name, new Uint8Array(Buffer.concat(parts))))).end();
    }
    if (q.url.startsWith("/sound/")) { const got = await core.take(auth, name); return got ? r.writeHead(200).end(got) : r.writeHead(404).end(); }
    r.end("Glasune relay");
  });
  http.on("upgrade", (q, sock) => {
    sock.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + createHash("sha1").update(q.headers["sec-websocket-key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").digest("base64") + "\r\n\r\n");
    const frame = (op, body) => {
      const n = body.length, head = n < 126 ? Buffer.from([128 | op, n]) : n < 65536 ? Buffer.from([128 | op, 126, n >> 8, n & 255]) : Buffer.concat([Buffer.from([128 | op, 127, 0, 0, 0, 0]), Buffer.from([n >>> 24, n >> 16 & 255, n >> 8 & 255, n & 255])]);
      if (sock.writable) sock.write(Buffer.concat([head, body]));
    };
    const s = { data: {}, save() {}, send: t => frame(1, Buffer.from(t)), close: () => { frame(8, Buffer.alloc(0)); sock.end(); } };
    let buf = Buffer.alloc(0), text = "", gone = false;
    const bye = () => { if (gone) return; gone = true; all.delete(s); turn(() => core.closed(s)); };
    all.add(s); core.open(s);
    sock.on("data", d => {
      buf = Buffer.concat([buf, d]);
      while (buf.length >= 6) {
        let n = buf[1] & 127, at = 2;
        if (n === 126) { if (buf.length < 8) return; n = buf.readUInt16BE(2); at = 4; } else if (n === 127) return sock.destroy();
        if (buf.length < at + 4 + n) return;
        const mask = buf.subarray(at, at + 4), body = Buffer.from(buf.subarray(at + 4, at + 4 + n)), op = buf[0] & 15, end = buf[0] & 128;
        for (let i = 0; i < n; i++) body[i] ^= mask[i & 3];
        buf = buf.subarray(at + 4 + n);
        if (op === 8) return s.close();
        if (op === 9) frame(10, body);
        if (op < 2) { text += body.toString(); if (end) { const t = text; text = ""; core.before(s, t).then(() => turn(() => core.message(s, t))); } }
      }
    });
    sock.on("end", () => sock.end()); sock.on("close", bye); sock.on("error", bye);
  });
  return new Promise(ok => http.listen(port, "127.0.0.1", () => ok({ http, store, stop: () => { for (const s of all) s.close(); http.close(); } })));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = +(process.argv[2] ?? 8787);
  await serve(port); console.log("Glasune relay on ws://127.0.0.1:" + port);
}
