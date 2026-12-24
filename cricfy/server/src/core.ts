import type { Sql, TransactionSql } from 'postgres';
import { argon2id, argon2Verify } from 'hash-wasm';
import type { Env } from './config.ts';

export type Db = Sql<any> | TransactionSql<any>;
export type Tx = TransactionSql<any>;

export interface FileStore {
  put(path: string, type: string, bytes: Uint8Array): Promise<void>;
  get(path: string): Promise<{ type: string; bytes: Uint8Array } | null>;
  remove(paths: string[]): Promise<void>;
}
export type PushResult = 'ok' | 'gone' | 'retry';
export interface Push {
  ready: boolean;
  send(token: string, data: Record<string, string>, ttlSeconds: number): Promise<PushResult>;
}
export interface Services {
  sql: Sql<any>;
  env: Env;
  files: FileStore;
  push: Push;
  now(): Date;
  /** Runs work after the answer has been sent, on hosts that allow it. */
  later(work: () => Promise<unknown>): void;
  setClock?(offsetMs: number): void;
}

export class AppError extends Error {
  constructor(public status: 400 | 401 | 403 | 404 | 409 | 429, public code: string, message: string, public field: string | null = null, public extra: Record<string, unknown> = {}) {
    super(message);
  }
}
export const bad = (message: string, field: string | null = null, code = 'bad_input') => new AppError(400, code, message, field);
export const notFound = () => new AppError(404, 'not_found', "We couldn't find that. It may have been removed.");
export const conflict = (code: string, message: string, extra = {}) => new AppError(409, code, message, null, extra);

// ---------- secrets ----------

export const hex = (b: Uint8Array) => Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
export const random = (n: number) => crypto.getRandomValues(new Uint8Array(n));
export const b64url = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const bytes = (s: string) => new TextEncoder().encode(s);
export const sha256 = async (s: string) => new Uint8Array(await crypto.subtle.digest('SHA-256', bytes(s)));

export const hashSecret = (secret: string) =>
  argon2id({ password: secret, salt: random(16), parallelism: 1, iterations: 2, memorySize: 19456, hashLength: 32, outputType: 'encoded' });
export const verifySecret = (secret: string, hash: string) => argon2Verify({ password: secret, hash }).catch(() => false);

/** Four groups with no easily confused letters: K7QF-9M2X-4TRW. About 59 bits. */
export function recoveryCode(): string {
  const abc = 'ABCDEFGHJKMNPQRSTVWXYZ23456789';
  let s = '';
  while (s.length < 12) for (const x of random(16)) if (x < 240 && s.length < 12) s += abc[x % 30];
  return `${s.slice(0, 4)}-${s.slice(4, 8)}-${s.slice(8)}`;
}
export const cleanRecovery = (v: unknown) => (typeof v === 'string' ? v.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/^(.{4})(.{4})(.{4})$/, '$1-$2-$3') : '');

export async function sign(secret: string, text: string): Promise<string> {
  const key = await crypto.subtle.importKey('raw', bytes(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return b64url(new Uint8Array(await crypto.subtle.sign('HMAC', key, bytes(text))));
}
export async function same(a: string, b: string): Promise<boolean> {
  const [x, y] = await Promise.all([sha256(a), sha256(b)]); // equal length, so the compare takes equal time
  let d = 0;
  for (let i = 0; i < x.length; i++) d |= x[i] ^ y[i];
  return d === 0;
}

// ---------- limits ----------

export const tooMany = (message = 'Too many tries. Wait a little and try again.') => new AppError(429, 'too_many', message);

/** Counts one use of `key`. Throws when it goes over `max` in the window. */
export async function limit(sql: Db, now: Date, key: string, max: number, seconds: number, message?: string) {
  const until = new Date(now.getTime() + seconds * 1000);
  const [r] = await sql`
    insert into rate_limits as r (key, count, resets_at) values (${key}, 1, ${until})
    on conflict (key) do update set
      count = case when r.resets_at <= ${now} then 1 else r.count + 1 end,
      resets_at = case when r.resets_at <= ${now} then ${until} else r.resets_at end
    returning count`;
  if (r.count > max) throw tooMany(message);
}

/** Up to 120 a minute for one person. Kept in memory: it's a brake, not a lock. */
const recent = new Map<string, { n: number; until: number }>();
export function brake(key: string, max: number, now = Date.now()) {
  if (recent.size > 5000) for (const [k, v] of recent) if (v.until <= now) recent.delete(k);
  const r = recent.get(key);
  if (!r || r.until <= now) return void recent.set(key, { n: 1, until: now + 60_000 });
  if (++r.n > max) throw tooMany();
}

export const isUuid = (v: unknown): v is string => typeof v === 'string' && /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(v);
