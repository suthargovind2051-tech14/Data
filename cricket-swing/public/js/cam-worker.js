// Finds the player's body in camera pictures. Runs off the main thread so the game stays smooth. Pictures are looked at and thrown away.
// The library would report usage figures to its maker. Nothing from the camera may leave this computer, so requests anywhere else are refused.
(() => {
const own = u => new URL(u?.url || u, location.href).origin === location.origin, real = self.fetch.bind(self);
self.fetch = (u, o) => own(u) ? real(u, o) : Promise.reject(new TypeError('blocked'));
const open = XMLHttpRequest.prototype.open; XMLHttpRequest.prototype.open = function (m, u, ...r) { if (!own(u)) throw new TypeError('blocked'); return open.call(this, m, u, ...r); };
if (self.navigator.sendBeacon) self.navigator.sendBeacon = () => false;
self.exports = {}; self.module = { exports: self.exports }; importScripts('/vendor/pose/vision.js'); const Vision = Object.assign({}, self.exports, self.module.exports);
let pose = null;
async function make(delegate) {
  return Vision.PoseLandmarker.createFromOptions({ wasmLoaderPath: '/vendor/pose/vision_wasm_internal.js', wasmBinaryPath: '/vendor/pose/vision_wasm_internal.wasm' }, { baseOptions: { modelAssetPath: '/vendor/pose/pose_lite.task', delegate }, runningMode: 'VIDEO', numPoses: 1, minPoseDetectionConfidence: .5, minTrackingConfidence: .5 });
}
self.onmessage = async ({ data }) => {
  if (data.start) { try { try { pose = await make(data.cpu ? 'CPU' : 'GPU'); } catch { pose = await make('CPU'); } postMessage({ ready: true }); } catch (e) { postMessage({ error: String(e?.message || e) }); } return; }
  const { pic, t } = data; let out = null; try { const r = pose.detectForVideo(pic, t); if (r.landmarks?.length) out = { lm: r.landmarks[0].map(p => [p.x, p.y, p.visibility ?? 1]), world: r.worldLandmarks[0].map(p => [p.x, p.y, p.z]) }; r.close?.(); } catch { /* skip this picture */ }
  pic.close?.(); postMessage({ body: out, t });
};
})();
