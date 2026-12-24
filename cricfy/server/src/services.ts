import postgres from 'postgres';
import type { Env } from './config.ts';
import type { Services } from './core.ts';
import { dbFiles, supabaseFiles } from './files.ts';
import { fcm, noPush } from './push.ts';

export function connect(url: string, max = 10) {
  // prepare: false works with poolers in transaction mode, which Supabase and Neon use.
  return postgres(url, { max, prepare: false, idle_timeout: 20, connect_timeout: 15, onnotice: () => {} });
}

export function makeServices(env: Record<string, string | undefined>, max?: number, later?: Services['later']): Services {
  const must = (k: string) => { const v = env[k]; if (!v) throw new Error(`Missing setting: ${k}`); return v; };
  const sql = connect(env.DATABASE_URL ?? must('SUPABASE_DB_URL'), max);
  let offset = 0;
  const storage = env.FILES === 'supabase' ? supabaseFiles(must('SUPABASE_URL'), must('SUPABASE_SERVICE_ROLE_KEY')) : dbFiles(sql);
  return {
    sql,
    env: { ...env, APP_SECRET: must('APP_SECRET'), JOB_SECRET: must('JOB_SECRET') } as Env,
    files: storage,
    push: env.FIREBASE_SERVICE_ACCOUNT ? fcm(env.FIREBASE_SERVICE_ACCOUNT) : noPush,
    now: () => new Date(Date.now() + offset),
    later: later ?? ((work) => void work()),
    setClock: env.TEST_CLOCK ? (ms) => { offset = ms; } : undefined,
  };
}
