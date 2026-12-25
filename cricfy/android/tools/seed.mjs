// Fills an empty TEST server (started with TEST_CLOCK=1) with people, matches and payments, so that every screen has something to show.
// Usage: node seed.mjs http://localhost:8787
const base = (process.argv[2] ?? 'http://localhost:8787') + '/v1';
import { deflateSync } from 'node:zlib';
const H = 3600e3, D = 24 * H;
async function call(token, method, path, body) {
  const form = body instanceof FormData;
  const r = await fetch(base + path, { method, headers: { ...(token ? { authorization: `Bearer ${token}` } : {}), ...(body && !form ? { 'content-type': 'application/json' } : {}), 'idempotency-key': crypto.randomUUID() }, body: form ? body : body ? JSON.stringify(body) : undefined });
  const j = await r.json().catch(() => null);
  if (!r.ok) throw new Error(`${method} ${path} ${r.status} ${JSON.stringify(j)}`);
  return j;
}
const clock = (ms) => call(null, 'POST', '/test/clock', { offset_ms: ms });
let n = 0;
async function person(name, username) {
  const r = await call(null, 'POST', '/auth/signup', { name, username, age: 27 + (n % 8), phone: `98765${43210 + n++}`, upi_id: `${username}@okbank`, password: 'cover-drive-77', device_name: 'seed' });
  const t = r.token;
  return { id: r.me.id, name, get: (p) => call(t, 'GET', p), post: (p, b = {}) => call(t, 'POST', p, b), put: (p, b = {}) => call(t, 'PUT', p, b), patch: (p, b = {}) => call(t, 'PATCH', p, b) };
}
/** A small picture that looks like a receipt. */
function png(w = 360, h = 640) {
  const raw = Buffer.alloc((w * 3 + 1) * h, 255);
  for (let y = 0; y < h; y++) { raw[y * (w * 3 + 1)] = 0; for (let x = 0; x < w; x++) { const o = y * (w * 3 + 1) + 1 + x * 3; const top = y < 220, bar = y > 260 && y % 60 < 14 && x > 40 && x < 200 + (y * 7) % 120, tick = Math.hypot(x - 180, y - 110) < 48; const c = tick ? [255, 255, 255] : top ? [30, 140, 80] : bar ? [170, 180, 200] : [250, 250, 252]; raw.set(c, o); } }
  const T = Array.from({ length: 256 }, (_, i) => { let c = i; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
  const crc = (b) => { let c = ~0; for (const x of b) c = T[(c ^ x) & 255] ^ (c >>> 8); return ~c >>> 0; };
  const chunk = (t, d) => { const l = Buffer.alloc(4); l.writeUInt32BE(d.length); const b = Buffer.concat([Buffer.from(t), d]); const k = Buffer.alloc(4); k.writeUInt32BE(crc(b)); return Buffer.concat([l, b, k]); };
  const ih = Buffer.alloc(13); ih.writeUInt32BE(w); ih.writeUInt32BE(h, 4); ih.set([8, 2, 0, 0, 0], 8);
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ih), chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}
const proof = (p, due, ref) => { const f = new FormData(); f.set('image', new Blob([png()], { type: 'image/png' }), 'r.png'); f.set('reference_no', ref); return p.post(`/dues/${due}/proofs`, f); };

await clock(-40 * D);
const [arjun, rahul, priya, neha, kabir, dev, sana, ishaan, meera, zoya] = [await person('Arjun Mehta', 'arjun_11'), await person('Rahul Shah', 'rahul_7'), await person('Priya Nair', 'priya_n'), await person('Neha Patel', 'neha_p'), await person('Kabir Singh', 'kabir'), await person('Dev Joshi', 'dev_j'), await person('Sana Khan', 'sana_k'), await person('Ishaan Rao', 'ishaan'), await person('Meera Iyer', 'meera_i'), await person('Zoya Ali', 'zoya_a')];
const gang = [rahul, priya, neha, kabir, dev, sana, ishaan];
const befriend = async (a, b) => { await a.post('/friends/requests', { user_id: b.id }); await b.post(`/friends/requests/${a.id}/accept`); };
for (const f of gang) await befriend(arjun, f);
await befriend(rahul, priya); await befriend(rahul, kabir);
await person('Nobody Yet', 'newbie_1');
await meera.post('/friends/requests', { user_id: arjun.id }); await arjun.post('/friends/requests', { user_id: zoya.id });
const week = (a, b) => [a, a, a, a, a, b, b];
const galaxy = await arjun.post('/venues', { name: 'Green Galaxy', map_url: 'https://maps.app.goo.gl/abc123', phone: '9876500000', notes: 'Park behind the petrol pump. Flat shoes only.', rates: week(1200, 1500) });
const smash = await arjun.post('/venues', { name: 'Smash Arena', map_url: 'https://maps.app.goo.gl/xyz789', phone: null, notes: null, rates: week(1000, null) });
const turf = await rahul.post('/venues', { name: 'Turf 42 Night Box', map_url: null, phone: null, notes: null, rates: week(900, 1100) });

/** `daysAgo` 0 is the coming evening. Hours are India time. */
const real = Date.now();
const at = (days, hour) => { const ist = new Date(real + 5.5 * H); return new Date(Date.UTC(ist.getUTCFullYear(), ist.getUTCMonth(), ist.getUTCDate() + days, hour) - 5.5 * H); };
async function match(host, venue, days, hour, len, players, votes, guests = [], note = null) {
  const s = at(days, hour), e = new Date(+s + len * H); const made = Math.min(+s - 30 * H, real - 60e3);
  await clock(made - Date.now());
  const m = await host.post('/matches', { venue_id: venue.id, start_at: s.toISOString(), end_at: e.toISOString(), note, player_ids: players.map((p) => p.id), guests });
  for (const [p, v] of votes) { await new Promise((r) => setTimeout(r, 4)); await p.put(`/matches/${m.id}/vote`, { vote: v }); }
  return { id: m.id, s, e };
}
const due = async (host, id, name) => (await host.get(`/matches/${id}`)).dues.find((d) => d.name.startsWith(name));
async function bill(host, m, rate, extras = []) { await clock(+m.e + 20 * 60e3 - Date.now()); const x = await host.get(`/matches/${m.id}`); return host.put(`/matches/${m.id}/bill`, { version: x.version, start_at: x.start_at, end_at: x.end_at, rate_per_hour: rate, extras, played_person_ids: x.people.filter((p) => p.vote === 'in').map((p) => p.id), adjusted: [] }); }

// Settled, 20 days ago.
const old = await match(arjun, smash, -20, 19, 2, [rahul, kabir], [[rahul, 'in'], [kabir, 'in']]);
await bill(arjun, old, 1050); for (const x of ['Rahul', 'Kabir']) await arjun.post(`/dues/${(await due(arjun, old.id, x)).id}/mark-paid`, { method: 'upi' });
// Arjun owes Rahul.
const owe = await match(rahul, turf, -6, 20, 2, [arjun, priya, kabir], [[arjun, 'in'], [priya, 'in'], [kabir, 'in']]);
await bill(rahul, owe, 1100, [{ label: 'Balls', amount: 120 }]);
// Payments in every state.
const pay = await match(arjun, galaxy, -3, 19, 3, gang, [[rahul, 'in'], [priya, 'in'], [neha, 'in'], [kabir, 'in'], [dev, 'in'], [sana, 'out']], [{ name: 'Amit', phone: '9812345678', payer_user_id: null }, { name: 'Vikram', phone: null, payer_user_id: rahul.id }]);
await bill(arjun, pay, 1200, [{ label: 'Water', amount: 80 }]);
await clock(-2 * D);
await proof(rahul, (await due(rahul, pay.id, 'Rahul')).id, '412345678901'); await proof(dev, (await due(dev, pay.id, 'Dev')).id, '');
let p = (await proof(neha, (await due(neha, pay.id, 'Neha')).id, '')).dues.find((d) => d.name.startsWith('Neha')); await arjun.post(`/proofs/${p.proofs.at(-1).id}/reject`, { reason: 'Wrong amount' });
p = (await proof(kabir, (await due(kabir, pay.id, 'Kabir')).id, '')).dues.find((d) => d.name.startsWith('Kabir')); await arjun.post(`/proofs/${p.proofs.at(-1).id}/approve`);
await arjun.post(`/dues/${(await due(arjun, pay.id, 'Amit')).id}/mark-paid`, { method: 'cash' });
// Over, without a bill.
const over = await match(arjun, galaxy, -1, 19, 3, gang, gang.slice(0, 6).map((g, i) => [g, i === 5 ? 'out' : 'in']), [{ name: 'Amit', phone: null, payer_user_id: null }]);
// Cancelled.
const off = await match(arjun, smash, 4, 18, 2, [rahul, dev], [[rahul, 'in']]); await arjun.post(`/matches/${off.id}/cancel`, { reason: 'Rain expected.' });
// Coming up.
const next = await match(arjun, galaxy, 2, 19, 3, gang, [[rahul, 'in'], [kabir, 'in'], [dev, 'in'], [ishaan, 'in'], [sana, 'out']], [{ name: 'Amit', phone: '9812345678', payer_user_id: null }], 'Bring a white ball. We start on time.');
const night = await match(rahul, turf, 5, 22, 3, [arjun, priya, kabir], [[kabir, 'in']]);
await clock(0);
console.log(JSON.stringify({ old: old.id, owe: owe.id, pay: pay.id, over: over.id, off: off.id, next: next.id, night: night.id, galaxy: galaxy.id, turf: turf.id, rahul: rahul.id }));
process.exit(0);
