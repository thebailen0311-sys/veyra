// What the Glasune relay does, whatever it runs on: who is who, friends, messages, who is where, emotes and their sounds.
// A host gives it: get(key), put(key, value), del(key), sockets() -> [{data, save(), send(text), close()}], joined(name, nonce).
import { createHash, randomBytes } from "node:crypto";

const NAME = /^[A-Za-z0-9_]{1,16}$/, ID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/, KEY = /^[0-9a-f]{64}$/, SOUND = /^[0-9a-f]{40}$/, ROOM = /^[0-9a-f]{64}$/;
export const MOST_SOUND = 2 << 20;
const PIECE = 100000, FRIENDS = 200, KEPT = 60, SOUNDS = 16, STORE = 1 << 30, ASLEEP = 90 * 864e5;
const sha = (x, how = "sha256") => createHash(how).update(x).digest("hex");

/** The id a server without accounts gives a name. */
export function offline(name) {
  const b = createHash("md5").update("OfflinePlayer:" + name).digest();
  b[6] = b[6] & 15 | 48; b[8] = b[8] & 63 | 128;
  return b.toString("hex").replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, "$1-$2-$3-$4-$5");
}

export class Core {
  constructor(host) { this.host = host; this.pace = new WeakMap(); }

  open(s) { s.data = { nonce: randomBytes(16).toString("hex") }; s.save(); this.tell(s, { t: "nonce", n: s.data.nonce }); }

  tell(s, m) { try { s.send(JSON.stringify(m)); } catch { /* it is already gone */ } }

  of(id) { return this.host.sockets().filter(s => s.data?.id === id); }

  async user(id) { return await this.host.get("u:" + id); }

  async ties(id) { return await this.host.get("f:" + id) ?? { friends: [], in: [], out: [] }; }

  seen(s) { const d = s.data; return { as: d.as, name: d.name, e: d.e ?? -1, w: d.w ?? "", sounds: d.sounds ?? {} }; }

  async about(id) {
    const u = await this.user(id), s = this.of(id).find(x => x.data.server) ?? this.of(id)[0];
    return { id, name: u?.name ?? "?", ok: !!u?.real, on: !!s, server: s?.data.server ?? "", seen: u?.seen ?? 0 };
  }

  /** At most 40 messages in ten seconds. */
  tooFast(s) {
    const now = Date.now(), p = this.pace.get(s) ?? { at: now, n: 0 };
    if (now - p.at > 10000) { p.at = now; p.n = 0; }
    p.n++; this.pace.set(s, p);
    return p.n > 40;
  }

  async message(s, text) {
    if (typeof text !== "string" || text.length > 4000) return s.close();
    if (text === "ping") return s.send("pong");
    if (this.tooFast(s)) return this.tell(s, { t: "error", why: "Too fast" });
    let m;
    try { m = JSON.parse(text); } catch { return s.close(); }
    if (m === null || typeof m !== "object") return s.close();
    if (m.t === "hello") return this.hello(s, m);
    if (!s.data?.id) return s.close();
    const act = { at: this.at, emote: this.emote, wear: this.wear, sounds: this.mine, add: this.add, accept: this.accept, remove: this.remove, say: this.say, history: this.history }[m.t];
    if (act) await act.call(this, s, m);
  }

  // ---- who is who ----

  /** Asks Mojang about a real account before the message waits its turn, so a slow answer holds up nobody else. */
  async before(s, text) {
    if (s.data?.id || s.asked || typeof text !== "string" || !text.includes('"hello"')) return;
    let m;
    try { m = JSON.parse(text); } catch { return; }
    if (!NAME.test(m?.name) || !ID.test(m?.id) || !KEY.test(m?.key) || m.id[14] !== "4") return;
    s.asked = true;
    const had = await this.user(m.id);
    if (!had?.real || had.key !== sha(m.key) || had.name !== m.name) s.said = { id: await this.host.joined(m.name, s.data.nonce) };
  }

  async hello(s, m) {
    if (s.data.id || !NAME.test(m.name) || !ID.test(m.id) || !KEY.test(m.key)) return this.no(s, "Not a player");
    const { name, id } = m, key = sha(m.key), cracked = id === offline(name);
    if (!cracked && id[14] !== "4") return this.no(s, "Not a player");
    const had = await this.user(id), same = had?.key === key, stale = had && !had.real && Date.now() - had.seen > ASLEEP;
    let real = same && had.real && had.name === name;
    if (!cracked && !real) {
      // Mojang says whether this really is that account. Asked once; from then on the key is enough.
      const said = s.said?.id;
      if (said === id) real = true;
      else if (said !== undefined) return this.no(s, "Minecraft could not confirm your account");
    }
    if (had && !same && !real && !stale) return this.no(s, "Somebody else already uses this name");
    await this.host.put("u:" + id, { name, key, real, seen: Date.now() });
    // A real account keeps its name against a cracked one.
    const holder = await this.host.get("n:" + name.toLowerCase());
    if (!holder || holder === id || real || !(await this.user(holder))?.real) await this.host.put("n:" + name.toLowerCase(), id);
    const first = !this.of(id).length;
    s.data = { id, name, e: -1 }; s.save();
    const f = await this.ties(id);
    this.tell(s, { t: "you", id, real, friends: await this.all(f.friends), in: await this.all(f.in), out: await this.all(f.out) });
    if (first) await this.friends(id);
  }

  no(s, why) { this.tell(s, { t: "no", why }); s.close(); }

  all(ids) { return Promise.all(ids.map(i => this.about(i))); }

  /** Tells the friends of a player how things are with them now. */
  async friends(id) {
    const list = (await this.ties(id)).friends;
    if (!list.some(f => this.of(f).length)) return;
    const a = await this.about(id);
    for (const f of list) for (const s of this.of(f)) this.tell(s, { t: "friend", p: a });
  }

  async closed(s) {
    const d = s.data;
    if (!d?.id) return;
    s.data = {};
    this.room(d.room, { t: "out", as: d.as }, s);
    const u = await this.user(d.id);
    if (u) await this.host.put("u:" + d.id, { ...u, seen: Date.now() });
    await this.friends(d.id);
  }

  // ---- where they are ----

  room(room, m, but) { if (room) for (const s of this.host.sockets()) if (s !== but && s.data?.room === room) this.tell(s, m); }

  async at(s, m) {
    const d = s.data, server = typeof m.server === "string" ? m.server.replace(/[^\x21-\x7e ]/g, "").slice(0, 120) : "", room = ROOM.test(m.room) ? m.room : "";
    // On a server you are your account's id or the one that goes with your name; never somebody else's.
    const as = m.as === d.id || m.as === offline(d.name) ? m.as : d.id;
    if (d.room && (d.room !== room || d.as !== as)) this.room(d.room, { t: "out", as: d.as }, s);
    const fresh = room && (d.room !== room || d.as !== as), moved = d.server !== server;
    Object.assign(d, { server, room, as }); if (fresh) d.e = -1; s.save();
    if (fresh) {
      this.room(room, { t: "in", p: this.seen(s) }, s);
      this.tell(s, { t: "room", room, all: this.host.sockets().filter(x => x !== s && x.data?.room === room).slice(0, 500).map(x => this.seen(x)) });
    }
    if (moved) await this.friends(d.id);
  }

  emote(s, m) {
    if (!Number.isInteger(m.e) || m.e < -1 || m.e > 63) return;
    s.data.e = m.e; s.save();
    this.room(s.data.room, { t: "emote", as: s.data.as, e: m.e }, s);
  }

  /** The cosmetics, in the words of the client. */
  wear(s, m) {
    // A worker may keep only little with each socket.
    if (typeof m.w !== "string" || m.w.length > 3000) return;
    s.data.w = m.w; s.save();
    this.room(s.data.room, { t: "wear", as: s.data.as, w: m.w }, s);
  }

  // ---- sounds ----

  /** A player's own emote sounds: number of the emote -> name of the sound. Asks for those nobody brought yet. */
  async mine(s, m) {
    const list = {}, want = [], late = {};
    for (const [e, h] of Object.entries(m.list ?? {}).slice(0, SOUNDS)) if (/^\d{1,2}$/.test(e) && SOUND.test(h)) {
      const had = await this.host.get("s:" + h);
      // Others hear of a sound once it is here.
      if (!had) { want.push(h); late[e] = h; continue; }
      list[e] = h;
      if (Date.now() - had.used > 864e5) await this.host.put("s:" + h, { ...had, used: Date.now() });
    }
    s.data.sounds = list; s.data.late = late; s.save();
    this.tell(s, { t: "want", list: want });
    if (Object.keys(list).length) this.room(s.data.room, { t: "in", p: this.seen(s) }, s);
  }

  async allowed(auth) {
    const [id, key] = (auth ?? "").split(":");
    return ID.test(id) && KEY.test(key ?? "") && (await this.user(id))?.key === sha(key) ? id : null;
  }

  async bring(auth, name, body) {
    const id = await this.allowed(auth);
    if (!id) return 403;
    const mine = this.of(id).filter(s => Object.values({ ...s.data.late, ...s.data.sounds }).includes(name));
    if (!SOUND.test(name) || !mine.length || body.length < 64 || body.length > MOST_SOUND) return 400;
    const start = Buffer.from(body.subarray(0, 4)).toString("latin1");
    if (start !== "OggS" && start !== "RIFF" || sha(body).slice(0, 40) !== name) return 400;
    const arrived = () => {
      for (const s of mine) {
        for (const [e, h] of Object.entries(s.data.late ?? {})) if (h === name) { s.data.sounds[e] = h; delete s.data.late[e]; }
        s.save();
        this.room(s.data.room, { t: "in", p: this.seen(s) }, s);
      }
      return 200;
    };
    if (await this.host.get("s:" + name)) return arrived();
    const full = await this.host.get("full") ?? 0;
    if (full + body.length > STORE) return 507;
    const n = Math.ceil(body.length / PIECE);
    for (let i = 0; i < n; i++) await this.host.put(`s:${name}:${i}`, body.slice(i * PIECE, (i + 1) * PIECE));
    await this.host.put("s:" + name, { size: body.length, used: Date.now() });
    await this.host.put("full", full + body.length);
    return arrived();
  }

  async take(auth, name) {
    if (!await this.allowed(auth) || !SOUND.test(name)) return null;
    const had = await this.host.get("s:" + name);
    if (!had) return null;
    const out = new Uint8Array(had.size);
    for (let i = 0; i * PIECE < had.size; i++) out.set(await this.host.get(`s:${name}:${i}`), i * PIECE);
    return out;
  }

  // ---- friends ----

  async add(s, m) {
    const id = s.data.id, to = NAME.test(m.name) && await this.host.get("n:" + m.name.toLowerCase());
    if (!to) return this.tell(s, { t: "error", why: "Nobody with Glasune is called that" });
    if (to === id) return this.tell(s, { t: "error", why: "That is you" });
    const a = await this.ties(id), b = await this.ties(to);
    if (a.friends.includes(to)) return this.tell(s, { t: "error", why: "You are friends already" });
    if (a.in.includes(to)) return this.accept(s, { id: to });
    if (a.out.includes(to)) return this.tell(s, { t: "error", why: "You asked already" });
    if (a.friends.length + a.out.length >= FRIENDS || b.in.length >= FRIENDS) return this.tell(s, { t: "error", why: "Too many friends" });
    a.out.push(to); b.in.push(id);
    await this.host.put("f:" + id, a); await this.host.put("f:" + to, b);
    // Where somebody is stays between friends.
    for (const x of this.of(id)) this.tell(x, { t: "out+", p: this.plain(await this.about(to)) });
    for (const x of this.of(to)) this.tell(x, { t: "in+", p: this.plain(await this.about(id)) });
  }

  plain(p) { return { id: p.id, name: p.name, ok: p.ok, on: false, server: "", seen: 0 }; }

  async accept(s, m) {
    const id = s.data.id, a = await this.ties(id);
    if (!a.in.includes(m.id)) return;
    const b = await this.ties(m.id), drop = (l, x) => l.filter(y => y !== x);
    a.in = drop(a.in, m.id); a.out = drop(a.out, m.id); a.friends.push(m.id);
    b.out = drop(b.out, id); b.in = drop(b.in, id); b.friends.push(id);
    await this.host.put("f:" + id, a); await this.host.put("f:" + m.id, b);
    for (const x of this.of(id)) this.tell(x, { t: "friend", p: await this.about(m.id), fresh: true });
    for (const x of this.of(m.id)) this.tell(x, { t: "friend", p: await this.about(id), fresh: true });
  }

  /** Ends a friendship, says no to a request, or takes one back. */
  async remove(s, m) {
    const id = s.data.id;
    if (!ID.test(m.id)) return;
    for (const [me, them] of [[id, m.id], [m.id, id]]) {
      const f = await this.ties(me), n = f.friends.length + f.in.length + f.out.length;
      for (const k of ["friends", "in", "out"]) f[k] = f[k].filter(x => x !== them);
      if (f.friends.length + f.in.length + f.out.length < n) await this.host.put("f:" + me, f);
      for (const x of this.of(me)) this.tell(x, { t: "gone", id: them });
    }
    await this.host.del(this.pair(id, m.id));
  }

  // ---- messages ----

  pair(a, b) { return "m:" + [a, b].sort().join(":"); }

  async say(s, m) {
    const id = s.data.id, text = typeof m.text === "string" ? m.text.replace(/[\x00-\x1f\x7f\u00a7\u202a-\u202e\u2066-\u2069]/g, "").trim().slice(0, 200) : "";
    if (!text || !ID.test(m.to) || !(await this.ties(id)).friends.includes(m.to)) return;
    const k = this.pair(id, m.to), all = await this.host.get(k) ?? [], one = { from: id, text, at: Date.now() };
    all.push(one);
    await this.host.put(k, all.slice(-KEPT));
    for (const x of this.of(id)) this.tell(x, { t: "said", with: m.to, m: one });
    for (const x of this.of(m.to)) this.tell(x, { t: "said", with: id, m: one });
  }

  async history(s, m) {
    if (!ID.test(m.with) || !(await this.ties(s.data.id)).friends.includes(m.with)) return;
    this.tell(s, { t: "history", with: m.with, all: await this.host.get(this.pair(s.data.id, m.with)) ?? [] });
  }
}
