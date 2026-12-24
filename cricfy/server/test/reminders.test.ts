import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { bill, exampleA, GREEN, photo, world, type World } from './help.ts';
import { fcm } from '../src/push.ts';
import { fmtDate, fmtTime } from '../src/rules.ts';

const run = (name: string, f: (w: World) => Promise<void>) => test(name, async () => { const w = await world(); try { await f(w); } finally { await w.close(); } });
const times = (l: { at: Date }[]) => l.map((p) => `${fmtDate(p.at).split(' ')[0]} ${fmtTime(p.at)}`);

run('T44 T45 T46 the 2-hour and 1-hour reminders', async (w) => {
  const { arjun, by, id } = await exampleA(w, { friends: 4 });
  await by.Priya.put(`/matches/${id}/vote`, { vote: 'out' });
  const late = await w.person('Late'); await w.befriend(arjun, late);
  await arjun.post(`/matches/${id}/players`, { player_ids: [late.id] });
  await arjun.put(`/matches/${id}/vote`, { vote: 'out' }); // the host is still told
  w.at('2027-01-02T16:50:00+05:30'); await w.runUntil('2027-01-02T18:30:00+05:30');
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'match_2h')), ['Sat 5:00 PM']);
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'match_1h')), ['Sat 6:00 PM']);
  assert.equal(w.pushedTo(by.Rahul, 'match_2h')[0].data.title, 'Match in 2 hours. Be on time!');
  assert.equal(w.pushedTo(by.Rahul, 'match_2h')[0].ttl, 3600);
  assert.equal(w.pushedTo(arjun, 'match_2h').length, 1);
  assert.equal(w.pushedTo(by.Priya, 'match_2h').length + w.pushedTo(by.Priya, 'match_1h').length, 0);
  assert.equal(w.pushedTo(late, 'match_2h')[0].data.title, 'Match in 2 hours. Are you in?');
  assert.equal(w.pushedTo(late, 'match_2h')[0].data.ask, 'true');
});

run('T47 a match 90 minutes away gets only the 1-hour reminder', async (w) => {
  const { arjun, by } = await exampleA(w, { friends: 1 });
  w.at('2027-01-05T17:30:00+05:30');
  const v = (await arjun.get('/venues')).body.venues[0];
  await arjun.post('/matches', { venue_id: v.id, start_at: '2027-01-05T19:00:00+05:30', end_at: '2027-01-05T20:00:00+05:30', player_ids: [by.Rahul.id] });
  await w.send();
  assert.equal(w.pushedTo(by.Rahul, 'match_invite').at(-1)!.data.title, "Arjun's match starts in 90 min");
  await w.runUntil('2027-01-05T19:00:00+05:30');
  assert.equal(w.pushedTo(by.Rahul, 'match_2h').length, 0); assert.equal(w.pushedTo(by.Rahul, 'match_1h').length, 1);
});

run('T48 example I, minute by minute', async (w) => {
  const { arjun, by, id, match } = await exampleA(w);
  w.at('2027-01-02T16:55:00+05:30'); await w.runUntil('2027-01-02T22:15:00+05:30');
  assert.deepEqual(times(w.pushedTo(arjun, 'add_cost')), ['Sat 10:00 PM']);
  await arjun.put(`/matches/${id}/bill`, bill(await match())); await w.send();
  await arjun.post(`/dues/${(await match()).dues.find((d: any) => d.name === 'Neha').id}/mark-paid`, { method: 'cash' });
  await w.runUntil('2027-01-04T08:05:00+05:30');
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'bill_posted')), ['Sat 10:15 PM']);
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'pay_reminder')), ['Sun 8:00 AM', 'Sun 10:00 AM', 'Sun 12:00 PM', 'Sun 2:00 PM', 'Sun 4:00 PM', 'Sun 6:00 PM', 'Sun 8:00 PM', 'Sun 10:00 PM', 'Mon 8:00 AM']);
  assert.equal(w.pushedTo(by.Neha, 'pay_reminder').length, 0);
  const p = w.pushedTo(by.Rahul, 'pay_reminder')[0];
  assert.equal(p.data.title, 'Kindly pay ₹450 to Arjun'); assert.equal(p.data.upi_id, 'arjun@okbank'); assert.equal(p.data.amount, '450'); assert.equal(p.ttl, 7200);
});

run('T49 with quiet hours off, the 12:15 AM reminder arrives', async (w) => {
  const { arjun, by, id, match } = await exampleA(w, { friends: 2 });
  await by.Rahul.patch('/me', { quiet_hours: false });
  w.at('2027-01-02T22:15:00+05:30');
  await arjun.put(`/matches/${id}/bill`, bill(await match()));
  await w.runUntil('2027-01-03T04:20:00+05:30');
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'pay_reminder')), ['Sun 12:15 AM', 'Sun 2:15 AM', 'Sun 4:15 AM']);
  assert.equal(w.pushedTo(by.Priya, 'pay_reminder').length, 0);
});

run('T51 T52 proof stops reminders; a rejection starts them again 2 hours later; pausing', async (w) => {
  const { arjun, by, id, match } = await exampleA(w, { friends: 2 });
  w.at('2027-01-02T22:15:00+05:30');
  const m = (await arjun.put(`/matches/${id}/bill`, bill(await match()))).body, did = m.dues.find((d: any) => d.name === 'Rahul').id;
  await w.runUntil('2027-01-03T07:59:00+05:30');
  await by.Rahul.post(`/dues/${did}/proofs`, photo());
  await w.runUntil('2027-01-03T11:30:00+05:30');
  assert.equal(w.pushedTo(by.Rahul, 'pay_reminder').length, 0); assert.equal(w.pushedTo(by.Priya, 'pay_reminder').length, 2);
  await arjun.post(`/proofs/${(await match()).dues.find((d: any) => d.name === 'Rahul').proofs[0].id}/reject`, { reason: 'Wrong amount' });
  await w.runUntil('2027-01-03T14:00:00+05:30');
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'pay_reminder')), ['Sun 1:30 PM']);
  await arjun.patch(`/dues/${did}`, { reminders_paused: true }); await w.runUntil('2027-01-03T20:00:00+05:30');
  assert.equal(w.pushedTo(by.Rahul, 'pay_reminder').length, 1);
});

run('T56 the job stops for 10 minutes: nothing twice, nothing lost; 25 minutes late is too late', async (w) => {
  const { by } = await exampleA(w, { friends: 2 });
  w.at('2027-01-02T16:58:00+05:30'); await w.tick();
  w.at('2027-01-02T17:09:00+05:30'); await Promise.all([w.tick(), w.tick(), w.tick()]);
  await w.runUntil('2027-01-02T17:40:00+05:30');
  assert.equal(w.pushedTo(by.Rahul, 'match_2h').length, 1);
  w.at('2027-01-02T18:25:00+05:30'); await w.tick();
  assert.equal(w.pushedTo(by.Rahul, 'match_1h').length, 0);
});

run('owing for two matches sends one message with the total', async (w) => {
  const { arjun, by, id, match, venue } = await exampleA(w, { friends: 1, guests: [] });
  const two = (await arjun.post('/matches', { venue_id: venue.id, start_at: '2027-01-02T10:00:00+05:30', end_at: '2027-01-02T12:00:00+05:30', player_ids: [by.Rahul.id] })).body;
  await by.Rahul.put(`/matches/${two.id}/vote`, { vote: 'in' });
  w.at('2027-01-02T22:15:00+05:30');
  await arjun.put(`/matches/${id}/bill`, bill(await match()));
  await arjun.put(`/matches/${two.id}/bill`, bill((await arjun.get(`/matches/${two.id}`)).body));
  await w.runUntil('2027-01-03T08:01:00+05:30');
  const p = w.pushedTo(by.Rahul, 'pay_reminder');
  assert.equal(p.length, 1); assert.equal(p[0].data.title, 'You have ₹3,750 left to pay'); assert.equal(p[0].data.body, 'For 2 matches. Tap to see each one.');
});

run('a moved match gets new reminders; the host is asked for the cost again next morning', async (w) => {
  const { arjun, by, id, match } = await exampleA(w, { friends: 1 });
  w.at('2027-01-02T17:00:00+05:30'); await w.tick();
  await arjun.patch(`/matches/${id}`, { version: (await match()).version, start_at: '2027-01-02T20:00:00+05:30', end_at: '2027-01-02T23:00:00+05:30' });
  await by.Rahul.put(`/matches/${id}/vote`, { vote: 'in' });
  await w.runUntil('2027-01-02T19:30:00+05:30');
  assert.deepEqual(times(w.pushedTo(by.Rahul, 'match_2h')), ['Sat 5:00 PM', 'Sat 6:00 PM']); assert.deepEqual(times(w.pushedTo(by.Rahul, 'match_1h')), ['Sat 7:00 PM']);
  w.at('2027-01-02T22:58:00+05:30'); await w.runUntil('2027-01-02T23:10:00+05:30');
  w.at('2027-01-03T09:55:00+05:30'); await w.runUntil('2027-01-03T10:10:00+05:30');
  assert.deepEqual(times(w.pushedTo(arjun, 'add_cost')), ['Sat 11:00 PM', 'Sun 10:00 AM']);
});

run('a failed push is tried after 1, 5 and 15 minutes; a dead token is forgotten', async (w) => {
  const a = await w.person('Aa'), b = await w.person('Bb'), start = w.now().toISOString();
  w.state.answer = 'retry'; await a.post('/friends/requests', { user_id: b.id });
  const tries = async () => (await w.sql`select attempts, pushed_at from events where user_id = ${b.id}`)[0];
  await w.send(); await w.runUntil(new Date(+new Date(start) + 40 * 60_000).toISOString());
  assert.equal((await tries()).attempts, 4); assert.ok((await tries()).pushed_at);
  w.state.answer = 'gone'; await b.post('/events/test'); await w.send();
  assert.equal((await w.sql`select push_token from sessions where user_id = ${b.id}`)[0].push_token, null);
  assert.equal((await b.get('/events')).body.events.length, 2);
});

test('FCM: the message has the shape Google asks for', async () => {
  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const sent: any[] = [];
  const http = (async (url: string, init: any) => {
    sent.push({ url, init });
    if (url.includes('oauth2')) return Response.json({ access_token: 'tok', expires_in: 3600 });
    return sent.length === 4 ? new Response('{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}', { status: 404 }) : Response.json({ name: 'x' });
  }) as any;
  const p = fcm(JSON.stringify({ client_email: 'a@b', project_id: 'proj', private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }) }), http);
  assert.equal(await p.send('dev', { type: 'match_2h' }, 3600), 'ok');
  assert.equal(sent[1].url, 'https://fcm.googleapis.com/v1/projects/proj/messages:send');
  assert.deepEqual(JSON.parse(sent[1].init.body), { message: { token: 'dev', data: { type: 'match_2h' }, android: { priority: 'HIGH', ttl: '3600s' } } });
  assert.equal(await p.send('dev', {}, 60), 'ok'); assert.equal(sent.length, 3); // the Google login is reused
  assert.equal(await p.send('dev', {}, 60), 'gone');
});
void GREEN;
