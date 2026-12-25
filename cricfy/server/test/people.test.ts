import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { exampleA, bill, world } from './help.ts';

const w = await world();
after(() => w.close());
const good = { name: 'Asha Rao', username: 'asha_r', age: 30, phone: '9876543210', upi_id: 'asha@okbank', password: 'cover-drive-77' };

test('T1 sign up', async () => {
  const r = await w.call(null, 'POST', '/auth/signup', good);
  assert.equal(r.status, 201);
  assert.match(r.body.recovery_code, /^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);
  assert.equal(r.body.me.phone, '+919876543210');
  assert.equal((await w.call(r.body.token, 'GET', '/me')).body.username, 'asha_r');
  assert.ok(!r.text.includes('hash'));
});

test('T2 each mistake has its own message', async () => {
  const wrong = async (x: object) => (await w.call(null, 'POST', '/auth/signup', { ...good, username: 'new_one', ...x })).body.error;
  assert.deepEqual(await wrong({ username: 'ASHA_R' }), { code: 'username_taken', message: 'That username is taken.', field: 'username' });
  assert.equal((await wrong({ age: 17 })).message, 'You need to be 18 or older to join.');
  assert.equal((await wrong({ upi_id: 'rahul' })).message, 'Check your UPI ID. It looks like name@bank.');
  assert.equal((await wrong({ phone: '5876543210' })).message, 'Enter a 10-digit mobile number.');
  assert.equal((await wrong({ password: 'short' })).message, 'Use at least 8 characters.');
  assert.equal((await wrong({ password: 'password1' })).field, 'password');
  assert.equal((await w.call(null, 'GET', '/usernames/asha_r')).body.free, false);
  assert.equal((await w.call(null, 'GET', '/usernames/nobody_yet')).body.free, true);
});

test('T4 T5 log in on two phones; five wrong tries lock it for 15 minutes', async () => {
  const p = await w.person('Lok');
  const login = (password: string) => w.call(null, 'POST', '/auth/login', { username: 'Lok_T', password });
  const second = await login('cover-drive-77');
  assert.equal(second.status, 200);
  assert.equal((await p.get('/me')).status, 200);
  assert.equal((await w.call(second.body.token, 'GET', '/me')).status, 200);
  for (let i = 0; i < 5; i++) assert.equal((await login('wrong-one')).body.error.message, "That username and password don't match.");
  assert.equal((await login('cover-drive-77')).status, 429);
  w.pass(14 * 60_000); assert.equal((await login('cover-drive-77')).status, 429);
  w.pass(61_000); assert.equal((await login('cover-drive-77')).status, 200);
  assert.equal((await w.call(null, 'POST', '/auth/login', { username: 'ghost', password: 'whatever1' })).body.error.message, "That username and password don't match.");
});

test('T6 recovery code', async () => {
  const p = await w.person('Rec');
  const go = (code: string) => w.call(null, 'POST', '/auth/recover', { username: 'rec_t', recovery_code: code, password: 'square-cut-88' });
  assert.equal((await go('AAAA-AAAA-AAAA')).status, 401);
  const r = await go(p.code.toLowerCase().replace(/-/g, ' '));
  assert.equal(r.status, 200);
  assert.notEqual(r.body.recovery_code, p.code);
  assert.equal((await p.get('/me')).status, 401); // the other phone is logged out
  assert.equal((await go(p.code)).status, 401); // the old code is dead
  assert.equal((await w.call(null, 'POST', '/auth/login', { username: 'rec_t', password: 'cover-drive-77' })).status, 401);
  assert.equal((await w.call(null, 'POST', '/auth/login', { username: 'rec_t', password: 'square-cut-88' })).status, 200);
});

test('T7 friend request and accept, and who sees the phone number', async () => {
  const [a, r] = [await w.person('Arj'), await w.person('Rah')];
  assert.equal((await r.post('/friends/requests', { user_id: a.id })).body.friend, 'requested');
  await w.send();
  assert.equal(w.pushedTo(a, 'friend_request')[0].data.title, 'Rah wants to be friends');
  assert.equal((await a.get('/friends')).body.received.length, 1);
  assert.equal((await a.get(`/users/${r.id}`)).body.phone, null);
  assert.equal((await a.post(`/friends/requests/${r.id}/accept`)).body.friend, 'friends');
  await w.send();
  assert.equal(w.pushedTo(r, 'friend_accepted')[0].data.title, 'You and Arj are friends');
  assert.match((await a.get(`/users/${r.id}`)).body.phone, /^\+91/);
  await a.del(`/friends/${r.id}`);
  assert.equal((await r.get(`/users/${a.id}`)).body.friend, 'none');
});

test('T8 two requests at the same moment make one friendship', async () => {
  for (let i = 0; i < 5; i++) {
    const [a, b] = [await w.person(`Aa${'x'.repeat(i)}`), await w.person(`Bb${'x'.repeat(i)}`)];
    const both = await Promise.all([a.post('/friends/requests', { user_id: b.id }), b.post('/friends/requests', { user_id: a.id })]);
    assert.ok(both.every((r) => r.status === 200));
    assert.equal((await a.get('/friends')).body.friends.length, 1);
    assert.equal((await b.get('/friends')).body.friends.length, 1);
  }
});

test('T9 search never gives away age, phone or UPI ID; % is not a wildcard', async () => {
  const [a, n] = [await w.person('Seeker'), await w.person('Nehal Shah')];
  const r = await a.get('/users?q=neha');
  assert.deepEqual(Object.keys(r.body.users[0]).sort(), ['avatar', 'friend', 'id', 'name', 'username']);
  assert.equal(r.body.users[0].id, n.id);
  assert.equal((await a.get('/users?q=%25%25')).body.users.length, 0);
  assert.equal((await a.get('/users?q=n')).body.users.length, 0);
});

test('a decline is quiet for 7 days, even if the request is taken back', async () => {
  const [a, b] = [await w.person('Asker'), await w.person('Decliner')];
  const ask = () => a.post('/friends/requests', { user_id: b.id });
  await ask(); await b.post(`/friends/requests/${a.id}/decline`);
  assert.equal((await a.get('/friends')).body.sent.length, 1);
  assert.equal((await b.get('/friends')).body.received.length, 0);
  await a.del(`/friends/${b.id}`);
  assert.equal((await a.get('/friends')).body.sent.length, 0);
  await ask();
  assert.equal((await b.get('/friends')).body.received.length, 0);
  w.pass(7 * 86400_000 + 1000);
  await ask();
  assert.equal((await b.get('/friends')).body.received.length, 1);
});

test('a blocked person cannot find, ask or see you', async () => {
  const [a, b] = [await w.person('Blocker'), await w.person('Pest')];
  await w.befriend(a, b);
  await a.put(`/blocks/${b.id}`);
  assert.equal((await b.get('/users?q=blocker')).body.users.length, 0);
  assert.equal((await b.get(`/users/${a.id}`)).status, 404);
  assert.equal((await b.post('/friends/requests', { user_id: a.id })).status, 404);
  assert.equal((await a.get('/friends')).body.friends.length, 0);
  await a.del(`/blocks/${b.id}`);
  assert.equal((await b.get(`/users/${a.id}`)).status, 200);
});

test('a new UPI ID needs the password; log out everywhere', async () => {
  const a = await w.person('Upi');
  assert.equal((await a.patch('/me', { upi_id: 'new@bank' })).body.error.code, 'wrong_password');
  assert.equal((await a.patch('/me', { upi_id: 'new@bank', password: 'cover-drive-77' })).body.upi_id, 'new@bank');
  assert.equal((await a.patch('/me', { name: 'Upendra' })).body.name, 'Upendra');
  const other = (await w.call(null, 'POST', '/auth/login', { username: 'upi_t', password: 'cover-drive-77' })).body.token;
  await a.post('/auth/logout', { all: true });
  assert.equal((await w.call(other, 'GET', '/me')).status, 401);
});

test('the same retry key gives the same answer and makes one venue', async () => {
  const a = await w.person('Retry'), key = { 'idempotency-key': crypto.randomUUID() }, v = { name: 'Turf', rates: Array(7).fill(null) };
  const one = await a.post('/venues', v, key), two = await a.post('/venues', v, key);
  assert.equal(two.status, 201); assert.equal(one.body.id, two.body.id);
  assert.equal((await a.get('/venues')).body.venues.length, 1);
  const k2 = { 'idempotency-key': crypto.randomUUID() };
  await Promise.all([1, 2, 3, 4].map(() => a.post('/venues', v, k2)));
  assert.equal((await a.get('/venues')).body.venues.length, 2);
});

test('T68 delete an account: personal data goes, totals stay', async () => {
  const x = await world();
  try {
    const { arjun, id, match, by } = await exampleA(x);
    x.at('2027-01-02T22:15:00+05:30');
    await arjun.put(`/matches/${id}/bill`, bill(await match()));
    const before = await match();
    const refuse = await by.Rahul.del('/me', { password: 'cover-drive-77' });
    assert.equal(refuse.status, 409); assert.equal(refuse.body.matches.length, 1);
    assert.equal((await by.Rahul.del('/me', { password: 'nope-nope', anyway: true })).status, 403);
    assert.equal((await by.Rahul.del('/me', { password: 'cover-drive-77', anyway: true })).status, 200);
    const [u] = await x.sql`select * from users where id = ${by.Rahul.id}`;
    assert.deepEqual([u.age, u.phone, u.upi_id, u.password_hash, u.name], [null, null, null, null, 'Deleted player']);
    const m = await match();
    assert.equal(m.bill.total, before.bill.total);
    assert.deepEqual(m.people.map((p: any) => p.share), before.people.map((p: any) => p.share));
    assert.ok(m.people.some((p: any) => p.name === 'Deleted player' && p.username === null));
    assert.equal((await by.Rahul.get('/me')).status, 401);
    // the host leaving takes their UPI ID away from everyone, including old notifications
    await arjun.del('/me', { password: 'cover-drive-77', anyway: true });
    const left = await x.sql`select (select count(*) from bills where host_upi_id like '%@%')::int as b, (select count(*) from events where data::text like '%arjun@%')::int as e`;
    assert.deepEqual({ ...left[0] }, { b: 0, e: 0 });
  } finally { await x.close(); }
});

test('strangers get nothing', async () => {
  assert.equal((await w.call(null, 'GET', '/me')).status, 401);
  assert.equal((await w.call('A'.repeat(43), 'GET', '/sync')).status, 401);
  assert.equal((await w.call(null, 'POST', '/jobs/tick')).status, 404);
  assert.equal((await w.call(null, 'POST', '/jobs/tick', {}, { 'x-job-secret': 'job-secret' })).status, 200);
  assert.equal((await w.call(null, 'GET', '/health')).body.ok, true);
});

test('no table can be read past the server, even where the host gives tables a web address', async () => {
  const rows = await w.sql`select c.relname, c.relrowsecurity as locked from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and c.relkind in ('r','p')`;
  assert.ok(rows.length > 12);
  assert.deepEqual(rows.filter((r: any) => !r.locked).map((r: any) => r.relname), []);
  assert.equal((await w.sql`select 1 from pg_policies where schemaname = 'public'`).length, 0);
});
