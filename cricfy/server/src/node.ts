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
// HOST=127.0.0.1 keeps it behind a web server on the same machine.
serve({ fetch: createApp(s).fetch, port, hostname: process.env.HOST }, () => console.log(`CricFy server on port ${port}. Push: ${s.push.ready ? 'on' : 'off'}`));
if (process.env.RUN_JOBS !== 'false') setInterval(() => void tick(s).catch(logError), 60_000);
