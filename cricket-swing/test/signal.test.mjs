import test from 'node:test'; import assert from 'node:assert/strict'; import { handle } from '../lib/signal-core.mjs'; import { store } from './dev-server.mjs';
const url = q => 'http://x/api/signal?' + q, post = (q, b, t) => handle(new Request(url(q), { method: 'POST', body: typeof b === 'string' ? b : JSON.stringify(b) }), store, t), get = (q, t) => handle(new Request(url(q)), store, t);
const T = 5e12, id = 'abcdefgh12', sdp = 'v=0\r\n';
test('offer is delivered once, answers match by id', async () => {
  assert.equal((await get('room=ABC234&kind=offer', T)).status, 204);
  assert.equal((await post('room=ABC234&kind=offer', { id, sdp }, T)).status, 200);
  assert.equal((await (await get('room=ABC234&kind=offer', T)).json()).id, id);
  assert.equal((await get('room=ABC234&kind=offer', T)).status, 204);
  await post('room=ABC234&kind=answer', { id, sdp }, T);
  assert.equal((await get('room=ABC234&kind=answer&id=zzzzzzzzzz', T)).status, 204);
  assert.equal((await get('room=ABC234&kind=answer&id=' + id, T + 3500e3)).status, 200); // across the hour
});
test('rubbish is refused', async () => {
  assert.equal((await post('room=../../x&kind=offer', { id, sdp })).status, 400); assert.equal((await post('room=ABC234&kind=other', { id, sdp })).status, 400);
  assert.equal((await post('room=ABC234&kind=offer', '{')).status, 400); assert.equal((await post('room=ABC234&kind=offer', 'null')).status, 400);
  assert.equal((await post('room=ABC234&kind=offer', { id, sdp: 'x' })).status, 400); assert.equal((await post('room=ABC234&kind=offer', { id, sdp: 'v=0' + 'x'.repeat(30000) })).status, 413);
});
test('old rooms are swept', async () => {
  await post('room=DDD222&kind=offer', { id, sdp }, T); await post('room=EEE222&kind=offer', { id, sdp }, T + 3 * 3600e3);
  assert.equal((await store.list({ prefix: String(Math.floor(T / 3600e3)) + '/' })).blobs.length, 0);
});
