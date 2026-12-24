// Runs the server on any computer with Node.js. The every-minute job runs inside it.
import { serve } from '@hono/node-server';
import { createApp } from './app.ts';
import { logError } from './events.ts';
import { tick } from './jobs.ts';
import { migrate } from './migrate.ts';
import { makeServices } from './services.ts';

if (process.env.MIGRATE !== 'false') await migrate(process.env.DATABASE_URL!, process.env.MIGRATIONS_DIR);
const s = makeServices(process.env);
const port = Number(process.env.PORT ?? 8787);
serve({ fetch: createApp(s).fetch, port }, () => console.log(`CricFy server on port ${port}. Push: ${s.push.ready ? 'on' : 'off'}`));
if (process.env.RUN_JOBS !== 'false') setInterval(() => void tick(s).catch(logError), 60_000);
