import { Hono } from 'hono';
import { bad, conflict, AppError, isUuid, notFound, type Tx } from './core.ts';
import { config } from './config.ts';
import { flush, LATE, tell, type NewEvent } from './events.ts';
import { body, id, type C, type Vars } from './http.ts';
import { cleanMapUrl, cleanPhone, DAY, HOUR, MIN, weekday } from './rules.ts';
import { loadMatches, venueView } from './views.ts';

export const matches = new Hono<Vars>();

const text = (v: unknown, max: number, message: string, field: string): string | null => {
  if (v === null || v === undefined) return null;
  const s = typeof v === 'string' ? v.trim() : '';
  if (typeof v !== 'string' || [...s].length > max) throw bad(message, field);
  return s || null;
};
export const phoneOrNull = (v: unknown, field: string) => {
  if (v === null || v === undefined || v === '') return null;
  const p = cleanPhone(v);
  if (!p) throw bad('Enter a 10-digit mobile number.', field);
  return p;
};

// ---------- venues ----------

/** Yours and your friends'. */
const venueRows = (sql: any, user: string) => sql`
  select v.*, o.name as owner_name from venues v join users o on o.id = v.owner_id where v.deleted_at is null and (v.owner_id = ${user} or exists (
    select 1 from friendships f where f.status = 'accepted' and f.user_low = least(v.owner_id, ${user}::uuid) and f.user_high = greatest(v.owner_id, ${user}::uuid)))
  order by (v.owner_id = ${user}) desc, lower(v.name), v.created_at`;
export const loadVenues = async (sql: any, user: string) => (await venueRows(sql, user)).map((v: any) => venueView(v, user));

const RATES = ['rate_mon', 'rate_tue', 'rate_wed', 'rate_thu', 'rate_fri', 'rate_sat', 'rate_sun'];
function venueInput(b: Record<string, any>, old?: any) {
  const set: Record<string, any> = {};
  if (!old || 'name' in b) {
    const n = typeof b.name === 'string' ? b.name.trim().replace(/\s+/g, ' ') : '';
    if ([...n].length < 2 || [...n].length > 60) throw bad('Enter a name, 2 to 60 letters.', 'name');
    set.name = n;
  }
  if ('map_url' in b) {
    set.map_url = b.map_url === null || b.map_url === '' ? null : cleanMapUrl(b.map_url);
    if (b.map_url && !set.map_url) throw bad('Paste a Google Maps link.', 'map_url');
  }
  if ('phone' in b) set.phone = phoneOrNull(b.phone, 'phone');
  if ('notes' in b) set.notes = text(b.notes, 200, 'Keep notes under 200 letters.', 'notes');
  if (!old || 'rates' in b) {
    const r = b.rates ?? Array(7).fill(null);
    if (!Array.isArray(r) || r.length !== 7 || r.some((x) => x !== null && !(Number.isInteger(x) && x >= 0 && x <= 50_000)))
      throw bad('Each price is a whole number from ₹0 to ₹50,000.', 'rates');
    RATES.forEach((k, i) => (set[k] = r[i]));
  }
  return set;
}

matches.get('/venues', async (c) => c.json({ venues: await loadVenues(c.get('s').sql, c.get('user').id) }));
matches.post('/venues', async (c) => {
  const s = c.get('s'), u = c.get('user');
  const set = { ...venueInput(await body(c)), owner_id: u.id, created_at: s.now() };
  const [v] = await s.sql`insert into venues ${s.sql(set as any)} returning *`;
  return c.json(venueView({ ...v, owner_name: u.name }, u.id), 201);
});
matches.patch('/venues/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), set = venueInput(await body(c), true);
  const vid = id(c);
  const [v] = Object.keys(set).length
    ? await s.sql`update venues set ${s.sql(set)} where id = ${vid} and owner_id = ${u.id} and deleted_at is null returning *`
    : await s.sql`select * from venues where id = ${vid} and owner_id = ${u.id} and deleted_at is null`;
  if (!v) throw notFound();
  return c.json(venueView({ ...v, owner_name: u.name }, u.id));
});
matches.delete('/venues/:id', async (c) => {
  const s = c.get('s');
  const [v] = await s.sql`update venues set deleted_at = ${s.now()} where id = ${id(c)} and owner_id = ${c.get('user').id} and deleted_at is null returning id`;
  if (!v) throw notFound();
  return c.json({ ok: true });
});

// ---------- helpers for matches ----------

/** Locks the match. 404 for anyone who isn't in it, 403 for a player doing the host's work. */
export async function lockMatch(tx: Tx, c: C, who: 'host' | 'player', matchId = id(c)) {
  const u = c.get('user');
  const [m] = await tx`select * from matches where id = ${matchId} for update`;
  const [p] = m ? await tx`select * from match_people where match_id = ${m.id} and user_id = ${u.id}` : [];
  if (!m || !p) throw notFound();
  if (who === 'host' && m.host_id !== u.id) throw new AppError(403, 'host_only', 'Only the host can do that.');
  return { m: m as any, p: p as any };
}
/** Someone else changed it in between: answer with the new state. */
export async function checkVersion(tx: Tx, c: C, m: any, version: unknown) {
  if (version === undefined || version === m.version) return;
  const [match] = await loadMatches(tx, c.get('user').id, [m.id], c.get('s').now());
  throw conflict('changed', 'Someone changed this a moment ago. Here is the latest.', { match });
}
export const answer = async (c: C, matchId: string, status: 200 | 201 = 200) => {
  const s = c.get('s');
  const [m] = await loadMatches(s.sql, c.get('user').id, [matchId], s.now());
  if (!m) throw notFound();
  return c.json(m, status);
};
export const remember = (tx: Tx, now: Date, m: string, actor: string, action: string, before: any = null, after: any = null) =>
  tx`insert into match_history (match_id, actor_id, action, before, after, at)
     values (${m}, ${actor}, ${action}, ${before && tx.json(before)}, ${after && tx.json(after)}, ${now})`;
export const counts = async (tx: Tx, m: string) => {
  const [r] = await tx`select count(*) filter (where vote = 'in')::int as n, count(*) filter (where vote = 'pending')::int as m from match_people where match_id = ${m}`;
  return { n: r.n as number, m: r.m as number };
};
const beforeStart = (m: any, now: Date, what: string) => {
  if (m.status === 'cancelled') throw conflict('cancelled', 'This match was cancelled.');
  if (m.status !== 'open' || now >= m.start_at) throw conflict('started', what);
};

function times(b: Record<string, any>, now: Date) {
  const start = new Date(b.start_at), end = new Date(b.end_at);
  if (typeof b.start_at !== 'string' || typeof b.end_at !== 'string' || isNaN(+start) || isNaN(+end)) throw bad('Pick a date and a time.', 'start_at');
  if (+start < +now + 15 * MIN) throw bad('Start at least 15 minutes from now.', 'start_at');
  if (+start > +now + 366 * DAY) throw bad('Pick a date within the next year.', 'start_at');
  const mins = (+end - +start) / MIN;
  if (mins < 30) throw bad('A match is at least 30 minutes long.', 'end_at');
  if (mins > 720) throw bad('A match is at most 12 hours long.', 'end_at');
  return { start_at: start, end_at: end };
}
async function venueFor(tx: Tx, user: string, venueId: unknown) {
  const v = isUuid(venueId) ? (await venueRows(tx, user)).find((x: any) => x.id === (venueId as string).toLowerCase()) : null;
  if (!v) throw bad('Pick a venue.', 'venue_id');
  return v;
}
const rateOn = (v: any, start: Date): number | null => v[`rate_${weekday(start)}`];

async function friendsOnly(tx: Tx, host: string, list: unknown): Promise<string[]> {
  if (list === undefined || list === null) return [];
  if (!Array.isArray(list) || list.length > 200 || !list.every(isUuid)) throw bad('Pick players from your friends.', 'player_ids');
  const ids = [...new Set(list.map((x: string) => x.toLowerCase()))].filter((x) => x !== host);
  const ok = await tx`select u.id from users u join friendships f on f.user_low = least(u.id, ${host}::uuid) and f.user_high = greatest(u.id, ${host}::uuid)
    where u.id = any(${ids}::uuid[]) and f.status = 'accepted' and u.deleted_at is null`;
  if (ok.length !== ids.length) throw new AppError(403, 'not_friends', 'You can only invite your friends.', 'player_ids');
  return ids;
}
function guestInput(g: any) {
  const name = typeof g?.name === 'string' ? g.name.trim().replace(/\s+/g, ' ') : '';
  if (!name || [...name].length > 40) throw bad("Enter the guest's name, up to 40 letters.", 'guest_name');
  return { name, phone: phoneOrNull(g.phone, 'guest_phone') };
}
/** A guest can be paid for by any player in the match. The host paying means "the host collects". */
async function payerFor(tx: Tx, m: any, v: unknown): Promise<string | null> {
  if (v === null || v === undefined || v === m.host_id) return null;
  const [p] = isUuid(v) ? await tx`select id from match_people where match_id = ${m.id} and user_id = ${v as string}` : [];
  if (!p) throw bad('Pick a player from this match.', 'payer_user_id');
  return p.id;
}
const invite = (m: any, host: any, to: string): NewEvent => ({
  to, type: 'match_invite', match: m.id, actor: host.id, v: { host: host.name, venue: m.venue_name, start: m.start_at, end: m.end_at }, data: { ask: true, time_version: m.time_version },
});

// ---------- matches ----------

matches.get('/matches', async (c) => {
  const s = c.get('s'), u = c.get('user'), now = s.now(), past = c.req.query('filter') === 'past';
  const rows = await s.sql`select m.id, m.end_at, m.status from matches m join match_people p on p.match_id = m.id and p.user_id = ${u.id}
    where ${past ? s.sql`(m.end_at < ${now} or m.status in ('cancelled','settled'))` : s.sql`(m.end_at >= ${now} and m.status = 'open')`}
    order by m.start_at ${past ? s.sql`desc` : s.sql`asc`} limit 100`;
  return c.json({ matches: await loadMatches(s.sql, u.id, rows.map((r) => r.id), now) });
});
matches.get('/matches/:id', (c) => answer(c, id(c)));

matches.post('/matches', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now();
  const t = times(b, now);
  const note = text(b.note, 200, 'Keep the note under 200 letters.', 'note');
  const guests = Array.isArray(b.guests) ? b.guests : [];
  if (guests.length > 50) throw bad('That is a lot of guests. Add at most 50.', 'guests');
  const mid = await s.sql.begin(async (tx) => {
    const v = await venueFor(tx, u.id, b.venue_id);
    const players = await friendsOnly(tx, u.id, b.player_ids);
    const [m] = await tx`insert into matches ${tx({
      host_id: u.id, venue_id: v.id, venue_name: v.name, venue_map_url: v.map_url, est_rate: rateOn(v, t.start_at), ...t, note, created_at: now, time_set_at: now,
    } as any)} returning *`;
    await tx`insert into match_people (match_id, user_id, vote, voted_at, added_at) values (${m.id}, ${u.id}, 'in', ${now}, ${now})`;
    for (const p of players) await tx`insert into match_people (match_id, user_id, added_at) values (${m.id}, ${p}, ${now})`;
    let i = 0;
    for (const g of guests) {
      const { name, phone } = guestInput(g);
      await tx`insert into match_people (match_id, guest_name, guest_phone, payer_id, vote, voted_at, added_at)
        values (${m.id}, ${name}, ${phone}, ${await payerFor(tx, m, g.payer_user_id)}, 'in', ${now}, ${new Date(+now + ++i)})`;
    }
    await remember(tx, now, m.id, u.id, 'created');
    await tell(tx, now, players.map((p) => invite(m, u, p)));
    return m.id as string;
  });
  flush(s);
  return answer(c, mid, 201);
});

matches.patch('/matches/:id', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), mid = id(c);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    await checkVersion(tx, c, m, b.version);
    beforeStart(m, now, "The match has started, so it can't be changed.");
    const set: Record<string, any> = {};
    let moved = false, elsewhere = false;
    if ('start_at' in b || 'end_at' in b) {
      const t = { start_at: b.start_at ?? m.start_at.toISOString(), end_at: b.end_at ?? m.end_at.toISOString() };
      if (+new Date(t.start_at) !== +m.start_at || +new Date(t.end_at) !== +m.end_at) { Object.assign(set, times(t, now)); moved = true; }
    }
    if ('venue_id' in b && b.venue_id !== m.venue_id) {
      const v = await venueFor(tx, u.id, b.venue_id);
      Object.assign(set, { venue_id: v.id, venue_name: v.name, venue_map_url: v.map_url });
      elsewhere = true;
    }
    if ('note' in b) { const n = text(b.note, 200, 'Keep the note under 200 letters.', 'note'); if (n !== m.note) set.note = n; }
    if (!Object.keys(set).length) return;
    if (moved || elsewhere) {
      const vid = set.venue_id ?? m.venue_id;
      const [v] = vid ? await tx`select * from venues where id = ${vid}` : [];
      set.est_rate = v ? rateOn(v, set.start_at ?? m.start_at) : null;
    }
    if (moved) Object.assign(set, { time_version: m.time_version + 1, time_set_at: now });
    const [n] = await tx`update matches set ${tx({ ...set, version: m.version + 1 } as any)} where id = ${m.id} returning *`;
    const v = { host: u.name, venue: n.venue_name, start: n.start_at, end: n.end_at };
    const players = await tx`select user_id, vote from match_people where match_id = ${m.id} and user_id is not null and user_id <> ${u.id}`;
    if (moved) {
      await tx`update match_people set vote = 'pending', voted_at = null where match_id = ${m.id} and user_id is not null and user_id <> ${u.id}`;
      await tx`update events set pushed_at = ${now} where match_id = ${m.id} and type in ('match_2h','match_1h') and pushed_at is null`;
      await remember(tx, now, m.id, u.id, 'time', { start_at: m.start_at, end_at: m.end_at }, { start_at: n.start_at, end_at: n.end_at });
      await tell(tx, now, players.map((p) => ({ to: p.user_id, type: 'match_time_changed' as const, match: m.id, actor: u.id, v, data: { ask: true, time_version: n.time_version } })));
    }
    if (elsewhere) {
      await remember(tx, now, m.id, u.id, 'venue', { name: m.venue_name }, { name: n.venue_name });
      if (!moved) await tell(tx, now, players.filter((p) => p.vote !== 'out').map((p) => ({ to: p.user_id, type: 'match_venue_changed' as const, match: m.id, actor: u.id, v, data: { map_url: n.venue_map_url } })));
    }
  });
  flush(s);
  return answer(c, mid);
});

matches.post('/matches/:id/cancel', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), mid = id(c);
  const reason = text(b.reason, 120, 'Keep the reason under 120 letters.', 'reason');
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    if (m.status === 'cancelled') return;
    if (m.status !== 'open') throw conflict('has_bill', "The bill is in, so this match can't be cancelled.");
    await tx`update matches set status = 'cancelled', cancelled_at = ${now}, cancel_reason = ${reason}, version = version + 1 where id = ${m.id}`;
    await tx`update events set pushed_at = ${now} where match_id = ${m.id} and pushed_at is null`;
    await remember(tx, now, m.id, u.id, 'cancelled', null, { reason });
    const to = await tx`select user_id from match_people where match_id = ${m.id} and user_id is not null and user_id <> ${u.id} and vote <> 'out'`;
    await tell(tx, now, to.map((p) => ({ to: p.user_id, type: 'match_cancelled' as const, match: m.id, actor: u.id, v: { venue: m.venue_name, start: m.start_at, reason } })));
  });
  flush(s);
  return answer(c, mid);
});

matches.post('/matches/:id/end', async (c) => {
  const s = c.get('s'), now = s.now(), mid = id(c);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    if (m.status !== 'open' || m.ended_early_at || now >= m.end_at) return;
    if (now < m.start_at) throw conflict('not_started', "The match hasn't started yet.");
    await tx`update matches set ended_early_at = ${now}, version = version + 1 where id = ${m.id}`;
    await remember(tx, now, m.id, c.get('user').id, 'ended');
  });
  return answer(c, mid);
});

matches.put('/matches/:id/vote', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), mid = id(c);
  if (b.vote !== 'in' && b.vote !== 'out') throw bad('Tap IN or OUT.', 'vote');
  await s.sql.begin(async (tx) => {
    const { m, p } = await lockMatch(tx, c, 'player');
    if (m.status === 'cancelled') throw conflict('cancelled', 'This match was cancelled.');
    if (m.status !== 'open' || +now >= +m.start_at - config.VOTE_CUTOFF_MINUTES * MIN) throw conflict('vote_closed', 'Voting closed when the match started.');
    if (b.time_version !== undefined && b.time_version !== m.time_version) throw conflict('time_changed', 'The time of this match has changed. Please vote again.');
    if (p.vote === b.vote) return;
    await tx`update match_people set vote = ${b.vote}, voted_at = ${now} where id = ${p.id}`;
    await tx`update events set read_at = coalesce(read_at, ${now}) where user_id = ${u.id} and match_id = ${m.id} and type in ('match_invite','match_time_changed','nudge')`;
    if (m.host_id === u.id) return;
    const late = b.vote === 'out' && +m.start_at - +now < LATE;
    await tell(tx, now, [{
      to: m.host_id, type: late ? 'late_out' : 'vote_changed', match: m.id, actor: u.id,
      v: { name: u.name, venue: m.venue_name, start: m.start_at, vote: b.vote, ...(await counts(tx, m.id)) },
    }]);
  });
  flush(s);
  return answer(c, mid);
});

matches.post('/matches/:id/players', async (c) => {
  const s = c.get('s'), u = c.get('user'), b = await body(c), now = s.now(), mid = id(c);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeStart(m, now, "The match has started, so you can't invite more people.");
    const added: string[] = [];
    for (const p of await friendsOnly(tx, u.id, b.player_ids)) {
      const [r] = await tx`insert into match_people (match_id, user_id, added_at) values (${m.id}, ${p}, ${now}) on conflict do nothing returning user_id`;
      if (r) added.push(p);
    }
    if (!added.length) return;
    const names = await tx`select name from users where id = any(${added}::uuid[]) order by name`;
    await tx`update matches set version = version + 1 where id = ${m.id}`;
    await remember(tx, now, m.id, u.id, 'invited', null, { names: names.map((n) => n.name).join(', ') });
    await tell(tx, now, added.map((p) => invite(m, u, p)));
  });
  flush(s);
  return answer(c, mid);
});

matches.delete('/matches/:id/players/:person', async (c) => {
  const s = c.get('s'), u = c.get('user'), now = s.now(), mid = id(c), pid = id(c, 'person');
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeStart(m, now, "The match has started, so you can't remove players.");
    const [p] = await tx`select p.*, u.name from match_people p join users u on u.id = p.user_id where p.id = ${pid} and p.match_id = ${m.id}`;
    if (!p || p.user_id === m.host_id) throw notFound();
    await tx`update match_people set payer_id = null where payer_id = ${p.id}`;
    await tx`delete from match_people where id = ${p.id}`;
    await tx`update matches set version = version + 1 where id = ${m.id}`;
    await tx`delete from events where user_id = ${p.user_id} and match_id = ${m.id}`;
    await remember(tx, now, m.id, u.id, 'removed', { name: p.name });
    await tell(tx, now, [{ to: p.user_id, type: 'match_removed', actor: u.id, v: { host: u.name, venue: m.venue_name, start: m.start_at } }]);
  });
  flush(s);
  return answer(c, mid);
});

// ---------- guests ----------

const beforeBill = (m: any) => { if (m.status !== 'open' && m.status !== 'cancelled') throw conflict('has_bill', "The bill is in, so guests can't change now."); };

matches.post('/matches/:id/guests', async (c) => {
  const s = c.get('s'), b = await body(c), now = s.now(), mid = id(c), g = guestInput(b);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeBill(m);
    const [n] = await tx`select count(*)::int as n from match_people where match_id = ${m.id} and user_id is null`;
    if (n.n >= 50) throw bad('That is a lot of guests. Add at most 50.');
    await tx`insert into match_people (match_id, guest_name, guest_phone, payer_id, vote, voted_at, added_at)
      values (${m.id}, ${g.name}, ${g.phone}, ${await payerFor(tx, m, b.payer_user_id)}, 'in', ${now}, ${now})`;
    await tx`update matches set version = version + 1 where id = ${m.id}`;
    await remember(tx, now, m.id, c.get('user').id, 'guest_added', null, { name: g.name });
  });
  return answer(c, mid, 201);
});
matches.patch('/matches/:id/guests/:person', async (c) => {
  const s = c.get('s'), b = await body(c), mid = id(c), pid = id(c, 'person');
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeBill(m);
    const [p] = await tx`select * from match_people where id = ${pid} and match_id = ${m.id} and user_id is null`;
    if (!p) throw notFound();
    const g = guestInput({ name: b.name ?? p.guest_name, phone: 'phone' in b ? b.phone : p.guest_phone });
    const payer = 'payer_user_id' in b ? await payerFor(tx, m, b.payer_user_id) : p.payer_id;
    await tx`update match_people set guest_name = ${g.name}, guest_phone = ${g.phone}, payer_id = ${payer} where id = ${p.id}`;
    await tx`update matches set version = version + 1 where id = ${m.id}`;
  });
  return answer(c, mid);
});
matches.delete('/matches/:id/guests/:person', async (c) => {
  const s = c.get('s'), mid = id(c), pid = id(c, 'person');
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeBill(m);
    const [p] = await tx`delete from match_people where id = ${pid} and match_id = ${m.id} and user_id is null returning guest_name`;
    if (!p) throw notFound();
    await tx`update matches set version = version + 1 where id = ${m.id}`;
    await remember(tx, s.now(), m.id, c.get('user').id, 'removed', { name: p.guest_name });
  });
  return answer(c, mid);
});

matches.post('/matches/:id/nudge', async (c) => {
  const s = c.get('s'), u = c.get('user'), now = s.now(), mid = id(c);
  await s.sql.begin(async (tx) => {
    const { m } = await lockMatch(tx, c, 'host');
    beforeStart(m, now, 'The match has started.');
    if (m.nudged_at && +now - +m.nudged_at < config.NUDGE_HOURS * HOUR) throw new AppError(429, 'nudged', 'You nudged them already. You can do it again 6 hours after the last one.');
    const to = await tx`select p.user_id, u.name from match_people p join users u on u.id = p.user_id where p.match_id = ${m.id} and p.vote = 'pending'`;
    if (!to.length) throw conflict('all_voted', 'Everyone has voted.');
    await tx`update matches set nudged_at = ${now} where id = ${m.id}`;
    await tell(tx, now, to.map((p) => ({ to: p.user_id, type: 'nudge' as const, match: m.id, actor: u.id, v: { name: p.name, host: u.name, venue: m.venue_name, start: m.start_at }, data: { ask: true, time_version: m.time_version } })));
  });
  flush(s);
  return answer(c, mid);
});
