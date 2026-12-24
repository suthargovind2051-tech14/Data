import type { Context, MiddlewareHandler } from 'hono';
import { AppError, bad, brake, isUuid, notFound, sha256, type Services } from './core.ts';
import { config } from './config.ts';
import { DAY, HOUR } from './rules.ts';

export type Vars = { Variables: { s: Services; user: any; session: any } };
export type C = Context<Vars>;

export const body = async (c: C): Promise<Record<string, any>> => {
  const t = await c.req.text();
  if (t.length > 100_000) throw bad('That is too long.');
  if (!t) return {};
  try {
    const j = JSON.parse(t);
    if (j && typeof j === 'object' && !Array.isArray(j)) return j;
  } catch { /* falls through */ }
  throw bad("We couldn't read that. Please try again.");
};
export const id = (c: C, name = 'id'): string => {
  const v = c.req.param(name);
  if (!isUuid(v)) throw notFound();
  return v!.toLowerCase();
};
export const address = (c: C): string => {
  if (c.get('s').env.TRUST_PROXY === '1') {
    const h = c.req.header('cf-connecting-ip') ?? c.req.header('x-forwarded-for')?.split(',')[0];
    if (h) return h.trim().slice(0, 64);
  }
  return ((c.env as any)?.incoming?.socket?.remoteAddress as string) ?? 'local';
};

export const auth: MiddlewareHandler<Vars> = async (c, next) => {
  const s = c.get('s'), now = s.now();
  const token = c.req.header('authorization')?.match(/^Bearer ([A-Za-z0-9_-]{20,100})$/)?.[1];
  const out = () => new AppError(401, 'signed_out', 'Please log in again.');
  if (!token) throw out();
  const [row] = await s.sql`
    select u.*, x.id as session_id, x.last_seen_at from sessions x join users u on u.id = x.user_id
    where x.token_hash = ${Buffer.from(await sha256(token))} and x.expires_at > ${now} and u.deleted_at is null`;
  if (!row) throw out();
  brake(`user:${row.id}`, s.env.TEST_CLOCK ? 100_000 : 120);
  if (now.getTime() - row.last_seen_at.getTime() > HOUR)
    await s.sql`update sessions set last_seen_at = ${now}, expires_at = ${new Date(now.getTime() + config.SESSION_DAYS * DAY)} where id = ${row.session_id}`;
  c.set('user', row);
  c.set('session', row.session_id);
  await next();
};

/** The same Idempotency-Key gives the same answer, so a retry never does something twice. */
export const idempotent: MiddlewareHandler<Vars> = async (c, next) => {
  const key = c.req.header('idempotency-key');
  if (c.req.method === 'GET' || !isUuid(key)) return next();
  const s = c.get('s'), user = c.get('user').id, now = s.now();
  const [mine] = await s.sql`
    insert into idempotency_keys as k (user_id, key, response, created_at) values (${user}, ${key!}, '{"busy":true}', ${now})
    on conflict (user_id, key) do update set created_at = ${now}
      where k.response ? 'busy' and k.created_at < ${new Date(now.getTime() - 60_000)}
    returning 1 as ok`;
  if (!mine) {
    const [old] = await s.sql`select response from idempotency_keys where user_id = ${user} and key = ${key!}`;
    if (old && !old.response.busy) return c.json(old.response.body, old.response.status);
    throw new AppError(409, 'busy', 'Still working on that. One moment.');
  }
  await next();
  if (c.res.ok) {
    const saved = await c.res.clone().json().catch(() => ({}));
    await s.sql`update idempotency_keys set response = ${s.sql.json({ status: c.res.status, body: saved } as any)} where user_id = ${user} and key = ${key!}`;
  } else await s.sql`delete from idempotency_keys where user_id = ${user} and key = ${key!}`;
};
