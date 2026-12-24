// Runs the same server as a Supabase Edge Function.
import { Buffer } from 'node:buffer';
import { createApp } from './app.ts';
import { makeServices } from './services.ts';

(globalThis as any).Buffer ??= Buffer;
const deno = (globalThis as any).Deno;
const env: Record<string, string> = deno.env.toObject();
const edge = (globalThis as any).EdgeRuntime;
const s = makeServices({ FILES: 'supabase', TRUST_PROXY: '1', ...env }, 3, (work) => { const p = work(); edge?.waitUntil?.(p); });
deno.serve(createApp(s).fetch);
