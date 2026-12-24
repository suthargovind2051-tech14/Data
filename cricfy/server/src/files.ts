// Private picture storage. Nothing here has a public address: the server signs a 5-minute link.
import type { Sql } from 'postgres';
import type { FileStore } from './core.ts';

/** Keeps pictures in the database. No extra set-up, good for a group of friends. */
export const dbFiles = (sql: Sql<any>): FileStore => ({
  async put(path, type, bytes) {
    await sql`insert into files (path, content_type, bytes) values (${path}, ${type}, ${bytes as any})
              on conflict (path) do update set content_type = excluded.content_type, bytes = excluded.bytes`;
  },
  async get(path) {
    const [f] = await sql`select content_type, bytes from files where path = ${path}`;
    return f ? { type: f.content_type, bytes: f.bytes } : null;
  },
  async remove(paths) { if (paths.length) await sql`delete from files where path = any(${paths})`; },
});

/** A private Supabase Storage bucket. */
export function supabaseFiles(url: string, serviceKey: string, bucket = 'private'): FileStore {
  const auth = { authorization: `Bearer ${serviceKey}`, apikey: serviceKey };
  const at = (p: string) => `${url}/storage/v1/object/${bucket}/${p}`;
  return {
    async put(path, type, bytes) {
      const r = await fetch(at(path), { method: 'POST', headers: { ...auth, 'content-type': type, 'x-upsert': 'true' }, body: bytes as any });
      if (!r.ok) throw new Error(`storage put ${r.status}`);
    },
    async get(path) {
      const r = await fetch(at(path), { headers: auth });
      if (!r.ok) return null;
      return { type: r.headers.get('content-type') ?? 'image/jpeg', bytes: new Uint8Array(await r.arrayBuffer()) };
    },
    async remove(paths) {
      if (!paths.length) return;
      const r = await fetch(`${url}/storage/v1/object/${bucket}`, { method: 'DELETE', headers: { ...auth, 'content-type': 'application/json' }, body: JSON.stringify({ prefixes: paths }) });
      if (!r.ok) throw new Error(`storage delete ${r.status}`);
    },
  };
}
