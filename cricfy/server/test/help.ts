import postgres from 'postgres';
import { createApp } from '../src/app.ts';
import type { FileStore, Push, Services } from '../src/core.ts';
import { deliver } from '../src/events.ts';
import { tick } from '../src/jobs.ts';
import { migrate } from '../src/migrate.ts';
import { connect } from '../src/services.ts';
import { dbFiles } from '../src/files.ts';

const BASE = process.env.TEST_DATABASE_URL ?? 'postgres://cricfy:cricfy@localhost:5432/postgres';

/** A real server on a real, empty database, with a clock the test can move. */
export async function world(startIst = '2026-12-31T12:00:00+05:30') {
  const name = `t_${process.pid}_${Math.random().toString(36).slice(2, 8)}`;
  const admin = postgres(BASE, { max: 1 });
  await admin.unsafe(`create database ${name}`);
  const url = new URL(BASE);
  url.pathname = `/${name}`;
  const log = console.log; console.log = () => {};
  await migrate(url.toString());
  console.log = log;
  const sql = connect(url.toString(), 10);
  let now = new Date(startIst);
  const pushes: { token: string; data: Record<string, string>; ttl: number; at: Date }[] = [];
  const state = { answer: 'ok' as 'ok' | 'gone' | 'retry' };
  const push: Push = { ready: true, send: async (token, data, ttl) => { if (state.answer === 'ok') pushes.push({ token, data, ttl, at: now }); return state.answer; } };
  const files: FileStore = dbFiles(sql);
  const waiting: Promise<unknown>[] = [];
  const s: Services = {
    sql, files, push, now: () => now,
    env: { APP_SECRET: 'test-secret', JOB_SECRET: 'job-secret', TEST_CLOCK: '1' },
    // Sends are run by the test, so that Undo's 10 seconds can be tested without waiting.
    later: () => {},
  };
  const app = createApp(s);

  async function call(token: string | null, method: string, path: string, body?: any, headers: Record<string, string> = {}) {
    const form = body instanceof FormData;
    const r = await app.request(`/v1${path}`, {
      method, headers: { ...(token ? { authorization: `Bearer ${token}` } : {}), ...(body && !form ? { 'content-type': 'application/json' } : {}), ...headers },
      body: body === undefined ? undefined : form ? body : JSON.stringify(body),
    });
    const text = await r.text();
    return { status: r.status, body: (text ? JSON.parse(text) : null) as any, text };
  }
  type User = { id: string; name: string; token: string; code: string; push: string;
    get(p: string): ReturnType<typeof call>; post(p: string, b?: any, h?: any): ReturnType<typeof call>; put(p: string, b?: any): ReturnType<typeof call>;
    patch(p: string, b?: any): ReturnType<typeof call>; del(p: string, b?: any): ReturnType<typeof call> };
  function as(id: string, name: string, token: string, code: string): User {
    return { id, name, token, code, push: `phone-${name}`,
      get: (p) => call(token, 'GET', p), post: (p, b = {}, h = {}) => call(token, 'POST', p, b, h), put: (p, b = {}) => call(token, 'PUT', p, b),
      patch: (p, b = {}) => call(token, 'PATCH', p, b), del: (p, b) => call(token, 'DELETE', p, b) };
  }
  let n = 0;
  async function person(name: string, extra = {}): Promise<User> {
    const username = name.toLowerCase().replace(/\W/g, '_') + '_t';
    const r = await call(null, 'POST', '/auth/signup', { name, username, age: 28, phone: `98765${String(43210 + n++).padStart(5, '0')}`, upi_id: `${name.toLowerCase()}@okbank`, password: 'cover-drive-77', ...extra });
    if (r.status !== 201) throw new Error(r.text);
    const u = as(r.body.me.id, name, r.body.token, r.body.recovery_code);
    await u.put('/me/push-token', { token: u.push });
    return u;
  }
  async function befriend(a: User, ...others: User[]) {
    for (const b of others) { await a.post('/friends/requests', { user_id: b.id }); await b.post(`/friends/requests/${a.id}/accept`); }
  }
  return {
    s, sql, app, call, person, befriend, as, pushes, state,
    at(t: string) { now = new Date(t); }, now: () => now, pass(ms: number) { now = new Date(+now + ms); },
    tick: () => tick(s), send: () => deliver(s),
    /** Runs the job every minute until `t`, like the real scheduler. */
    async runUntil(t: string) { while (+now < +new Date(t)) { now = new Date(Math.min(+now + 60_000, +new Date(t))); await tick(s); } },
    pushedTo: (u: User, type?: string) => pushes.filter((p) => p.token === u.push && (!type || p.data.type === type)),
    async close() { await Promise.all(waiting); await sql.end(); await admin.unsafe(`drop database ${name} with (force)`); await admin.end(); },
  };
}
export type World = Awaited<ReturnType<typeof world>>;
export type User = Awaited<ReturnType<World['person']>>;

export const GREEN = { name: 'Green Galaxy', map_url: 'https://maps.app.goo.gl/abc123', rates: [1200, 1200, 1200, 1200, 1400, 1500, 1500] };
export const SAT = { start_at: '2027-01-02T19:00:00+05:30', end_at: '2027-01-02T22:00:00+05:30' };
export const NAMES = ['Rahul', 'Priya', 'Neha', 'Vikram', 'Sana', 'Dev', 'Isha', 'Karan'];

/** Example A: Arjun hosts, 8 friends are IN, and Amit is a guest. */
export async function exampleA(w: World, o: { guests?: any[]; friends?: number; hostIn?: boolean } = {}) {
  const arjun = await w.person('Arjun');
  const friends = await Promise.all(NAMES.slice(0, o.friends ?? 8).map((n) => w.person(n)));
  await w.befriend(arjun, ...friends);
  const venue = (await arjun.post('/venues', GREEN)).body;
  const made = await arjun.post('/matches', { venue_id: venue.id, ...SAT, player_ids: friends.map((f) => f.id), guests: o.guests ?? [{ name: 'Amit', phone: '9811122233' }] });
  if (made.status !== 201) throw new Error(made.text);
  for (const f of friends) { w.pass(1000); await f.put(`/matches/${made.body.id}/vote`, { vote: 'in' }); }
  await w.send();
  const match = async (u = arjun) => (await u.get(`/matches/${made.body.id}`)).body;
  return { arjun, friends, venue, id: made.body.id as string, match, by: Object.fromEntries(friends.map((f) => [f.name, f])) as Record<string, User> };
}
export const bill = (m: any, extra: Record<string, unknown> = {}) => ({
  version: m.version, start_at: m.start_at, end_at: m.end_at, rate_per_hour: 1500, box_total: null, extras: [], adjusted: [],
  played_person_ids: m.people.filter((p: any) => p.vote === 'in').map((p: any) => p.id), ...extra,
});

/** A real 2×2 JPEG with an EXIF block that holds a place name. */
export function photo(secret = 'GPS-19.0760N-72.8777E'): FormData {
  const base = Uint8Array.from(atob('/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAAMCAgMCAgMDAwMEAwMEBQgFBQQEBQoHBwYIDAoMDAsKCwsNDhIQDQ4RDgsLEBYQERMUFRUVDA8XGBYUGBIUFRT/wAALCAACAAIBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAACf/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AVN//2Q=='), (c) => c.charCodeAt(0));
  const text = new TextEncoder().encode(`Exif\0\0${secret}`), len = text.length + 2;
  const out = new Uint8Array(base.length + len + 2);
  out.set(base.subarray(0, 2)); out.set([0xff, 0xe1, len >> 8, len & 255], 2); out.set(text, 6); out.set(base.subarray(2), 6 + text.length);
  const f = new FormData();
  f.set('image', new Blob([out], { type: 'image/jpeg' }), 'receipt.jpg');
  return f;
}
