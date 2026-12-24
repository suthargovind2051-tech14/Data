// Applies the files in migrations/ that this database hasn't seen yet, in order.
import { readdir, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { connect } from './services.ts';

export async function migrate(url: string, dir = fileURLToPath(new URL('../migrations/', import.meta.url))) {
  const sql = connect(url, 1);
  try {
    await sql`create table if not exists _migrations (name text primary key, at timestamptz not null default now())`;
    const done = new Set((await sql`select name from _migrations`).map((r) => r.name));
    for (const f of (await readdir(dir)).filter((x) => x.endsWith('.sql')).sort()) {
      if (done.has(f)) continue;
      const text = await readFile(`${dir}/${f}`, 'utf8');
      await sql.begin(async (tx) => { await tx.unsafe(text); await tx`insert into _migrations (name) values (${f})`; });
      console.log(`applied ${f}`);
    }
  } finally { await sql.end(); }
}
