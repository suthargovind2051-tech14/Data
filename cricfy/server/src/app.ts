import { Hono } from 'hono';
import { APP_NAME, config } from './config.ts';
import { AppError, limit, notFound, same, sha256, sign, hex, type Services } from './core.ts';
import { flush, logError, tell } from './events.ts';
import { auth, body, idempotent, type Vars } from './http.ts';
import { tick } from './jobs.ts';
import { loadVenues, matches } from './matches.ts';
import { money } from './money.ts';
import { loadFriends, loadMe, open, people } from './people.ts';
import { loadMatches } from './views.ts';

const parse = (t?: string) => { try { return t ? JSON.parse(t) : null; } catch { return null; } };

export function createApp(s: Services) {
  const v1 = new Hono<Vars>();

  v1.get('/health', async (c) => {
    await s.sql`select 1`;
    return c.json({
      ok: true, app: APP_NAME, time: s.now(), min_age: config.MIN_AGE, push_ready: s.push.ready,
      firebase: parse(s.env.FIREBASE_APP_CONFIG), // meant to be public
      latest_build: Number(s.env.LATEST_APP_BUILD ?? 0) || null, download_url: s.env.DOWNLOAD_URL || null,
    });
  });

  v1.post('/jobs/tick', async (c) => {
    if (!(await same(c.req.header('x-job-secret') ?? '', s.env.JOB_SECRET))) throw notFound();
    return c.json({ sent: await tick(s) });
  });

  if (s.env.TEST_CLOCK && s.setClock) v1.post('/test/clock', async (c) => { // never on a real server
    s.setClock!(Number((await c.req.json<any>()).offset_ms) || 0);
    return c.json({ now: s.now() });
  });

  // A payment picture: only with a link signed in the last 5 minutes.
  v1.get('/files/proofs/:name', async (c) => {
    const path = `proofs/${c.req.param('name')}`, until = Number(c.req.query('until'));
    if (!(until * 1000 > +s.now()) || !(await same(c.req.query('sig') ?? '', await sign(s.env.APP_SECRET, `${path}:${until}`)))) throw notFound();
    return file(await s.files.get(path), 'private, no-store');
  });
  v1.get('/avatars/:name', async (c) => {
    if (!/^[0-9a-f]{32}$/.test(c.req.param('name'))) throw notFound();
    return file(await s.files.get(`avatars/${c.req.param('name')}`), 'public, max-age=31536000, immutable');
  });

  v1.route('/', open);

  // Everything below needs a login. Applied once, so a retry key is only claimed once.
  v1.use('*', auth, idempotent);
  const mine = new Hono<Vars>();
  mine.get('/sync', async (c) => {
    const u = c.get('user'), now = s.now();
    const ids = await s.sql`select m.id from matches m join match_people p on p.match_id = m.id and p.user_id = ${u.id}
      order by (m.status in ('open','settling')) desc, m.start_at desc limit 150`;
    const [profile, friends, venues, list, [n]] = await Promise.all([
      loadMe(s, u), loadFriends(s, u.id), loadVenues(s.sql, u.id), loadMatches(s.sql, u.id, ids.map((r) => r.id), now),
      s.sql`select count(*)::int as n from events where user_id = ${u.id} and read_at is null and send_after <= ${now}`,
    ]);
    const parts: Record<string, unknown> = { me: profile, friends, venues, matches: list, unread: n.n };
    // The cursor holds a fingerprint of each part. Only the parts that changed come back.
    const seen = new Map((c.req.query('since') ?? '').split('.').map((x) => x.split('-') as [string, string]));
    const cursor: string[] = [], out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(parts)) {
      const mark = hex((await sha256(JSON.stringify(v))).subarray(0, 6));
      cursor.push(`${k}-${mark}`);
      if (seen.get(k) !== mark) out[k] = v;
    }
    return c.json({ cursor: cursor.join('.'), time: now, ...out });
  });

  mine.get('/events', async (c) => {
    const before = c.req.query('before'), after = c.req.query('after');
    const n = (v?: string) => (v && /^\d{1,18}$/.test(v) ? v : null);
    const rows = await s.sql`select id, type, match_id, actor_id, data, created_at, read_at from events
      where user_id = ${c.get('user').id} and send_after <= ${s.now()}
        and (${n(before)}::bigint is null or id < ${n(before)}::bigint) and (${n(after)}::bigint is null or id > ${n(after)}::bigint)
      order by id desc limit 50`;
    return c.json({ events: rows.map((e) => ({ ...e, id: String(e.id) })) });
  });
  mine.post('/events/read', async (c) => {
    const b = await body(c), all = !Array.isArray(b.ids), list = all ? [] : b.ids.filter((x: any) => /^\d{1,18}$/.test(String(x))).map(String);
    await s.sql`update events set read_at = ${s.now()} where user_id = ${c.get('user').id} and read_at is null and send_after <= ${s.now()}
      ${all ? s.sql`` : s.sql`and id = any(${list}::bigint[])`}`;
    return c.json({ ok: true });
  });
  mine.post('/events/test', async (c) => {
    const u = c.get('user'), now = s.now();
    await limit(s.sql, now, `test:${u.id}`, 3, 3600, 'You can send 3 tests an hour.');
    await s.sql.begin((tx) => tell(tx, now, [{ to: u.id, type: 'test', v: {} }]));
    flush(s);
    return c.json({ ok: true, push_ready: s.push.ready });
  });
  v1.route('/', mine);
  v1.route('/', people);
  v1.route('/', matches);
  v1.route('/', money);

  const app = new Hono<Vars>();
  app.use('*', async (c, next) => {
    c.set('s', s);
    await next();
    c.header('x-content-type-options', 'nosniff');
    if (!c.res.headers.has('cache-control')) c.header('cache-control', 'no-store');
  });
  app.route('/v1', v1);
  app.route('/api/v1', v1); // Supabase puts the function's own name in front
  app.onError((e, c) => {
    if (e instanceof AppError) return c.json({ error: { code: e.code, message: e.message, field: e.field }, ...e.extra }, e.status);
    logError(e);
    return c.json({ error: { code: 'server', message: 'Something went wrong on our side. Please try again.', field: null } }, 500);
  });
  app.notFound((c) => c.json({ error: { code: 'not_found', message: "We couldn't find that. It may have been removed.", field: null } }, 404));
  return app;
}
const file = (f: { type: string; bytes: Uint8Array } | null, cache: string) => {
  if (!f) throw notFound();
  return new Response(f.bytes as any, { headers: { 'content-type': f.type, 'cache-control': cache, 'content-security-policy': "default-src 'none'" } });
};
