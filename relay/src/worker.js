// The relay on Cloudflare: one Durable Object that sleeps while nobody says anything.
import { DurableObject } from "cloudflare:workers";
import { Core, MOST_SOUND } from "./core.js";
import { joined } from "./mojang.js";

export class Relay extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    this.wrapped = new WeakMap();
    const st = ctx.storage;
    this.core = new Core({ get: k => st.get(k), put: (k, v) => st.put(k, v), del: k => st.delete(k), sockets: () => ctx.getWebSockets().map(w => this.wrap(w)), joined });
    this.line = Promise.resolve();
  }

  wrap(ws) {
    let s = this.wrapped.get(ws);
    if (!s) {
      s = { data: ws.deserializeAttachment() ?? {}, save() { ws.serializeAttachment(this.data); }, send: t => ws.send(t), close: () => ws.close(1000) };
      this.wrapped.set(ws, s);
    }
    return s;
  }

  /** One thing after another, so two changes to the same friend list never cross. */
  turn(job) { const p = this.line.then(job); this.line = p.catch(e => console.error(e)); return p; }

  async fetch(q) {
    const path = new URL(q.url).pathname;
    if (q.headers.get("Upgrade") === "websocket") {
      const [a, b] = Object.values(new WebSocketPair());
      this.ctx.acceptWebSocket(b);
      this.core.open(this.wrap(b));
      return new Response(null, { status: 101, webSocket: a });
    }
    const auth = q.headers.get("X-Glasune"), name = path.slice(7);
    if (path.startsWith("/sound/") && q.method === "PUT") {
      if (+(q.headers.get("Content-Length") ?? Infinity) > MOST_SOUND) return new Response(null, { status: 413 });
      const body = new Uint8Array(await q.arrayBuffer());
      return new Response(null, { status: await this.turn(() => this.core.bring(auth, name, body)) });
    }
    if (path.startsWith("/sound/")) {
      const got = await this.core.take(auth, name);
      return new Response(got, { status: got ? 200 : 404 });
    }
    return new Response("Glasune relay");
  }

  async webSocketMessage(ws, text) { await this.core.before(this.wrap(ws), text); return this.turn(() => this.core.message(this.wrap(ws), text)); }
  webSocketClose(ws) { return this.turn(() => this.core.closed(this.wrap(ws))); }
  webSocketError(ws) { return this.turn(() => this.core.closed(this.wrap(ws))); }
}

export default { fetch: (q, env) => env.RELAY.get(env.RELAY.idFromName("one")).fetch(q) };
