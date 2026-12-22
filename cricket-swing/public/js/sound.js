let ctx; const go = f => { try { ctx ||= new AudioContext(); if (ctx.state === 'suspended') ctx.resume(); f(ctx, ctx.currentTime); } catch { /* sound is optional */ } };
export const unlock = () => go(() => {});
const noise = (c, t, d, freq, vol, q = 1) => { const b = c.createBuffer(1, c.sampleRate * d, c.sampleRate), a = b.getChannelData(0); for (let i = 0; i < a.length; i++) a[i] = Math.random() * 2 - 1; const s = c.createBufferSource(), f = c.createBiquadFilter(), g = c.createGain(); s.buffer = b; f.type = 'bandpass'; f.frequency.value = freq; f.Q.value = q; g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(.001, t + d); s.connect(f).connect(g).connect(c.destination); s.start(t); };
const tone = (c, t, d, f0, f1, vol, type = 'sine') => { const o = c.createOscillator(), g = c.createGain(); o.type = type; o.frequency.setValueAtTime(f0, t); o.frequency.exponentialRampToValueAtTime(f1, t + d); g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(.001, t + d); o.connect(g).connect(c.destination); o.start(t); o.stop(t + d); };
export const lamp = n => go((c, t) => tone(c, t, .09, n === 3 ? 980 : 520, n === 3 ? 980 : 520, .12));
export const release = () => go((c, t) => noise(c, t, .16, 700, .35));
export const hit = q => go((c, t) => { noise(c, t, .05, 2300, q > .7 ? .9 : .4, .8); tone(c, t, .11, q > .7 ? 420 : 900, q > .7 ? 150 : 500, q > .7 ? .6 : .2); });
export const stumps = () => go((c, t) => { for (let i = 0; i < 4; i++) { noise(c, t + i * .055, .06, 1500 + i * 400, .6, 3); tone(c, t + i * .055, .06, 700 + i * 130, 500, .2, 'triangle'); } });
export const cheer = () => go((c, t) => { noise(c, t, 1.6, 1000, .3, .6); noise(c, t + .08, 1.3, 1900, .14, .8); });
