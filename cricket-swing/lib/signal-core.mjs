// Pairing mailbox: passes one connection offer and one answer between phone and laptop.
// Motion data never comes here; it goes straight from the phone to the laptop.
const ROOM = /^[A-HJ-NP-Z2-9]{6}$/, ID = /^[a-z0-9]{8,24}$/, HOUR = 3600e3;
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { 'content-type': 'application/json', 'cache-control': 'no-store' } });
const none = () => new Response(null, { status: 204, headers: { 'cache-control': 'no-store' } });

export async function handle(req, store, now = Date.now()) {
  const u = new URL(req.url), room = (u.searchParams.get('room') || '').toUpperCase(), kind = u.searchParams.get('kind');
  if (!ROOM.test(room) || (kind !== 'offer' && kind !== 'answer')) return json({ error: 'bad request' }, 400);
  const hour = Math.floor(now / HOUR), key = h => `${h}/${room}/${kind}`;

  if (req.method === 'POST') {
    const text = await req.text();
    if (text.length > 24000) return json({ error: 'too large' }, 413);
    let b; try { b = JSON.parse(text); } catch { return json({ error: 'bad json' }, 400); }
    if (!ID.test(b?.id || '') || typeof b.sdp !== 'string' || !b.sdp.startsWith('v=0')) return json({ error: 'bad body' }, 400);
    await store.setJSON(key(hour), { id: b.id, sdp: b.sdp });
    if (kind === 'offer') { // sweep anything left from earlier hours
      const { directories } = await store.list({ directories: true });
      for (const d of directories) if (Number(d) < hour - 1) for (const x of (await store.list({ prefix: d + '/' })).blobs) await store.delete(x.key);
    }
    return json({ ok: true });
  }
  if (req.method !== 'GET') return json({ error: 'method' }, 405);
  const want = u.searchParams.get('id');
  for (const h of [hour, hour - 1]) {
    const v = await store.get(key(h), { type: 'json' });
    if (v && (!want || v.id === want)) { await store.delete(key(h)); return json(v); } // read once, then gone
  }
  return none();
}
