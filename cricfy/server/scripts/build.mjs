// dist/node.js runs on any Node.js host. supabase/functions/api/index.js runs on Supabase.
import { build } from 'esbuild';
const common = { bundle: true, format: 'esm', target: 'es2023', legalComments: 'none', logLevel: 'warning' };
await build({ ...common, entryPoints: ['src/node.ts'], outfile: 'dist/node.js', platform: 'node', packages: 'external' });
await build({
  ...common, entryPoints: ['src/edge.ts'], outfile: 'supabase/functions/api/index.js', platform: 'neutral', mainFields: ['module', 'main'], conditions: ['import', 'deno'],
  external: ['npm:*', 'node:*'], alias: { postgres: 'npm:postgres@4.3.0' },
});
