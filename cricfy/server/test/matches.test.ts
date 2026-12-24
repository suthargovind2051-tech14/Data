import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { exampleA, GREEN, SAT, world, type User } from './help.ts';

const w = await world();
after(() => w.close());
const arjun = await w.person('Arjun'), rahul = await w.person('Rahul'), priya = await w.person('Priya'), neha = await w.person('Neha');
await w.befriend(arjun, rahul, priya, neha);
const venue = (await arjun.post('/venues', GREEN)).body;
const plan = async (o: any = {}) => (await arjun.post('/matches', { venue_id: venue.id, ...SAT, player_ids: [rahul.id, priya.id, neha.id], ...o })).body;
const vote = (u: User, m: string, v: string) => u.put(`/matches/${m}/vote`, { vote: v });
const tally = (m: any) => ['in', 'out', 'pending'].map((v) => m.people.filter((p: any) => p.vote === v).length);

test('T10 T11 venues: friends see them, only the creator edits', async () => {
  assert.deepEqual(venue.rates, GREEN.rates);
  assert.equal((await arjun.post('/venues', { ...GREEN, map_url: 'https://example.com/map' })).body.error.message, 'Paste a Google Maps link.');
  assert.equal((await rahul.get('/venues')).body.venues[0].mine, false);
  assert.equal((await rahul.patch(`/venues/${venue.id}`, { name: 'Mine now' })).status, 404);
  assert.equal((await (await w.person('Stranger')).get('/venues')).body.venues.length, 0);
  assert.equal((await arjun.post('/venues', { name: 'X', rates: GREEN.rates })).status, 400);
  assert.equal((await arjun.post('/venues', { name: 'OK', rates: [1, 2, 3] })).status, 400);
  assert.equal((await arjun.post('/venues', { name: 'OK', rates: [50001, null, null, null, null, null, null] })).status, 400);
});

test('T12 T13 T14 T15 T25 plan, invite, vote', async () => {
  const m = await plan();
  assert.equal(m.est_rate, 1500); assert.equal(m.state, 'open'); assert.deepEqual(tally(m), [1, 0, 3]);
  await w.send();
  for (const u of [rahul, priya, neha]) assert.equal(w.pushedTo(u, 'match_invite').at(-1)!.data.body, 'Green Galaxy, Sat 2 Jan, 7:00 to 10:00 PM. Are you in?');
  await vote(rahul, m.id, 'in');
  assert.deepEqual(tally((await arjun.get(`/matches/${m.id}`)).body), [2, 0, 2]);
  await w.send();
  assert.equal(w.pushedTo(arjun, 'vote_changed').at(-1)!.data.title, 'Rahul is IN');
  const out = await vote(arjun, m.id, 'out');
  assert.equal(out.body.is_host, true); assert.equal(out.body.my_vote, 'out');
  // past midnight: the Saturday price, 3 hours
  const late = await plan({ start_at: '2027-01-02T22:00:00+05:30', end_at: '2027-01-03T01:00:00+05:30' });
  assert.equal(late.est_rate, 1500);
});

test('T16 changing your mind keeps the counts right', async () => {
  const m = await plan();
  for (const v of ['out', 'in', 'out']) {
    const r = await vote(priya, m.id, v);
    assert.deepEqual(tally(r.body), v === 'in' ? [2, 0, 2] : [1, 1, 2]);
  }
});

test('match limits', async () => {
  const e = async (o: any) => (await plan(o)).error?.message;
  assert.match(await e({ start_at: '2026-12-01T19:00:00+05:30', end_at: '2026-12-01T20:00:00+05:30' }), /15 minutes from now/);
  assert.match(await e({ end_at: '2027-01-02T19:20:00+05:30' }), /at least 30 minutes/);
  assert.match(await e({ end_at: '2027-01-03T08:00:00+05:30' }), /at most 12 hours/);
  assert.match(await e({ start_at: '2028-06-01T19:00:00+05:30', end_at: '2028-06-01T20:00:00+05:30' }), /within the next year/);
  const stranger = await w.person('Nobody');
  assert.equal((await arjun.post('/matches', { venue_id: venue.id, ...SAT, player_ids: [stranger.id] })).status, 403);
  assert.equal((await stranger.post('/matches', { venue_id: venue.id, ...SAT })).status, 400); // can't use a venue you can't see
  const m = await plan();
  assert.equal((await stranger.get(`/matches/${m.id}`)).status, 404);
  assert.equal((await vote(stranger, m.id, 'in')).status, 404);
  assert.equal((await rahul.patch(`/matches/${m.id}`, { note: 'hi' })).status, 403);
});

test('T18 T19 dropping out late tells the host at once; no votes after the start', async () => {
  const m = await plan(), t = w.now();
  await vote(priya, m.id, 'in'); await vote(rahul, m.id, 'in');
  w.at('2027-01-02T17:40:00+05:30');
  await vote(priya, m.id, 'out'); await w.send();
  const p = w.pushedTo(arjun, 'late_out').at(-1)!;
  assert.equal(p.data.title, 'Priya just dropped out'); assert.equal(p.data.body, 'Green Galaxy starts at 7:00 PM. 2 still in.');
  w.at('2027-01-02T19:00:00+05:30');
  const r = await vote(neha, m.id, 'in');
  assert.equal(r.status, 409); assert.equal(r.body.error.message, 'Voting closed when the match started.');
  w.at(t.toISOString());
});

test('T21 guests: everyone sees the name, only the host sees the phone', async () => {
  const m = await plan({ guests: [{ name: 'Amit', phone: '09811122233' }, { name: 'amit' }] });
  const guests = (x: any) => x.people.filter((p: any) => p.guest).map((p: any) => [p.name, p.phone, p.vote]);
  assert.deepEqual(guests(m), [['Amit', '+919811122233', 'in'], ['amit (2)', null, 'in']]);
  const seen = await rahul.get(`/matches/${m.id}`);
  assert.deepEqual(guests(seen.body), [['Amit', null, 'in'], ['amit (2)', null, 'in']]);
  assert.ok(!seen.text.includes('9811122233'));
  assert.equal((await rahul.post(`/matches/${m.id}/guests`, { name: 'Bob' })).status, 403);
  const more = (await arjun.post(`/matches/${m.id}/guests`, { name: 'Bob', payer_user_id: rahul.id })).body;
  const bob = more.people.find((p: any) => p.name === 'Bob');
  assert.equal(bob.payer_person_id, more.people.find((p: any) => p.user_id === rahul.id).id);
  assert.equal((await arjun.patch(`/matches/${m.id}/guests/${bob.id}`, { payer_user_id: null })).body.people.find((p: any) => p.id === bob.id).payer_person_id, null);
  assert.equal((await arjun.del(`/matches/${m.id}/guests/${bob.id}`)).body.people.filter((p: any) => p.guest).length, 2);
});

test('T22 T23 a new time asks everyone again; a new venue keeps the votes', async () => {
  const m = await plan();
  await vote(rahul, m.id, 'in'); await vote(priya, m.id, 'out');
  const v2 = (await arjun.post('/venues', { name: 'Blue Box', rates: Array(7).fill(1000) })).body;
  const r = (await arjun.patch(`/matches/${m.id}`, { version: m.version, venue_id: v2.id })).body;
  assert.deepEqual(tally(r), [2, 1, 1]); assert.equal(r.est_rate, 1000);
  const n = w.pushedTo(priya).length; await w.send();
  assert.equal(w.pushedTo(rahul, 'match_venue_changed').length, 1); assert.equal(w.pushedTo(priya, 'match_venue_changed').length, 0);
  void n;
  const stale = await arjun.patch(`/matches/${m.id}`, { version: m.version, note: 'x' });
  assert.equal(stale.status, 409); assert.equal(stale.body.match.venue.name, 'Blue Box');
  const moved = (await arjun.patch(`/matches/${m.id}`, { version: r.version, start_at: '2027-01-02T20:00:00+05:30', end_at: '2027-01-02T23:00:00+05:30' })).body;
  assert.deepEqual(tally(moved), [1, 0, 3]);
  await w.send();
  assert.equal(w.pushedTo(priya, 'match_time_changed').at(-1)!.data.title, 'New time: Sat 2 Jan, 8:00 PM');
  assert.ok(moved.history.some((h: any) => h.text === 'Arjun changed the time from 7:00 PM – 10:00 PM to 8:00 PM – 11:00 PM.'));
  // a vote made offline for the old time is not counted for the new one
  assert.equal((await rahul.put(`/matches/${m.id}/vote`, { vote: 'in', time_version: m.time_version })).body.error.code, 'time_changed');
});

test('T24 cancel: everyone not OUT is told, and nothing arrives later', async () => {
  const x = await world();
  try {
    const { arjun: a, by, id } = await exampleA(x, { friends: 3 });
    await by.Priya.put(`/matches/${id}/vote`, { vote: 'out' });
    await a.post(`/matches/${id}/cancel`, { reason: 'Rain all day.' });
    await x.send();
    assert.equal(x.pushedTo(by.Rahul, 'match_cancelled')[0].data.body, 'Green Galaxy, Sat 2 Jan. Rain all day.');
    assert.equal(x.pushedTo(by.Priya, 'match_cancelled').length, 0);
    const n = x.pushes.length;
    x.at('2027-01-02T16:30:00+05:30'); await x.runUntil('2027-01-02T22:30:00+05:30');
    assert.equal(x.pushes.length, n);
    assert.equal((await by.Rahul.put(`/matches/${id}/vote`, { vote: 'out' })).status, 409);
  } finally { await x.close(); }
});

test('removing a player takes the match away from them at once', async () => {
  const m = await plan();
  const p = m.people.find((x: any) => x.user_id === rahul.id);
  assert.equal((await arjun.del(`/matches/${m.id}/players/${p.id}`)).status, 200);
  await w.send();
  assert.equal(w.pushedTo(rahul, 'match_removed').length, 1);
  assert.equal((await rahul.get(`/matches/${m.id}`)).status, 404);
  assert.equal((await arjun.post(`/matches/${m.id}/players`, { player_ids: [rahul.id] })).body.people.length, 4);
});

test('nudge, once every 6 hours', async () => {
  const m = await plan(), t = w.now();
  await vote(rahul, m.id, 'in');
  assert.equal((await arjun.post(`/matches/${m.id}/nudge`)).status, 200); await w.send();
  assert.equal(w.pushedTo(neha, 'nudge').at(-1)!.data.title, 'Are you in, Neha?'); assert.equal(w.pushedTo(rahul, 'nudge').length, 0);
  assert.equal((await arjun.post(`/matches/${m.id}/nudge`)).status, 429);
  w.pass(6 * 3600_000); assert.equal((await arjun.post(`/matches/${m.id}/nudge`)).status, 200);
  w.at(t.toISOString());
});

test('sync sends only what changed', async () => {
  const one = (await rahul.get('/sync')).body;
  assert.ok(one.me && one.friends && one.venues && one.matches);
  const two = (await rahul.get(`/sync?since=${one.cursor}`)).body;
  assert.deepEqual(Object.keys(two).sort(), ['cursor', 'time']);
  await plan();
  const three = (await rahul.get(`/sync?since=${one.cursor}`)).body;
  assert.ok(three.matches && !three.venues && !three.friends);
});
