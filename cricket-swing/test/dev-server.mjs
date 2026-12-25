// Local stand-in for Netlify: static files plus the pairing function with an in-memory store.
import http from 'node:http'; import { readFile } from 'node:fs/promises'; import path from 'node:path'; import { fileURLToPath } from 'node:url';
import { handle } from '../lib/signal-core.mjs';
const root = path.join(path.dirname(fileURLToPath(import.meta.url)), '../public'), m = new Map();
export const store = {
  setJSON: async (k, v) => void m.set(k, JSON.stringify(v)), get: async k => m.has(k) ? JSON.parse(m.get(k)) : null, delete: async k => void m.delete(k),
  list: async ({ prefix = '', directories } = {}) => directories ? { blobs: [], directories: [...new Set([...m.keys()].map(k => k.split('/')[0]))] } : { blobs: [...m.keys()].filter(k => k.startsWith(prefix)).map(key => ({ key })) }
};
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.svg': 'image/svg+xml', '.wasm': 'application/wasm' };
export const start = port => new Promise(ok => { const s = http.createServer(async (q, r) => {
  const u = new URL(q.url, 'http://localhost');
  if (u.pathname === '/api/signal') {
    const body = []; for await (const c of q) body.push(c);
    const x = await handle(new Request(u, { method: q.method, body: q.method === 'POST' ? Buffer.concat(body) : undefined }), store);
    r.writeHead(x.status, Object.fromEntries(x.headers)); return r.end(Buffer.from(await x.arrayBuffer()));
  }
  const f = path.join(root, path.normalize(u.pathname === '/' ? '/index.html' : u.pathname));
  if (!f.startsWith(root)) { r.writeHead(403); return r.end(); }
  try { const d = await readFile(f); r.writeHead(200, { 'content-type': types[path.extname(f)] || 'application/octet-stream' }); r.end(d); } catch { r.writeHead(404); r.end(); }
}).listen(port, () => ok(s)); });
if (process.argv[1] === fileURLToPath(import.meta.url)) { await start(8123); console.log('http://localhost:8123'); }
