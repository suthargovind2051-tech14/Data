import { test } from 'node:test';
import assert from 'node:assert/strict';
import { bill, exampleA, photo, world, type World } from './help.ts';

const run = (name: string, f: (w: World) => Promise<void>) => test(name, async () => { const w = await world(); try { await f(w); } finally { await w.close(); } });
const after = (w: World) => w.at('2027-01-02T22:15:00+05:30');
const shares = (m: any) => Object.fromEntries(m.people.filter((p: any) => p.share !== null).map((p: any) => [p.name, p.share]));
const due = (m: any, name: string) => m.dues.find((d: any) => d.name === name);

run('T26 T27 example A: ₹4,500, ₹450 each, ₹4,050 to collect', async (w) => {
  const { arjun, id, match, by } = await exampleA(w);
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(await match()))).status, 409);
  w.at('2027-01-02T20:00:00+05:30');
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(await match()))).status, 409);
  after(w);
  assert.equal((await match()).state, 'awaiting_bill');
  assert.equal((await by.Rahul.put(`/matches/${id}/bill`, bill(await match()))).status, 403);
  const pre = (await arjun.post(`/matches/${id}/bill/preview`, bill(await match()))).body;
  assert.equal(pre.total, 4500); assert.equal(pre.dues.length, 9);
  const r = await arjun.put(`/matches/${id}/bill`, bill(await match()));
  assert.equal(r.status, 200);
  assert.deepEqual(Object.values(shares(r.body)), Array(10).fill(450));
  assert.equal(r.body.dues.reduce((a: number, d: any) => a + d.amount, 0), 4050);
  assert.equal(due(r.body, 'Arjun'), undefined);
  assert.equal(r.body.state, 'settling');
  await w.send();
  assert.equal(w.pushedTo(by.Rahul, 'bill_posted')[0].data.body, 'Green Galaxy, Sat 2 Jan. Pay Arjun at arjun@okbank.');
  assert.equal(w.pushes.filter((p) => p.data.type === 'bill_posted').length, 8);
  const mine = (await by.Rahul.get('/dues?status=open')).body;
  assert.equal(mine.you_owe[0].outstanding, 450); assert.equal(mine.you_owe[0].upi_id, 'arjun@okbank');
});

run('T28 examples B, C, D: 11 people, 7 people, and a host who did not play', async (w) => {
  const { arjun, id, match } = await exampleA(w, { guests: [{ name: 'Amit' }, { name: 'Bala' }] });
  after(w);
  let m = await match();
  m = (await arjun.put(`/matches/${id}/bill`, bill(m))).body;
  assert.equal(shares(m).Arjun, 410); assert.equal(Object.values(shares(m)).filter((x) => x === 409).length, 10);
  const pick = (names: string[]) => m.people.filter((p: any) => names.includes(p.name)).map((p: any) => p.id);
  m = (await arjun.put(`/matches/${id}/bill`, bill(m, { played_person_ids: pick(['Amit', 'Vikram', 'Neha', 'Priya', 'Rahul', 'Sana', 'Arjun']) }))).body;
  assert.deepEqual(shares(m), { Arjun: 643, Rahul: 643, Priya: 643, Neha: 643, Vikram: 643, Sana: 643, Amit: 642 });
  m = (await arjun.put(`/matches/${id}/bill`, bill(m, { played_person_ids: pick(['Rahul', 'Priya', 'Neha', 'Vikram', 'Sana', 'Dev', 'Isha', 'Karan', 'Amit']) }))).body;
  assert.deepEqual(Object.values(shares(m)), Array(9).fill(500));
  assert.equal(m.dues.reduce((a: number, d: any) => a + d.outstanding, 0), 4500);
});

run('T28 example G: Rahul pays for Amit', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { guests: [] });
  await arjun.post(`/matches/${id}/guests`, { name: 'Amit', payer_user_id: by.Rahul.id });
  after(w);
  const m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body;
  assert.equal(m.dues.length, 8); assert.equal(due(m, 'Rahul').amount, 900);
  assert.deepEqual(due(m, 'Rahul').parts, [{ name: 'Rahul', own: true, amount: 450 }, { name: 'Amit', own: false, amount: 450 }]);
  assert.equal(m.dues.reduce((a: number, d: any) => a + d.amount, 0), 4050);
});

run('T28 example H: a corrected bill, both ways', async (w) => {
  const { arjun, id, match, by } = await exampleA(w);
  after(w);
  let m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body;
  m = (await arjun.post(`/dues/${due(m, 'Rahul').id}/mark-paid`, { method: 'upi' })).body;
  assert.equal(due(m, 'Rahul').status, 'confirmed');
  const pic = (await by.Priya.post(`/dues/${due(m, 'Priya').id}/proofs`, photo())).body;
  assert.equal(pic.dues[0].status, 'submitted');
  m = await match();
  m = (await arjun.put(`/matches/${id}/bill`, bill(m, { extras: [{ label: 'Balls', amount: 200 }] }))).body;
  assert.equal(m.bill.total, 4700);
  assert.equal(due(m, 'Rahul').outstanding, 20); assert.equal(due(m, 'Rahul').status, 'due');
  assert.equal(due(m, 'Neha').outstanding, 470);
  // Priya's picture is still attached, for the old amount
  assert.equal(due(m, 'Priya').status, 'submitted'); assert.equal(due(m, 'Priya').proofs[0].amount, 450); assert.equal(due(m, 'Priya').outstanding, 470);
  await w.send();
  assert.equal(w.pushedTo(by.Rahul, 'bill_changed')[0].data.body, 'Green Galaxy, Sat 2 Jan. You have ₹20 left to pay.');
  m = (await arjun.post(`/proofs/${due(m, 'Priya').proofs[0].id}/approve`)).body;
  assert.equal(due(m, 'Priya').status, 'due'); assert.equal(due(m, 'Priya').outstanding, 20);
  // and down: the host gives money back
  m = (await arjun.put(`/matches/${id}/bill`, bill(m, { rate_per_hour: null, box_total: 4000 }))).body;
  assert.equal(due(m, 'Rahul').outstanding, -50); assert.equal(m.state, 'settling');
  assert.equal((await arjun.post(`/dues/${due(m, 'Rahul').id}/mark-returned`, { amount: 60 })).status, 400);
  m = (await arjun.post(`/dues/${due(m, 'Rahul').id}/mark-returned`, { amount: 50 })).body;
  assert.equal(due(m, 'Rahul').outstanding, 0);
  assert.ok(m.history.some((h: any) => h.text === 'Arjun changed the bill from ₹4,500 to ₹4,700.'));
});

run('T30 T31 who really played, and shares set by hand', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { guests: [], friends: 4 });
  await by.Sana?.get('/me');
  await by.Vikram.put(`/matches/${id}/vote`, { vote: 'out' });
  after(w);
  const m = await match(), p = (n: string) => m.people.find((x: any) => x.name === n).id;
  const played = ['Arjun', 'Rahul', 'Priya', 'Vikram'].map(p);
  const pre = async (o: any) => (await arjun.post(`/matches/${id}/bill/preview`, bill(m, { played_person_ids: played, ...o }))).body;
  assert.deepEqual((await pre({})).shares.map((s: any) => [s.name, s.amount]), [['Arjun', 1125], ['Rahul', 1125], ['Priya', 1125], ['Vikram', 1125]]);
  assert.deepEqual((await pre({ adjusted: [{ person_id: p('Rahul'), amount: 200 }] })).shares.map((s: any) => s.amount), [1434, 200, 1433, 1433]);
  const all = played.map((person_id) => ({ person_id, amount: 1000 }));
  assert.equal((await pre({ adjusted: all })).problem_text, '₹500 still to assign');
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(m, { played_person_ids: played, adjusted: all }))).status, 400);
  assert.equal((await pre({ adjusted: all.map((a) => ({ ...a, amount: 1200 })) })).problem_text, '₹300 too much');
});

run('T32 T40 who sees the UPI ID and the pictures', async (w) => {
  const { arjun, id, match, by } = await exampleA(w);
  await by.Priya.put(`/matches/${id}/vote`, { vote: 'out' });
  after(w);
  const m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body;
  assert.equal((await match(by.Rahul)).bill.host_upi_id, 'arjun@okbank');
  const out = await by.Priya.get(`/matches/${id}`);
  assert.equal(out.body.bill.host_upi_id, null); assert.ok(!out.text.includes('arjun@okbank'));
  assert.ok(!(await by.Priya.get('/sync')).text.includes('arjun@okbank'));
  const did = due(m, 'Rahul').id;
  const form = photo(); form.set('reference_no', 'UTR99887');
  const mine = (await by.Rahul.post(`/dues/${did}/proofs`, form)).body, pid = mine.dues[0].proofs[0].id;
  assert.equal(mine.dues.length, 1); // only his own
  assert.equal((await by.Neha.get(`/proofs/${pid}/image`)).status, 404);
  assert.equal((await by.Neha.get(`/dues/${did}`)).status, 404);
  assert.equal((await by.Neha.post(`/dues/${did}/proofs`, photo())).status, 404);
  assert.ok(!(await by.Neha.get(`/matches/${id}`)).text.includes('UTR99887'));
  assert.equal((await by.Rahul.post(`/proofs/${pid}/approve`)).status, 403);
  const link = (await arjun.get(`/proofs/${pid}/image`)).body.url as string;
  const get = (u: string) => w.app.request(u);
  const pic = await get(link);
  assert.equal(pic.status, 200); assert.equal(pic.headers.get('content-type'), 'image/jpeg');
  assert.ok(!Buffer.from(await pic.arrayBuffer()).includes('GPS-19')); // T36
  assert.equal((await get(link.replace(/sig=.{4}/, 'sig=AAAA'))).status, 404);
  assert.equal((await get(link.replace(/until=\d+/, 'until=9999999999'))).status, 404);
  w.pass(301_000); assert.equal((await get(link)).status, 404);
});

run('T35 T38 T39 proof, reject, send again, approve, undo', async (w) => {
  const { arjun, id, match, by } = await exampleA(w);
  after(w);
  const m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body, did = due(m, 'Rahul').id;
  const reminder = async () => (await w.sql`select next_reminder_at from dues where id = ${did}`)[0].next_reminder_at;
  assert.ok(await reminder());
  await by.Rahul.post(`/dues/${did}/proofs`, photo());
  assert.equal(await reminder(), null);
  await w.send(); assert.equal(w.pushedTo(arjun, 'proof_sent')[0].data.title, 'Rahul paid ₹450');
  const pid = async () => due(await match(), 'Rahul').proofs.at(-1).id;
  assert.equal((await arjun.post(`/proofs/${await pid()}/reject`, {})).status, 400);
  await arjun.post(`/proofs/${await pid()}/reject`, { reason: 'Wrong amount' });
  await w.send(); assert.equal(w.pushedTo(by.Rahul, 'proof_rejected').length, 0); // still inside the 10 seconds
  w.pass(11_000); await w.send();
  assert.equal(w.pushedTo(by.Rahul, 'proof_rejected')[0].data.body, 'Wrong amount. Please check it and send it again.');
  assert.equal((await match(by.Rahul)).dues[0].proofs[0].reason, 'Wrong amount');
  await by.Rahul.post(`/dues/${did}/proofs`, photo());
  assert.equal(due(await match(), 'Rahul').proofs.length, 2);
  await arjun.post(`/proofs/${await pid()}/approve`);
  w.pass(5000);
  const undone = (await arjun.post(`/proofs/${await pid()}/undo`)).body;
  assert.equal(due(undone, 'Rahul').status, 'submitted'); assert.equal(due(undone, 'Rahul').confirmed_amount, 0);
  w.pass(60_000); await w.tick();
  assert.equal(w.pushedTo(by.Rahul, 'proof_approved').length, 0);
  await arjun.post(`/proofs/${await pid()}/approve`);
  w.pass(11_000); assert.equal((await arjun.post(`/proofs/${await pid()}/undo`)).status, 409);
  await w.send(); assert.equal(w.pushedTo(by.Rahul, 'proof_approved')[0].data.body, 'Arjun got your ₹450 for Green Galaxy.');
  // replacing a picture before the answer
  const nd = due(await match(), 'Neha').id;
  await by.Neha.post(`/dues/${nd}/proofs`, photo()); await by.Neha.post(`/dues/${nd}/proofs`, photo());
  assert.deepEqual(due(await match(), 'Neha').proofs.map((p: any) => p.decision), ['replaced', null]);
  const f = new FormData(); f.set('image', new Blob(['<html>'], { type: 'image/jpeg' }), 'x.jpg');
  assert.equal((await by.Priya.post(`/dues/${due(await match(), 'Priya').id}/proofs`, f)).status, 400);
});

run('T41 T42 T43 cash, a double tap, and everyone has paid', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { friends: 2 });
  after(w);
  let m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body;
  m = (await arjun.post(`/dues/${due(m, 'Amit').id}/mark-paid`, { method: 'cash' })).body;
  assert.equal(due(m, 'Amit').proofs[0].method, 'cash');
  await by.Rahul.post(`/dues/${due(m, 'Rahul').id}/proofs`, photo());
  const pid = due(await match(), 'Rahul').proofs[0].id;
  const taps = await Promise.all([1, 2, 3, 4].map(() => arjun.post(`/proofs/${pid}/approve`)));
  assert.ok(taps.every((t) => t.status === 200));
  m = await match();
  assert.equal(due(m, 'Rahul').confirmed_amount, 1125); assert.equal(m.state, 'settling');
  m = (await arjun.post(`/dues/${due(m, 'Priya').id}/mark-paid`, { method: 'upi' })).body;
  assert.equal(m.state, 'settled');
  // undo brings it back, doing it again settles it again
  assert.equal((await arjun.post(`/proofs/${due(m, 'Priya').proofs[0].id}/undo`)).body.state, 'settling');
  await arjun.post(`/dues/${due(m, 'Priya').id}/mark-paid`, { method: 'cash' });
  w.pass(11_000); await w.send();
  assert.equal(w.pushedTo(arjun, 'settled').length, 1);
  assert.equal(w.pushedTo(arjun, 'settled')[0].data.body, 'Green Galaxy, Sat 2 Jan: ₹3,375 received.');
});

run('only the host played: settled at once', async (w) => {
  const { arjun, id, match } = await exampleA(w, { friends: 1, guests: [] });
  after(w);
  const m = await match();
  const r = (await arjun.put(`/matches/${id}/bill`, bill(m, { played_person_ids: [m.my_person_id] }))).body;
  assert.equal(r.state, 'settled'); assert.equal(r.dues.length, 0);
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(r, { played_person_ids: [] }))).status, 400);
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(r, { rate_per_hour: null, box_total: 1_000_001 }))).status, 400);
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(r, { rate_per_hour: 0 }))).status, 400);
});

run('ending early, and splitting a cancellation charge', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { friends: 3 });
  assert.equal((await arjun.post(`/matches/${id}/end`)).status, 409);
  w.at('2027-01-02T21:00:00+05:30');
  assert.equal((await arjun.post(`/matches/${id}/end`)).body.state, 'awaiting_bill');
  assert.equal((await arjun.put(`/matches/${id}/bill`, bill(await match()))).body.state, 'settling');
  assert.equal((await arjun.post(`/matches/${id}/cancel`)).status, 409);
  w.at('2026-12-31T13:00:00+05:30');
  const v = (await arjun.get('/venues')).body.venues[0];
  const c = (await arjun.post('/matches', { venue_id: v.id, start_at: '2027-01-09T19:00:00+05:30', end_at: '2027-01-09T22:00:00+05:30', player_ids: [by.Rahul.id] })).body;
  await by.Rahul.put(`/matches/${c.id}/vote`, { vote: 'in' });
  await arjun.post(`/matches/${c.id}/cancel`);
  const now = (await arjun.get(`/matches/${c.id}`)).body;
  const r = (await arjun.put(`/matches/${c.id}/bill`, bill(now, { rate_per_hour: null, box_total: 500 }))).body;
  assert.equal(r.state, 'settling'); assert.equal(r.was_cancelled, true); assert.equal(r.dues[0].amount, 250);
});

run('14.6 a new UPI ID: the bill changes only when the host says so', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { friends: 2 });
  after(w);
  await arjun.put(`/matches/${id}/bill`, bill(await match()));
  assert.equal((await arjun.get('/me')).body.people_owing, 3);
  await arjun.patch('/me', { upi_id: 'arjun@second', password: 'cover-drive-77' });
  assert.equal((await match(by.Rahul)).bill.host_upi_id, 'arjun@okbank');
  await arjun.patch('/me', { upi_id: 'arjun@third', password: 'cover-drive-77', apply_to_open_bills: true });
  const seen = (await match(by.Rahul)).bill;
  assert.equal(seen.host_upi_id, 'arjun@third'); assert.ok(seen.upi_changed_at);
  await w.send(); assert.equal(w.pushedTo(by.Rahul, 'upi_changed').length, 1);
  w.pass(8 * 86400_000); assert.equal((await match(by.Rahul)).bill.upi_changed_at, null);
});

run('pictures are deleted 90 days after the match is settled', async (w) => {
  const { arjun, id, match, by } = await exampleA(w, { friends: 1, guests: [] });
  after(w);
  const m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body;
  await by.Rahul.post(`/dues/${m.dues[0].id}/proofs`, photo());
  await arjun.post(`/proofs/${(await match()).dues[0].proofs[0].id}/approve`);
  const n = async () => (await w.sql`select count(*)::int as n from files`)[0].n;
  w.pass(89 * 86400_000); await w.tick(); assert.equal(await n(), 1);
  w.pass(2 * 86400_000); await w.tick(); assert.equal(await n(), 0);
});
