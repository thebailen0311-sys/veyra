/** The id behind a name that just proved itself, null if it did not, undefined if Mojang gave no answer. */
export async function joined(name, nonce) {
  try {
    const r = await fetch(`https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${name}&serverId=${nonce}`, { signal: AbortSignal.timeout(6000) });
    if (r.status === 204) return null;
    if (r.status !== 200) return undefined;
    return (await r.json()).id.replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, "$1-$2-$3-$4-$5");
  } catch { return undefined; }
}
