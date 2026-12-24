import { Hono } from 'hono';
import { bad, brake, cleanRecovery, conflict, AppError, b64url, hashSecret, hex, limit, notFound, random, recoveryCode, sha256, tooMany, verifySecret, type Services, type Tx } from './core.ts';
import { COMMON_PASSWORDS } from './common-passwords.ts';
import { config } from './config.ts';
import { flush, tell } from './events.ts';
import { address, body, id, type C, type Vars } from './http.ts';
import { cleanAge, cleanImage, cleanName, cleanPhone, cleanUpi, cleanUsername, DAY } from './rules.ts';
import { card, me } from './views.ts';

const WRONG = "That username and password don't match.";
const message = {
  name: 'Enter your name, 2 to 40 letters.',
  username: 'Use 3 to 20 letters, numbers or _.',
  taken: 'That username is taken.',
  age: `You need to be ${config.MIN_AGE} or older to join.`,
  upi: 'Check your UPI ID. It looks like name@bank.',
  phone: 'Enter a 10-digit mobile number.',
  password: 'Use at least 8 characters.',
};
const need = <T>(v: T | null, text: string, field: string): T => { if (v === null) throw bad(text, field); return v; };
function password(v: unknown): string {
  if (typeof v !== 'string' || [...v].length < 8) throw bad(message.password, 'password');
  if ([...v].length > 72) throw bad('Use at most 72 characters.', 'password');
  if (COMMON_PASSWORDS.has(v.toLowerCase())) throw bad('That password is too easy to guess. Try another.', 'password');
  return v;
}

async function newSession(tx: Tx | Services['sql'], user: string, device: unknown, now: Date) {
  const token = b64url(random(32));
  await tx`insert into sessions (user_id, token_hash, device_name, last_seen_at, expires_at)
    values (${user}, ${Buffer.from(await sha256(token))}, ${typeof device === 'string' ? device.slice(0, 80) : null}, ${now}, ${new Date(now.getTime() + config.SESSION_DAYS * DAY)})`;
  return token;
}
const DUMMY = '$argon2id$v=19$m=19456,t=2,p=1$c29tZXNhbHRzb21lc2FsdA$k3aUqYvWQ1kC2mGxk0N7Q3fJm2s1v5yq0h7cQe9m1uE';

// ---------- before logging in ----------

export const open = new Hono<Vars>();

open.get('/usernames/:name', async (c) => {
  const s = c.get('s');
  await limit(s.sql, s.now(), `names:${address(c)}`, 20, 60);
  const name = cleanUsername(c.req.param('name'));
  if (!name) return c.json({ free: false, message: message.username });
  const [taken] = await s.sql`select 1 from users where username = ${name}`;
  return c.json({ free: !taken, message: taken ? message.taken : null });
});

open.post('/auth/signup', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now();
  const name = need(cleanName(b.name), message.name, 'name');
  const username = need(cleanUsername(b.username), message.username, 'username');
  const age = need(cleanAge(b.age), message.age, 'age');
  const phone = need(cleanPhone(b.phone), message.phone, 'phone');
  const upi = need(cleanUpi(b.upi_id), message.upi, 'upi_id');
  const pass = password(b.password);
  const [taken] = await s.sql`select 1 from users where username = ${username}`;
  if (taken) throw new AppError(409, 'username_taken', message.taken, 'username');
  if (!s.env.TEST_CLOCK) await limit(s.sql, now, `signup:${address(c)}`, 5, 3600, 'Too many new accounts from here. Try again in an hour.');
  const code = recoveryCode();
  const [ph, rh] = await Promise.all([hashSecret(pass), hashSecret(code)]);
  return s.sql.begin(async (tx) => {
    const [u] = await tx`insert into users (username, name, age, phone, upi_id, password_hash, recovery_hash, created_at, age_checked_at)
      values (${username}, ${name}, ${age}, ${phone}, ${upi}, ${ph}, ${rh}, ${now}, ${now}) on conflict (username) do nothing returning *`;
    if (!u) throw new AppError(409, 'username_taken', message.taken, 'username');
    return c.json({ token: await newSession(tx, u.id, b.device_name, now), recovery_code: code, me: me(u, now) }, 201);
  });
});

/** Five wrong tries, then a 15-minute wait, even for the right password. */
async function guard(s: Services, key: string, now: Date) {
  const [r] = await s.sql`select count, resets_at from rate_limits where key = ${key} and resets_at > ${now}`;
  if (r && r.count >= 5) throw tooMany(`Too many tries. Try again in ${Math.max(1, Math.ceil((r.resets_at - now.getTime()) / 60_000))} minutes.`);
}
const miss = (s: Services, key: string, now: Date) => s.sql`
  insert into rate_limits as r (key, count, resets_at) values (${key}, 1, ${new Date(now.getTime() + 900_000)})
  on conflict (key) do update set count = case when r.resets_at <= ${now} then 1 else r.count + 1 end,
    resets_at = case when r.resets_at <= ${now} or r.count >= 4 then ${new Date(now.getTime() + 900_000)} else r.resets_at end`;

open.post('/auth/login', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now();
  const username = typeof b.username === 'string' ? b.username.trim().toLowerCase().slice(0, 40) : '';
  const key = `login:${username}`;
  brake(`login:${address(c)}`, s.env.TEST_CLOCK ? 10_000 : 30);
  await guard(s, key, now);
  const [u] = await s.sql`select * from users where username = ${username} and deleted_at is null`;
  const ok = await verifySecret(typeof b.password === 'string' ? b.password : '', u?.password_hash ?? DUMMY);
  if (!u || !ok) {
    await miss(s, key, now);
    throw new AppError(401, 'wrong_login', WRONG);
  }
  await s.sql`delete from rate_limits where key = ${key}`;
  return c.json({ token: await newSession(s.sql, u.id, b.device_name, now), me: me(u, now) });
});

open.post('/auth/recover', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now();
  if (!s.env.TEST_CLOCK) await limit(s.sql, now, `recover:${address(c)}`, 5, 3600);
  const username = cleanUsername(b.username) ?? '';
  await limit(s.sql, now, `recover-name:${username}`, 5, 3600);
  const pass = password(b.password);
  const [u] = await s.sql`select * from users where username = ${username} and deleted_at is null`;
  const ok = await verifySecret(cleanRecovery(b.recovery_code) || 'x', u?.recovery_hash ?? DUMMY);
  if (!u || !ok) throw new AppError(401, 'wrong_code', "That username and recovery code don't match.");
  const code = recoveryCode();
  const [ph, rh] = await Promise.all([hashSecret(pass), hashSecret(code)]);
  return s.sql.begin(async (tx) => {
    const [n] = await tx`update users set password_hash = ${ph}, recovery_hash = ${rh} where id = ${u.id} and recovery_hash = ${u.recovery_hash} returning id`;
    if (!n) throw new AppError(401, 'wrong_code', "That username and recovery code don't match.");
    await tx`delete from sessions where user_id = ${u.id}`;
    await tx`delete from rate_limits where key = ${`login:${username}`}`;
    return c.json({ token: await newSession(tx, u.id, b.device_name, now), recovery_code: code, me: me(u, now) });
  });
});

// ---------- your own account ----------

export const people = new Hono<Vars>();

people.post('/auth/logout', async (c) => {
  const s = c.get('s'), b = await body(c);
  if (b.all) await s.sql`delete from sessions where user_id = ${c.get('user').id}`;
  else await s.sql`delete from sessions where id = ${c.get('session')}`;
  return c.json({ ok: true });
});

const owedPeople = async (s: Services, user: string) => {
  const [r] = await s.sql`select count(*)::int as n from dues d join matches m on m.id = d.match_id
    where m.host_id = ${user} and m.status = 'settling' and d.amount - d.confirmed_amount + d.returned_amount > 0`;
  return r.n as number;
};
export const loadMe = async (s: Services, u: any) => {
  const [r] = await s.sql`select count(*)::int as n from match_people p join matches m on m.id = p.match_id
    where p.user_id = ${u.id} and p.vote = 'in' and m.status <> 'cancelled' and m.start_at <= ${s.now()}`;
  return { ...me(u, s.now()), matches_played: r.n, people_owing: await owedPeople(s, u.id) };
};
people.get('/me', async (c) => c.json(await loadMe(c.get('s'), c.get('user'))));

async function checkPassword(c: C, given: unknown) {
  const s = c.get('s'), u = c.get('user'), key = `confirm:${u.id}`, now = s.now();
  await guard(s, key, now);
  if (!(await verifySecret(typeof given === 'string' ? given : '', u.password_hash))) {
    await miss(s, key, now);
    throw new AppError(403, 'wrong_password', "That password isn't right.", 'password');
  }
}

people.patch('/me', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now();
  const set: Record<string, any> = {};
  if ('name' in b) set.name = need(cleanName(b.name), message.name, 'name');
  if ('age' in b) { set.age = need(cleanAge(b.age), message.age, 'age'); set.age_checked_at = now; }
  if ('phone' in b) set.phone = need(cleanPhone(b.phone), message.phone, 'phone');
  if ('quiet_hours' in b) set.quiet_hours = b.quiet_hours === true;
  if ('username' in b && cleanUsername(b.username) !== u.username) throw bad("The username can't be changed.", 'username');
  let newUpi: string | null = null;
  if ('upi_id' in b) {
    const upi = need(cleanUpi(b.upi_id), message.upi, 'upi_id');
    if (upi !== u.upi_id) { await checkPassword(c, b.password); set.upi_id = newUpi = upi; }
  }
  if (!Object.keys(set).length) return c.json(await loadMe(s, u));
  const fresh = await s.sql.begin(async (tx) => {
    const [n] = await tx`update users set ${tx(set)} where id = ${u.id} returning *`;
    // 14.6: a posted bill keeps its UPI ID unless the host says otherwise.
    if (newUpi && b.apply_to_open_bills === true) {
      const ms = await tx`select m.id, m.venue_name, m.start_at, m.end_at from matches m where m.host_id = ${u.id} and m.status = 'settling' order by m.id for update`;
      for (const m of ms) {
        const owing = await tx`select p.user_id from dues d join match_people p on p.id = d.payer_person_id
          where d.match_id = ${m.id} and d.amount - d.confirmed_amount + d.returned_amount > 0`;
        if (!owing.length) continue;
        await tx`update bills set host_upi_id = ${newUpi}, upi_changed_at = ${now} where match_id = ${m.id}`;
        await tx`update matches set version = version + 1 where id = ${m.id}`;
        await tx`insert into match_history (match_id, actor_id, action, at) values (${m.id}, ${u.id}, 'upi', ${now})`;
        await tell(tx, now, owing.filter((o) => o.user_id).map((o) => ({
          to: o.user_id, type: 'upi_changed' as const, match: m.id, actor: u.id, v: { host: n.name, venue: m.venue_name, start: m.start_at, end: m.end_at },
        })));
      }
    }
    return n;
  });
  flush(s);
  return c.json(await loadMe(s, fresh));
});

people.put('/me/avatar', async (c) => {
  const s = c.get('s'), u = c.get('user');
  await limit(s.sql, s.now(), `upload:${u.id}`, 20, 3600);
  const image = await picture(c);
  const path = `avatars/${hex(random(16))}`;
  await s.files.put(path, image.type, image.bytes);
  const [n] = await s.sql`update users set avatar_path = ${path} where id = ${u.id} returning *`;
  if (u.avatar_path) await s.files.remove([u.avatar_path]);
  return c.json(await loadMe(s, n));
});
people.delete('/me/avatar', async (c) => {
  const s = c.get('s'), u = c.get('user');
  const [n] = await s.sql`update users set avatar_path = null where id = ${u.id} returning *`;
  if (u.avatar_path) await s.files.remove([u.avatar_path]);
  return c.json(await loadMe(s, n));
});

/** Reads the uploaded `image`, checks what it really is, and writes it again without hidden data. */
export async function picture(c: C) {
  if (Number(c.req.header('content-length') ?? 0) > config.MAX_UPLOAD_BYTES + 20_000) throw bad('That picture is over 5 MB.', 'image');
  const f = (await c.req.parseBody().catch(() => ({}) as any)).image;
  if (!f || typeof f === 'string') throw bad('Add a picture first.', 'image');
  if (f.size > config.MAX_UPLOAD_BYTES) throw bad('That picture is over 5 MB.', 'image');
  const image = cleanImage(new Uint8Array(await f.arrayBuffer()));
  if (!image) throw bad('Use a JPEG, PNG or WebP picture.', 'image');
  return image;
}

people.put('/me/push-token', async (c) => {
  const s = c.get('s'), b = await body(c);
  const t = b.token === null ? null : typeof b.token === 'string' && b.token.length <= 4096 ? b.token : undefined;
  if (t === undefined) throw bad('That push token is not valid.');
  await s.sql.begin(async (tx) => {
    if (t) await tx`update sessions set push_token = null where push_token = ${t} and id <> ${c.get('session')}`;
    await tx`update sessions set push_token = ${t} where id = ${c.get('session')}`;
  });
  return c.json({ ok: true, push_ready: s.push.ready });
});

people.delete('/me', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now();
  await checkPassword(c, b.password);
  const openMoney = await s.sql`
    select distinct m.id, m.venue_name, m.start_at, m.host_id = ${u.id} as hosting from dues d join matches m on m.id = d.match_id
    join match_people p on p.id = d.payer_person_id
    where (m.host_id = ${u.id} or p.user_id = ${u.id}) and d.amount - d.confirmed_amount + d.returned_amount <> 0`;
  if (openMoney.length && b.anyway !== true)
    throw conflict('open_money', 'Some matches still have money to settle.', { matches: openMoney });
  const paths = await s.sql.begin(async (tx) => {
    // Matches that haven't started are cancelled if hosted, and left if not.
    const hosted = await tx`select * from matches where host_id = ${u.id} and status = 'open' and start_at > ${now} for update`;
    for (const m of hosted) {
      await tx`update matches set status = 'cancelled', cancelled_at = ${now}, cancel_reason = 'The host left the app.', version = version + 1 where id = ${m.id}`;
      const to = await tx`select user_id from match_people where match_id = ${m.id} and user_id is not null and user_id <> ${u.id} and vote <> 'out'`;
      await tell(tx, now, to.map((p) => ({ to: p.user_id, type: 'match_cancelled' as const, match: m.id, v: { venue: m.venue_name, start: m.start_at, reason: 'The host left the app.' } })));
    }
    const leaving = await tx`select p.id from match_people p join matches m on m.id = p.match_id
      where p.user_id = ${u.id} and m.host_id <> ${u.id} and m.status = 'open' and m.start_at > ${now}`;
    const ids = leaving.map((p) => p.id);
    await tx`update match_people set payer_id = null where payer_id = any(${ids}::uuid[])`;
    await tx`delete from match_people where id = any(${ids}::uuid[])`;
    // Pictures: the ones this person sent, and the ones sent to them.
    const pics = await tx`select p.image_path from proofs p join dues d on d.id = p.due_id join matches m on m.id = d.match_id
      where p.image_path is not null and (p.submitted_by = ${u.id} or m.host_id = ${u.id})`;
    await tx`update proofs p set image_path = null, reference_no = null, reason = null from dues d, matches m
      where d.id = p.due_id and m.id = d.match_id and (p.submitted_by = ${u.id} or m.host_id = ${u.id})`;
    await tx`update dues d set next_reminder_at = null, reminders_paused = true from match_people p, matches m
      where p.id = d.payer_person_id and m.id = d.match_id and (p.user_id = ${u.id} or m.host_id = ${u.id})`;
    await tx`update bills set host_upi_id = '' where match_id in (select id from matches where host_id = ${u.id})`;
    await tx`update match_people set guest_phone = null where match_id in (select id from matches where host_id = ${u.id})`;
    // Nobody is left to collect, so nobody is asked for this money any more.
    await tx`update matches set status = 'settled', settled_at = ${now} where host_id = ${u.id} and status = 'settling'`;
    await tx`delete from events where user_id = ${u.id} or actor_id = ${u.id}
      or (type in ('bill_posted','bill_changed','pay_reminder') and match_id in (select id from matches where host_id = ${u.id}))`;
    await tx`delete from sessions where user_id = ${u.id}`;
    await tx`delete from friendships where user_low = ${u.id} or user_high = ${u.id}`;
    await tx`delete from blocks where blocker_id = ${u.id} or blocked_id = ${u.id}`;
    await tx`update venues set deleted_at = ${now}, phone = null, notes = null where owner_id = ${u.id}`;
    await tx`delete from idempotency_keys where user_id = ${u.id}`;
    await tx`update users set username = ${`deleted_${hex(random(6))}`}, name = 'Deleted player', age = null, phone = null, upi_id = null,
      avatar_path = null, password_hash = null, recovery_hash = null, deleted_at = ${now} where id = ${u.id}`;
    return [...pics.map((p) => p.image_path as string), ...(u.avatar_path ? [u.avatar_path] : [])];
  });
  await s.files.remove(paths);
  flush(s);
  return c.json({ ok: true });
});

// ---------- friends ----------

type FriendState = 'none' | 'requested' | 'asked_you' | 'friends';
const COOL_DOWN = 7 * DAY;
export function friendState(f: any, viewer: string, now: Date): FriendState {
  if (!f) return 'none';
  if (f.status === 'accepted') return 'friends';
  const mine = f.requested_by === viewer;
  if (f.status === 'pending') return mine ? 'requested' : 'asked_you';
  // Declining is quiet: for 7 days the asker still sees "Requested".
  return mine && !f.hidden && now.getTime() - f.responded_at.getTime() < COOL_DOWN ? 'requested' : 'none';
}
const pair = (a: string, b: string) => (a < b ? [a, b] : [b, a]);
const blocked = async (sql: Tx | Services['sql'], a: string, b: string) =>
  (await sql`select 1 from blocks where (blocker_id = ${a} and blocked_id = ${b}) or (blocker_id = ${b} and blocked_id = ${a})`).length > 0;

people.get('/users', async (c) => {
  const s = c.get('s'), u = c.get('user'), q = (c.req.query('q') ?? '').trim().replace(/^@/, '').slice(0, 40);
  if ([...q].length < 2) return c.json({ users: [] });
  brake(`search:${u.id}`, 60);
  const like = `%${q.replace(/[\\%_]/g, '\\$&')}%`;
  const rows = await s.sql`
    select u.id, u.name, u.username, u.avatar_path, f.status, f.requested_by, f.hidden, f.responded_at from users u
    left join friendships f on f.user_low = least(u.id, ${u.id}::uuid) and f.user_high = greatest(u.id, ${u.id}::uuid)
    where u.deleted_at is null and u.id <> ${u.id} and (u.username::text ilike ${like} or u.name ilike ${like})
      and not exists (select 1 from blocks b where (b.blocker_id = u.id and b.blocked_id = ${u.id}) or (b.blocker_id = ${u.id} and b.blocked_id = u.id))
    order by (u.username = ${q}) desc, (u.username::text ilike ${like.slice(1)}) desc, u.name limit 20`;
  return c.json({ users: rows.map((r) => ({ ...card(r), friend: friendState(r.status ? r : null, u.id, s.now()) })) });
});

people.get('/users/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), other = id(c);
  const [r] = await s.sql`select * from users where id = ${other} and deleted_at is null`;
  if (!r || (await blocked(s.sql, u.id, other))) throw notFound();
  const [low, high] = pair(u.id, other);
  const [f] = await s.sql`select * from friendships where user_low = ${low} and user_high = ${high}`;
  const state = friendState(f, u.id, s.now());
  const [n] = await s.sql`select count(*)::int as n from match_people a join match_people b on b.match_id = a.match_id join matches m on m.id = a.match_id
    where a.user_id = ${u.id} and b.user_id = ${other} and a.vote = 'in' and b.vote = 'in' and m.start_at <= ${s.now()} and m.status <> 'cancelled'`;
  return c.json({ ...card(r), friend: other === u.id ? 'you' : state, phone: state === 'friends' || other === u.id ? r.phone : null, played_together: n.n });
});

export async function loadFriends(s: Services, user: string) {
  const now = s.now();
  const rows = await s.sql`select u.id, u.name, u.username, u.avatar_path, u.phone, f.status, f.requested_by, f.hidden, f.responded_at, f.created_at as since
    from friendships f join users u on u.id = case when f.user_low = ${user} then f.user_high else f.user_low end
    where f.user_low = ${user} or f.user_high = ${user} order by lower(u.name)`;
  const pick = (st: FriendState) => rows.filter((r) => friendState(r, user, now) === st);
  const banned = await s.sql`select u.id, u.name, u.username, u.avatar_path from blocks b join users u on u.id = b.blocked_id where b.blocker_id = ${user} order by lower(u.name)`;
  return { friends: pick('friends').map((r) => ({ ...card(r), phone: r.phone })), received: pick('asked_you').map(card), sent: pick('requested').map(card), blocked: banned.map(card) };
}
people.get('/friends', async (c) => c.json(await loadFriends(c.get('s'), c.get('user').id)));

people.post('/friends/requests', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now();
  const other = typeof b.user_id === 'string' ? b.user_id.toLowerCase() : '';
  if (!/^[0-9a-f-]{36}$/.test(other) || other === u.id) throw notFound();
  await limit(s.sql, now, `ask:${u.id}`, 30, 86400, "That's a lot of requests for one day. Try again tomorrow.");
  const [low, high] = pair(u.id, other);
  const state = await s.sql.begin(async (tx) => {
    const [o] = await tx`select id from users where id = ${other} and deleted_at is null`;
    if (!o || (await blocked(tx, u.id, other))) throw notFound();
    const [added] = await tx`insert into friendships (user_low, user_high, requested_by, status, created_at) values (${low}, ${high}, ${u.id}, 'pending', ${now})
      on conflict do nothing returning 1 as ok`;
    if (!added) {
      const [f] = await tx`select * from friendships where user_low = ${low} and user_high = ${high} for update`;
      const st = friendState(f, u.id, now);
      if (st === 'friends' || (st === 'requested' && f.status === 'pending')) return st;
      const cooling = f.status === 'declined' && now.getTime() - f.responded_at.getTime() < COOL_DOWN;
      if (cooling && f.requested_by === u.id) {
        await tx`update friendships set hidden = false where user_low = ${low} and user_high = ${high}`;
        return 'requested';
      }
      if (st === 'asked_you' || (cooling && f.requested_by === other && !f.hidden)) { await befriend(tx, u, other, now); return 'friends'; }
      await tx`update friendships set requested_by = ${u.id}, status = 'pending', created_at = ${now}, responded_at = null, hidden = false where user_low = ${low} and user_high = ${high}`;
    }
    await tell(tx, now, [{ to: other, type: 'friend_request', actor: u.id, v: { name: u.name }, data: { user_id: u.id } }]);
    return 'requested';
  });
  flush(s);
  return c.json({ friend: state });
});

async function befriend(tx: Tx, u: any, other: string, now: Date) {
  const [low, high] = pair(u.id, other);
  await tx`update friendships set status = 'accepted', responded_at = ${now}, hidden = false where user_low = ${low} and user_high = ${high}`;
  await tx`update events set read_at = coalesce(read_at, ${now}) where user_id = ${u.id} and actor_id = ${other} and type = 'friend_request'`;
  await tell(tx, now, [{ to: other, type: 'friend_accepted', actor: u.id, v: { name: u.name }, data: { user_id: u.id } }]);
}

for (const answer of ['accept', 'decline'] as const) people.post(`/friends/requests/:id/${answer}`, async (c) => {
  const s = c.get('s'), u = c.get('user'), other = id(c), now = s.now(), [low, high] = pair(u.id, other);
  const state = await s.sql.begin(async (tx) => {
    const [f] = await tx`select * from friendships where user_low = ${low} and user_high = ${high} for update`;
    if (f?.status === 'accepted' && answer === 'accept') return 'friends';
    if (!f || f.status !== 'pending' || f.requested_by !== other) throw conflict('request_gone', 'That request was taken back.');
    if (answer === 'accept') { await befriend(tx, u, other, now); return 'friends'; }
    await tx`update friendships set status = 'declined', responded_at = ${now} where user_low = ${low} and user_high = ${high}`;
    await tx`update events set read_at = coalesce(read_at, ${now}) where user_id = ${u.id} and actor_id = ${other} and type = 'friend_request'`;
    return 'none';
  });
  flush(s);
  return c.json({ friend: state });
});

people.delete('/friends/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), other = id(c), [low, high] = pair(u.id, other);
  await s.sql.begin(async (tx) => {
    const [f] = await tx`select * from friendships where user_low = ${low} and user_high = ${high} for update`;
    if (!f) return;
    if (f.status === 'declined') { // keeps the 7-day pause without giving it away
      if (f.requested_by === u.id) await tx`update friendships set hidden = true where user_low = ${low} and user_high = ${high}`;
      return;
    }
    await tx`delete from friendships where user_low = ${low} and user_high = ${high}`;
    await tx`delete from events where type = 'friend_request' and user_id = ${other} and actor_id = ${u.id} and read_at is null`;
  });
  return c.json({ friend: 'none' });
});

people.put('/blocks/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), other = id(c), [low, high] = pair(u.id, other);
  if (other === u.id) throw notFound();
  await s.sql.begin(async (tx) => {
    const [o] = await tx`select id from users where id = ${other} and deleted_at is null`;
    if (!o) throw notFound();
    await tx`insert into blocks (blocker_id, blocked_id) values (${u.id}, ${other}) on conflict do nothing`;
    await tx`delete from friendships where user_low = ${low} and user_high = ${high}`;
    await tx`delete from events where type = 'friend_request' and ((user_id = ${other} and actor_id = ${u.id}) or (user_id = ${u.id} and actor_id = ${other}))`;
  });
  return c.json({ ok: true });
});
people.delete('/blocks/:id', async (c) => {
  await c.get('s').sql`delete from blocks where blocker_id = ${c.get('user').id} and blocked_id = ${id(c)}`;
  return c.json({ ok: true });
});
